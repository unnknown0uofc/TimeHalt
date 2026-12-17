/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockBreakAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntitySoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWaypoint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

// One opponent's screen: the caster's packets wait here until the next flash
final class OpponentStream {

    private static final int MAX_SOUNDS_PER_PLAY = 2;
    private static final int MAX_QUEUE = 4096;

    private final OpponentFeed feed;
    private final Object channel;
    private final ArrayDeque<Item> queue = new ArrayDeque<>(128);
    private long offsetX;
    private long offsetY;
    private long offsetZ;
    private final Props props;
    private boolean writing;
    private volatile boolean closed;

    OpponentStream(final OpponentFeed feed, final Object channel) {
        this.feed = feed;
        this.channel = channel;
        this.props = new Props(channel);
    }

    static boolean concerns(final PacketSendEvent event, final PacketType.Play.Server type, final OpponentFeed feed, final @Nullable OpponentStream stream) {
        return switch (type) {
            case ENTITY_RELATIVE_MOVE, ENTITY_RELATIVE_MOVE_AND_ROTATION, ENTITY_ROTATION, ENTITY_HEAD_LOOK,
                 ENTITY_POSITION_SYNC, ENTITY_TELEPORT, ENTITY_VELOCITY, ENTITY_METADATA, ENTITY_EQUIPMENT,
                 ENTITY_ANIMATION, SWING_ANIMATION, HURT_ANIMATION, DAMAGE_EVENT, UPDATE_ATTRIBUTES, ENTITY_EFFECT,
                 REMOVE_ENTITY_EFFECT, SET_PASSENGERS -> {
                final int id = Peek.varInt(event);
                yield id == feed.casterId() || stream != null && stream.props.has(id);
            }
            case SPAWN_ENTITY -> {
                final var packet = Peek.decode(event, WrapperPlayServerSpawnEntity::new);
                yield packet.getEntityId() == feed.casterId() || isEffect(packet, feed) || stream != null && stream.props.remembers(packet.getEntityId());
            }
            case BLOCK_BREAK_ANIMATION -> Peek.varInt(event) == feed.casterId()
                || feed.anchor().isOwn(center(Peek.decode(event, WrapperPlayServerBlockBreakAnimation::new).getBlockPosition()));
            case EFFECT -> feed.anchor().isOwn(center(Peek.decode(event, WrapperPlayServerEffect::new).getPosition()));
            case PARTICLE -> feed.anchor().isOwn(Peek.decode(event, WrapperPlayServerParticle::new).getPosition());
            case ENTITY_STATUS -> Peek.rawInt(event) == feed.casterId();
            case COLLECT_ITEM -> Peek.secondVarInt(event) == feed.casterId();
            case DESTROY_ENTITIES -> {
                for (final int id : Peek.decode(event, WrapperPlayServerDestroyEntities::new).getEntityIds()) {
                    if (id == feed.casterId() || stream != null && stream.props.has(id)) {
                        yield true;
                    }
                }
                yield false;
            }
            case ENTITY_SOUND_EFFECT -> Peek.decode(event, WrapperPlayServerEntitySoundEffect::new).getEntityId() == feed.casterId();
            case SOUND_EFFECT -> feed.anchor().isOwn(Peek.decode(event, WrapperPlayServerSoundEffect::new).getPosition());

            case WAYPOINT -> feed.isCaster(Peek.decode(event, WrapperPlayServerWaypoint::new).getWaypoint().getIdentifier().get());
            default -> false;
        };
    }

    private static boolean isEffect(final WrapperPlayServerSpawnEntity packet, final OpponentFeed feed) {
        return CasterView.isBoost(packet.getEntityType(), packet.getData(), feed.casterId())
            || feed.isEffect(packet.getEntityId(), packet.getEntityType(), packet.getPosition());
    }

    private static Vector3d center(final Vector3i block) {
        return new Vector3d(block.x + 0.5, block.y + 0.5, block.z + 0.5);
    }

    void intercept(final PacketSendEvent event, final PacketType.Play.Server type) {
        if (this.closed || this.writing || this.interceptEffect(event, type)) {
            return;
        }
        if (this.queue.size() >= MAX_QUEUE) {
            this.play(Integer.MAX_VALUE, 0L, 0L, 0L);
        }
        final int tick = this.feed.tick();
        switch (type) {
            case ENTITY_RELATIVE_MOVE -> {
                final var packet = new WrapperPlayServerEntityRelativeMove(event);
                this.lastMotion(tick).move(packet.getDelta(), packet.isOnGround());
            }
            case ENTITY_RELATIVE_MOVE_AND_ROTATION -> {
                final var packet = new WrapperPlayServerEntityRelativeMoveAndRotation(event);
                final Motion motion = this.lastMotion(tick);
                motion.move(packet.getDelta(), packet.isOnGround());
                motion.turn(packet.getYaw(), packet.getPitch(), packet.isOnGround());
            }
            case ENTITY_ROTATION -> {
                final var packet = new WrapperPlayServerEntityRotation(event);
                this.lastMotion(tick).turn(packet.getYaw(), packet.getPitch(), packet.isOnGround());
            }
            case ENTITY_POSITION_SYNC -> {
                final var packet = new WrapperPlayServerEntityPositionSync(event);
                final Motion motion = new Motion();
                motion.turn(packet.getYRot(), packet.getXRot(), packet.isOnGround());
                this.queue.add(new Item(tick, Kind.POSITION, null, motion, packet.getPosition().getEndPosition(), packet.getYHeadRot()));
            }
            case SPAWN_ENTITY -> this.queue.add(new Item(tick, Kind.SPAWN, RawPacket.copyOf(event)));
            case DESTROY_ENTITIES -> this.queue.add(new Item(tick, Kind.DESTROY, RawPacket.copyOf(event)));
            case ENTITY_TELEPORT -> this.queue.add(new Item(tick, Kind.TELEPORT, RawPacket.copyOf(event)));
            case ENTITY_HEAD_LOOK -> this.queue.add(new Item(tick, Kind.HEAD, RawPacket.copyOf(event)));
            case SWING_ANIMATION -> this.queue.add(new Item(tick, Kind.SWING, RawPacket.copyOf(event)));
            case SOUND_EFFECT -> {
                if (!PacketGate.isSound(Peek.decode(event, WrapperPlayServerSoundEffect::new).getSound(), Sounds.ENTITY_PLAYER_ATTACK_NODAMAGE)) {
                    this.queue.add(new Item(tick, Kind.SOUND, RawPacket.copyOf(event)));
                }
            }
            case ENTITY_SOUND_EFFECT -> this.queue.add(new Item(tick, Kind.SOUND, RawPacket.copyOf(event)));
            case WAYPOINT -> this.queue.add(new Item(tick, Kind.WAYPOINT, RawPacket.copyOf(event)));
            default -> this.queue.add(new Item(tick, Kind.STATE, RawPacket.copyOf(event)));
        }
        event.setCancelled(true);
    }

    private boolean interceptEffect(final PacketSendEvent event, final PacketType.Play.Server type) {
        final int tick = this.feed.tick();
        switch (type) {
            case PARTICLE, EFFECT -> this.props.spark(event, type, tick);
            case BLOCK_BREAK_ANIMATION -> {
                if (Peek.varInt(event) == this.feed.casterId()) {
                    return false;
                }
                this.props.spark(event, type, tick);
            }
            case SPAWN_ENTITY -> {
                final int id = Peek.varInt(event);
                if (id == this.feed.casterId()) {
                    return false;
                }
                if (isEffect(Peek.decode(event, WrapperPlayServerSpawnEntity::new), this.feed)) {
                    this.props.spawn(event, tick);
                } else {
                    this.props.forget(id);
                }
            }
            case DESTROY_ENTITIES -> {
                final var packet = Peek.decode(event, WrapperPlayServerDestroyEntities::new);
                final int[] rest = this.props.destroy(packet.getEntityIds(), tick);
                if (rest.length == packet.getEntityIds().length || Arrays.stream(rest).anyMatch(id -> id == this.feed.casterId())) {
                    return false;
                }
                if (rest.length == 0) {
                    event.setCancelled(true);
                } else {
                    new WrapperPlayServerDestroyEntities(event).setEntityIds(rest);
                    event.markForReEncode(true);
                }
            }
            case SOUND_EFFECT, ENTITY_SOUND_EFFECT, ENTITY_STATUS, COLLECT_ITEM, WAYPOINT -> {
                return false;
            }
            default -> {
                final int id = Peek.varInt(event);
                if (id == this.feed.casterId()) {
                    return false;
                }
                this.props.change(event, type, id, tick);
            }
        }
        return true;
    }

    private Motion lastMotion(final int tick) {
        final Item last = this.queue.peekLast();
        if (last != null && last.kind == Kind.MOVE && last.tick == tick) {
            return last.motion;
        }
        final Motion motion = new Motion();
        this.queue.add(new Item(tick, Kind.MOVE, null, motion, null, 0.0F));
        return motion;
    }

    void play(final int untilTick, final long offsetX, final long offsetY, final long offsetZ) {
        if (!this.closed) {
            this.write(untilTick, offsetX, offsetY, offsetZ);
            ChannelHelper.flush(this.channel);
        }
    }

    private void write(final int untilTick, final long offsetX, final long offsetY, final long offsetZ) {
        this.writing = true;
        try {
            final List<RawPacket> states = new ArrayList<>();
            Motion motion = new Motion();
            Item position = null;
            RawPacket head = null;
            RawPacket swing = null;
            RawPacket waypoint = null;
            boolean exists = true;
            int sounds = 0;
            for (Item item = this.queue.peek(); item != null && item.tick <= untilTick; item = this.queue.peek()) {
                this.queue.poll();
                switch (item.kind) {
                    case MOVE -> motion.add(item.motion);
                    case POSITION -> {
                        position = item;
                        motion = item.motion;
                        head = Motion.syncsTurnHeads() ? null : head;
                    }
                    case TELEPORT -> {
                        this.writeMotion(motion, position, this.offsetX, this.offsetY, this.offsetZ);
                        motion = new Motion();
                        position = null;
                        item.packet.write(this.channel);
                    }
                    case SPAWN, DESTROY -> {
                        motion = new Motion();
                        position = null;
                        head = null;
                        swing = null;
                        states.clear();
                        this.offsetX = 0L;
                        this.offsetY = 0L;
                        this.offsetZ = 0L;
                        exists = item.kind == Kind.SPAWN;
                        item.packet.write(this.channel);
                    }
                    case HEAD -> head = item.packet;
                    case SWING -> swing = item.packet;
                    case WAYPOINT -> waypoint = item.packet;
                    case SOUND -> {
                        if (sounds++ < MAX_SOUNDS_PER_PLAY) {
                            states.add(item.packet);
                        }
                    }
                    case STATE -> states.add(item.packet);
                }
            }
            if (exists) {
                this.writeMotion(motion, position, offsetX, offsetY, offsetZ);
                for (final RawPacket state : states) {
                    state.write(this.channel);
                }
                write(head, this.channel);
                write(swing, this.channel);
            }
            write(waypoint, this.channel);
            this.props.play(untilTick, new Vector3d(this.offsetX / Motion.STEPS, this.offsetY / Motion.STEPS, this.offsetZ / Motion.STEPS));
        } finally {
            this.writing = false;
        }
    }

    void hideEffects() {
        if (!this.closed) {
            this.writing = true;
            this.props.hide();
            this.writing = false;
            ChannelHelper.flush(this.channel);
        }
    }

    void finish() {
        if (this.closed) {
            return;
        }
        this.write(Integer.MAX_VALUE, 0L, 0L, 0L);
        this.writing = true;
        this.props.finish();
        this.writing = false;
        this.closed = true;
        ChannelHelper.flush(this.channel);
    }

    boolean isClosed() {
        return this.closed;
    }

    Object channel() {
        return this.channel;
    }

    private void writeMotion(final Motion motion, final Item position, final long toX, final long toY, final long toZ) {
        if (position != null) {
            motion.shift(toX, toY, toZ);
            motion.writeFrom(this.channel, this.feed.casterId(), position.position.x, position.position.y, position.position.z, position.headYaw, Motion.Pace.DASH);
        } else {
            motion.shift(toX - this.offsetX, toY - this.offsetY, toZ - this.offsetZ);
            motion.write(this.channel, this.feed.casterId(), Motion.Pace.DASH);
        }
        this.offsetX = toX;
        this.offsetY = toY;
        this.offsetZ = toZ;
    }

    private static void write(final RawPacket packet, final Object channel) {
        if (packet != null) {
            packet.write(channel);
        }
    }

    private enum Kind {
        MOVE, POSITION, TELEPORT, SPAWN, DESTROY, HEAD, SWING, SOUND, WAYPOINT, STATE
    }

    private record Item(int tick, Kind kind, RawPacket packet, Motion motion, Vector3d position, float headYaw) {

        Item(final int tick, final Kind kind, final RawPacket packet) {
            this(tick, kind, packet, null, null, 0.0F);
        }
    }
}
