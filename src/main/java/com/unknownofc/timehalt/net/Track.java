/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.EntityPositionData;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.protocol.vector.positionpath.LinearPositionPath;
import com.github.retrooper.packetevents.protocol.vector.positionpath.PositionPath;
import com.github.retrooper.packetevents.protocol.vector.positionpath.SteppedPositionPath;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.LinearVecDelta;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.SteppedVecDelta;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.VecDelta;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import java.util.ArrayDeque;
import org.jetbrains.annotations.Nullable;

// One entity on the caster's screen. "told" is what the server said, "sent" is what the client got so far,
// settle() pays the difference when time is back.
final class Track {

    private static final double PLAIN_TICKS = 2.0;

    final int id;
    final boolean walks;
    final ArrayDeque<Entry> log = new ArrayDeque<>(4);
    boolean visible = true;
    boolean waits;
    boolean gone;
    boolean live;
    boolean effect;
    boolean fallen;
    private @Nullable Playback playback;
    private long x;
    private long y;
    private long z;
    private long startX;
    private long startY;
    private long startZ;
    private boolean exact;
    private double alignAt = Double.NaN;
    private Trail.Spot shown;
    private Motion told = new Motion();
    private int toldAt = -1;
    private @Nullable Vector3d syncedTo;
    private boolean headTold;
    private float headYaw;
    private long sentX;
    private long sentY;
    private long sentZ;
    private boolean placed;
    private int placedAt;
    private boolean flying;
    private final Turning body = new Turning();
    private final Turning head = new Turning();
    private @Nullable Sample sample;
    private int sampledAt;
    private @Nullable RawPacket push;
    private int pushedAt;

    Track(final int id) {
        this.id = id;
        this.walks = false;
    }

    Track(final int id, final boolean walks, final boolean exact, final double time, final Vector3d at, final float yaw, final float pitch, final float headYaw) {
        this.id = id;
        this.walks = walks;
        this.exact = exact;
        this.x = VecDelta.encode(at.x);
        this.y = VecDelta.encode(at.y);
        this.z = VecDelta.encode(at.z);
        this.startX = this.x;
        this.startY = this.y;
        this.startZ = this.z;
        this.playback = new Playback(time, this.x, this.y, this.z);
        this.shown = new Trail.Spot(this.x, this.y, this.z);
        this.body.start(yaw, pitch);
        this.head.start(headYaw, 0.0F);
        this.headYaw = headYaw;
    }

    void moved(final int time, final VecDelta delta, final boolean onGround) {
        this.told.move(delta, onGround);
        this.toldAt = time;
        if (this.playback == null || this.sample != null) {
            return;
        }
        switch (delta) {
            case LinearVecDelta linear -> {
                this.x += linear.dxRaw();
                this.y += linear.dyRaw();
                this.z += linear.dzRaw();
                this.playback.add(time - PLAIN_TICKS, time, this.x, this.y, this.z);
            }
            case SteppedVecDelta stepped -> {
                double left = 0.0;
                for (final SteppedVecDelta.DeltaStep step : stepped.getSteps()) {
                    left += step.ticks();
                }
                for (final SteppedVecDelta.DeltaStep step : stepped.getSteps()) {
                    this.x += step.dxRaw();
                    this.y += step.dyRaw();
                    this.z += step.dzRaw();
                    this.playback.add(time - left, time - left + step.ticks(), this.x, this.y, this.z);
                    left -= step.ticks();
                }
            }
            default -> throw new IllegalStateException("Unknown movement type " + delta.getClass());
        }
    }

    void turned(final int time, final float yaw, final float pitch, final boolean onGround) {
        this.told.turn(yaw, pitch, onGround);
        if (this.canWalk()) {
            this.body.add(time, yaw, pitch);
        }
    }

    void headTurned(final int time, final float yaw) {
        this.headTold = true;
        this.headYaw = yaw;
        if (this.canWalk()) {
            this.head.add(time, yaw, 0.0F);
        }
    }

    void pushed(final int time, final RawPacket packet) {
        this.push = packet;
        this.pushedAt = time;
    }

    void synced(final int time, final PositionPath path, final float yaw, final float pitch, final float headYaw, final boolean onGround) {
        this.told = new Motion();
        this.syncedTo = path.getEndPosition();
        this.toldAt = time;
        this.turned(time, yaw, pitch, onGround);
        if (Motion.syncsTurnHeads()) {
            this.headTurned(time, headYaw);
        }
        if (this.playback == null || this.sample != null) {
            return;
        }
        if (!this.exact) {
            this.exact = true;
            this.alignAt = time;
        }
        if (path instanceof final SteppedPositionPath stepped) {
            double left = 0.0;
            for (final SteppedPositionPath.Step step : stepped.getSteps()) {
                left += step.tickOffset();
            }
            for (final SteppedPositionPath.Step step : stepped.getSteps()) {
                this.continueTo(time - left, time - left + step.tickOffset(), step.position());
                left -= step.tickOffset();
            }
        } else {
            this.continueTo(time - PLAIN_TICKS, time, this.syncedTo);
        }
    }

    void sampled(final int time, final Sample sample) {
        this.sample = sample;
        this.sampledAt = time;
        final Vector3d at = new Vector3d(sample.x(), sample.y(), sample.z());
        if (this.playback == null) {
            this.playback = new Playback(time - 1.0, at.x, at.y, at.z);
            this.shown = new Trail.Spot(VecDelta.encode(at.x), VecDelta.encode(at.y), VecDelta.encode(at.z));
        }
        this.continueTo(time - 1.0, time, at);
        this.body.add(time, sample.yaw(), sample.pitch());
    }

    private void continueTo(final double from, final double to, final Vector3d at) {
        this.x = VecDelta.encode(at.x);
        this.y = VecDelta.encode(at.y);
        this.z = VecDelta.encode(at.z);
        this.playback.add(from, to, this.x, this.y, this.z);
    }

    boolean isNear(final Vector3d at, final double distance) {
        return this.playback != null && !this.gone && new Vector3d(this.x / Trail.BLOCK, this.y / Trail.BLOCK, this.z / Trail.BLOCK).distanceSquared(at) <= distance * distance;
    }

    double advance(final Beat beat) {
        if (this.playback == null) {
            return beat.known();
        }
        final Entry next = this.log.peek();
        this.playback.advance(beat, next == null ? Double.POSITIVE_INFINITY : next.tick(), !this.body.isOver() || !this.head.isOver());
        return this.playback.time();
    }

    boolean isOver() {
        return this.log.isEmpty() && (this.playback == null || this.playback.isOver() && this.body.isOver() && this.head.isOver());
    }

    boolean canWalk() {
        return this.playback != null && this.sample == null;
    }

    void walk(final Object channel) {
        final double when = this.playback.time();
        final Trail.Spot spot = this.playback.spot();
        final boolean turned = this.body.advance(when);
        if (when >= this.alignAt || this.syncedTo != null && spot.isFarFrom(this.shown)) {
            this.alignAt = Double.NaN;
            send(channel, new WrapperPlayServerEntityPositionSync(this.id, new LinearPositionPath(position(spot)),
                this.body.yaw(), this.body.pitch(), this.head.yaw(), this.told.onGround()));
        } else {
            final Motion step = new Motion();
            step.shift(spot.x() - this.startX - this.sentX, spot.y() - this.startY - this.sentY, spot.z() - this.startZ - this.sentZ);
            if (turned) {
                step.turn(this.body.yaw(), this.body.pitch(), this.told.onGround());
            } else {
                step.ground(this.told.onGround());
            }
            step.write(channel, this.id, Motion.Pace.STEP);
        }
        this.sentX = spot.x() - this.startX;
        this.sentY = spot.y() - this.startY;
        this.sentZ = spot.z() - this.startZ;
        this.shown = spot;
        if (this.head.advance(when)) {
            send(channel, new WrapperPlayServerEntityHeadLook(this.id, this.head.yaw()));
        }
    }

    boolean isUpToDate() {
        if (this.playback == null) {
            return true;
        }
        final boolean moving = this.sample != null && (!this.placed || this.flying);
        return !moving && this.playback.spot().equals(this.shown);
    }

    boolean isDue(final Anchor viewer) {
        if (this.sample == null || !this.placed) {
            return this.sample != null;
        }
        final Trail.Spot spot = this.playback.spot();
        if (spot.equals(this.shown)) {
            return this.flying;
        }
        final Vector3d at = position(spot);
        final double distance = Math.sqrt(viewer.distanceSquared(at.x, at.y, at.z));
        final double least = this.playback.isOver() ? 0.0 : Math.max(1.0 / 128.0, distance / 700.0) * Trail.BLOCK;
        return Math.abs(spot.x() - this.shown.x()) >= least || Math.abs(spot.y() - this.shown.y()) >= least || Math.abs(spot.z() - this.shown.z()) >= least;
    }

    boolean isSeenWithin(final Anchor viewer, final double distance) {
        final Vector3d at = position(this.shown);
        return viewer.isNear(at.x, at.y, at.z, distance);
    }

    void place(final Object channel, final int tick) {
        final Trail.Spot spot = this.playback.spot();
        this.body.advance(this.playback.time());
        final double steps = Trail.BLOCK * Math.max(1, tick - this.placedAt);
        final Vector3d speed = !this.placed || spot.isFarFrom(this.shown) ? Vector3d.zero()
            : new Vector3d((spot.x() - this.shown.x()) / steps, (spot.y() - this.shown.y()) / steps, (spot.z() - this.shown.z()) / steps);
        this.put(channel, position(spot), speed);
        this.flying = speed.lengthSquared() > 0.0;
        this.placed = true;
        this.placedAt = tick;
        this.shown = spot;
    }

    private void put(final Object channel, final Vector3d at, final Vector3d speed) {
        send(channel, new WrapperPlayServerEntityTeleport(this.id,
            new EntityPositionData(at, speed, this.body.yaw(), this.body.pitch()), RelativeFlag.NONE, this.told.onGround()));
    }

    void settle(final Object channel) {
        final Motion.Pace pace = this.placed ? Motion.Pace.SNAP
            : this.playback == null || new Trail.Spot(this.x, this.y, this.z).isFarFrom(this.shown) ? Motion.Pace.GLIDE : Motion.Pace.DASH;
        if (this.syncedTo != null) {
            this.told.writeFrom(channel, this.id, this.syncedTo.x, this.syncedTo.y, this.syncedTo.z, this.headYaw, pace);
        } else {
            this.told.shift(-this.sentX, -this.sentY, -this.sentZ);
            if (this.placed) {
                this.told.writeAlways(channel, this.id, pace);
            } else {
                this.told.write(channel, this.id, pace);
            }
        }
        if (this.headTold) {
            send(channel, new WrapperPlayServerEntityHeadLook(this.id, this.headYaw));
        }
        if (this.sample != null) {
            final Vector3d speed = new Vector3d(this.sample.speedX(), this.sample.speedY(), this.sample.speedZ());
            if (this.sampledAt >= this.toldAt) {
                this.body.start(this.sample.yaw(), this.sample.pitch());
                this.put(channel, new Vector3d(this.sample.x(), this.sample.y(), this.sample.z()), speed);
            } else {
                send(channel, new WrapperPlayServerEntityVelocity(this.id, speed));
            }
        }
        if (this.push != null && (this.sample == null || this.pushedAt > this.sampledAt)) {
            this.push.write(channel);
        }
    }

    private static Vector3d position(final Trail.Spot spot) {
        return new Vector3d(spot.x() / Trail.BLOCK, spot.y() / Trail.BLOCK, spot.z() / Trail.BLOCK);
    }

    private static void send(final Object channel, final PacketWrapper<?> packet) {
        PacketEvents.getAPI().getProtocolManager().writePacket(channel, packet);
    }
}
