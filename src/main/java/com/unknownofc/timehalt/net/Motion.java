/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.vector.positionpath.LinearPositionPath;
import com.github.retrooper.packetevents.protocol.vector.positionpath.SteppedPositionPath;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.LinearVecDelta;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.SteppedVecDelta;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.VecDelta;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import java.util.List;

// Sums up movement in protocol steps of 1/4096 block, so nothing is ever lost to rounding
final class Motion {

    static final double STEPS = 4096.0;
    private static final int MAX_STEP = Short.MAX_VALUE;
    private static final int GLIDE_TICKS = 3;

    private long dx;
    private long dy;
    private long dz;
    private boolean turned;
    private float yaw;
    private float pitch;
    private boolean onGround;

    void move(final VecDelta delta, final boolean onGround) {
        switch (delta) {
            case LinearVecDelta linear -> this.shift(linear.dxRaw(), linear.dyRaw(), linear.dzRaw());
            case SteppedVecDelta stepped -> {
                for (final SteppedVecDelta.DeltaStep step : stepped.getSteps()) {
                    this.shift(step.dxRaw(), step.dyRaw(), step.dzRaw());
                }
            }
            default -> throw new IllegalStateException("Unknown movement type " + delta.getClass());
        }
        this.onGround = onGround;
    }

    void turn(final float yaw, final float pitch, final boolean onGround) {
        this.turned = true;
        this.yaw = yaw;
        this.pitch = pitch;
        this.onGround = onGround;
    }

    void ground(final boolean onGround) {
        this.onGround = onGround;
    }

    boolean onGround() {
        return this.onGround;
    }

    void shift(final long dx, final long dy, final long dz) {
        this.dx += dx;
        this.dy += dy;
        this.dz += dz;
    }

    void add(final Motion next) {
        this.shift(next.dx, next.dy, next.dz);
        if (next.turned) {
            this.turned = true;
            this.yaw = next.yaw;
            this.pitch = next.pitch;
        }
        this.onGround = next.onGround;
    }

    enum Pace {

        STEP,
        DASH,
        GLIDE,
        SNAP;

        private Pace inParts() {
            return this == GLIDE ? DASH : this;
        }
    }

    void write(final Object channel, final int entityId, final Pace pace) {
        if (this.dx != 0 || this.dy != 0 || this.dz != 0) {
            this.writeAlways(channel, entityId, pace);
        } else if (this.turned) {
            send(channel, new WrapperPlayServerEntityRotation(entityId, angle(this.yaw), angle(this.pitch), this.onGround));
        }
    }

    void writeAlways(final Object channel, final int entityId, final Pace pace) {
        final long furthest = Math.max(Math.abs(this.dx), Math.max(Math.abs(this.dy), Math.abs(this.dz)));
        final int parts = Math.max(1, (int) ((furthest + MAX_STEP - 1) / MAX_STEP));
        for (int part = 0; part < parts; part++) {
            final VecDelta step = delta(share(this.dx, part, parts), share(this.dy, part, parts), share(this.dz, part, parts), parts == 1 ? pace : pace.inParts());
            if (this.turned && part == parts - 1) {
                send(channel, new WrapperPlayServerEntityRelativeMoveAndRotation(entityId, step, angle(this.yaw), angle(this.pitch), this.onGround));
            } else {
                send(channel, new WrapperPlayServerEntityRelativeMove(entityId, step, this.onGround));
            }
        }
    }

    private static VecDelta delta(final short dx, final short dy, final short dz, final Pace pace) {
        return pace == Pace.SNAP ? new LinearVecDelta(dx, dy, dz)
            : new SteppedVecDelta(List.of(new SteppedVecDelta.DeltaStep(pace == Pace.GLIDE ? GLIDE_TICKS : 1, dx, dy, dz)), pace != Pace.STEP);
    }

    void writeFrom(final Object channel, final int entityId, final double x, final double y, final double z, final float headYaw, final Pace pace) {
        final Vector3d end = new Vector3d(add(x, this.dx), add(y, this.dy), add(z, this.dz));
        send(channel, new WrapperPlayServerEntityPositionSync(
            entityId,
            pace == Pace.SNAP ? new LinearPositionPath(end) : new SteppedPositionPath(List.of(new SteppedPositionPath.Step(end, pace == Pace.GLIDE ? GLIDE_TICKS : 1)), pace != Pace.STEP),
            this.yaw, this.pitch, headYaw, this.onGround
        ));
    }

    static boolean syncsTurnHeads() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_26_4);
    }

    private static short share(final long total, final int part, final int parts) {
        return (short) (total * (part + 1) / parts - total * part / parts);
    }

    private static double add(final double base, final long steps) {
        return steps == 0L ? base : (Math.round(base * STEPS) + steps) / STEPS;
    }

    private static float angle(final float degrees) {
        return degrees + Math.copySign(0.01F, degrees);
    }

    private static void send(final Object channel, final PacketWrapper<?> packet) {
        PacketEvents.getAPI().getProtocolManager().writePacket(channel, packet);
    }
}
