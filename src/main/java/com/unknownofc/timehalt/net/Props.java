/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.particle.Particle;
import com.github.retrooper.packetevents.protocol.particle.data.ParticleTrailData;
import com.github.retrooper.packetevents.protocol.vector.positionpath.LinearPositionPath;
import com.github.retrooper.packetevents.protocol.vector.vecdelta.VecDelta;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

// Effects of other plugins around the caster (lasers, displays, particles). Opponents see them during a flash only.
final class Props {

    private static final int MAX_SPARKS = 64;
    private static final int MAX_PENDING = 512;

    private static final class Prop {

        private final WrapperPlayServerSpawnEntity spawn;
        private final Map<Integer, EntityData<?>> data = new LinkedHashMap<>();
        private final List<RawPacket> rest = new ArrayList<>(0);
        private Vector3d at;
        private float yaw;
        private float pitch;
        private float headYaw;
        private final Map<Integer, EntityData<?>> newData = new LinkedHashMap<>();
        private boolean moved;
        private boolean visible;

        private Prop(final WrapperPlayServerSpawnEntity spawn) {
            this.spawn = spawn;
            this.at = spawn.getPosition();
            this.yaw = spawn.getYaw();
            this.pitch = spawn.getPitch();
            this.headYaw = spawn.getHeadYaw();
        }

        private void turn(final float yaw, final float pitch) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.moved = true;
        }
    }

    private record Change(int tick, int id, @Nullable Prop born, @Nullable Consumer<Prop> effect) {
    }

    private record Spark(int tick, @Nullable RawPacket packet, @Nullable WrapperPlayServerParticle particle) {
    }

    private final Object channel;
    private final ArrayDeque<Change> changes = new ArrayDeque<>();
    private final ArrayDeque<Spark> sparks = new ArrayDeque<>();
    private final Int2ObjectMap<Prop> props = new Int2ObjectLinkedOpenHashMap<>();
    private final Int2ObjectMap<Prop> shown = new Int2ObjectLinkedOpenHashMap<>();
    private Vector3d offset = Vector3d.zero();

    Props(final Object channel) {
        this.channel = channel;
    }

    boolean has(final int entityId) {
        return this.props.containsKey(entityId);
    }

    boolean remembers(final int entityId) {
        return this.shown.containsKey(entityId) || this.changes.stream().anyMatch(change -> change.id == entityId);
    }

    void forget(final int entityId) {
        this.props.remove(entityId);
        this.changes.removeIf(change -> change.id == entityId);
        final Prop prop = this.shown.remove(entityId);
        if (prop != null && prop.visible) {
            this.write(new WrapperPlayServerDestroyEntities(entityId));
        }
    }

    void spawn(final PacketSendEvent event, final int tick) {
        final Prop prop = new Prop(Peek.decode(event, WrapperPlayServerSpawnEntity::new));
        final int id = prop.spawn.getEntityId();
        this.props.put(id, prop);
        this.changes.add(new Change(tick, id, prop, null));
        event.setCancelled(true);
    }

    int[] destroy(final int[] ids, final int tick) {
        return Arrays.stream(ids).filter(id -> {
            if (this.props.remove(id) == null) {
                return true;
            }
            this.changes.add(new Change(tick, id, null, null));
            return false;
        }).toArray();
    }

    void change(final PacketSendEvent event, final PacketType.Play.Server type, final int id, final int tick) {
        final Consumer<Prop> effect = switch (type) {
            case ENTITY_RELATIVE_MOVE -> {
                final VecDelta delta = new WrapperPlayServerEntityRelativeMove(event).getDelta();
                yield prop -> {
                    prop.at = delta.apply(prop.at);
                    prop.moved = true;
                };
            }
            case ENTITY_RELATIVE_MOVE_AND_ROTATION -> {
                final var packet = new WrapperPlayServerEntityRelativeMoveAndRotation(event);
                yield prop -> {
                    prop.at = packet.getDelta().apply(prop.at);
                    prop.turn(packet.getYaw(), packet.getPitch());
                };
            }
            case ENTITY_ROTATION -> {
                final var packet = new WrapperPlayServerEntityRotation(event);
                yield prop -> prop.turn(packet.getYaw(), packet.getPitch());
            }
            case ENTITY_POSITION_SYNC -> {
                final var packet = new WrapperPlayServerEntityPositionSync(event);
                yield prop -> {
                    prop.at = packet.getPosition().getEndPosition();
                    prop.turn(packet.getYRot(), packet.getXRot());
                };
            }
            case ENTITY_HEAD_LOOK -> {
                final float yaw = new WrapperPlayServerEntityHeadLook(event).getHeadYaw();
                yield prop -> {
                    prop.headYaw = yaw;
                    prop.moved = true;
                };
            }
            case ENTITY_METADATA -> {
                final List<EntityData<?>> data = new WrapperPlayServerEntityMetadata(event).getEntityMetadata();
                yield prop -> data.forEach(value -> {
                    prop.data.put(value.getIndex(), value);
                    prop.newData.put(value.getIndex(), value);
                });
            }
            case ENTITY_VELOCITY, ENTITY_STATUS, ENTITY_TELEPORT -> prop -> {
            };
            default -> {
                final RawPacket packet = RawPacket.copyOf(event);
                yield prop -> {
                    prop.rest.add(packet);
                    if (prop.visible) {
                        packet.write(this.channel);
                    }
                };
            }
        };
        this.changes.add(new Change(tick, id, null, effect));
        event.setCancelled(true);
    }

    void spark(final PacketSendEvent event, final PacketType.Play.Server type, final int tick) {
        if (this.sparks.size() >= MAX_PENDING) {
            this.sparks.poll();
        }
        if (type == PacketType.Play.Server.PARTICLE) {
            this.sparks.add(new Spark(tick, null, new WrapperPlayServerParticle(event)));
        } else {
            this.sparks.add(new Spark(tick, RawPacket.copyOf(event), null));
        }
        event.setCancelled(true);
    }

    void play(final int untilTick, final Vector3d offset) {
        this.catchUp(untilTick);
        final boolean shifted = !offset.equals(this.offset);
        this.offset = offset;
        for (final Prop prop : this.shown.values()) {
            this.show(prop, shifted);
        }
        final long due = this.sparks.stream().takeWhile(spark -> spark.tick <= untilTick).count();
        for (long left = due; left > 0; left--) {
            final Spark spark = this.sparks.poll();
            if (left > MAX_SPARKS) {
                continue;
            }
            if (spark.particle != null) {
                this.write(shifted(spark.particle, offset));
            } else {
                spark.packet.write(this.channel);
            }
        }
    }

    void hide() {
        final int[] visible = this.shown.values().stream().filter(prop -> prop.visible).mapToInt(prop -> {
            prop.visible = false;
            return prop.spawn.getEntityId();
        }).toArray();
        if (visible.length > 0) {
            this.write(new WrapperPlayServerDestroyEntities(visible));
        }
    }

    void finish() {
        this.catchUp(Integer.MAX_VALUE);
        this.sparks.clear();
        final boolean shifted = !this.offset.equals(Vector3d.zero());
        this.offset = Vector3d.zero();
        for (final Prop prop : this.shown.values()) {
            this.show(prop, shifted);
        }
        this.props.clear();
        this.shown.clear();
    }

    private void catchUp(final int untilTick) {
        while (!this.changes.isEmpty() && this.changes.peek().tick <= untilTick) {
            final Change change = this.changes.poll();
            final Prop prop = this.shown.get(change.id);
            if (change.effect != null) {
                if (prop != null) {
                    change.effect.accept(prop);
                }
                continue;
            }
            if (prop != null && prop.visible) {
                this.write(new WrapperPlayServerDestroyEntities(change.id));
            }
            this.shown.remove(change.id);
            if (change.born != null) {
                this.shown.put(change.id, change.born);
            }
        }
    }

    private void show(final Prop prop, final boolean shifted) {
        final int id = prop.spawn.getEntityId();
        final Vector3d at = prop.at.add(this.offset);
        if (!prop.visible) {
            this.write(new WrapperPlayServerSpawnEntity(id, prop.spawn.getUUID(), prop.spawn.getEntityType(), at,
                prop.pitch, prop.yaw, prop.headYaw, prop.spawn.getData(), prop.spawn.getVelocity()));
            if (!prop.data.isEmpty()) {
                this.write(new WrapperPlayServerEntityMetadata(id, List.copyOf(prop.data.values())));
            }
            prop.rest.forEach(packet -> packet.write(this.channel));
            prop.visible = true;
        } else {
            if (prop.moved || shifted) {
                this.write(new WrapperPlayServerEntityPositionSync(id, new LinearPositionPath(at), prop.yaw, prop.pitch, prop.headYaw, false));
            }
            if (!prop.newData.isEmpty()) {
                this.write(new WrapperPlayServerEntityMetadata(id, List.copyOf(prop.newData.values())));
            }
        }
        prop.moved = false;
        prop.newData.clear();
    }

    private static WrapperPlayServerParticle shifted(final WrapperPlayServerParticle packet, final Vector3d offset) {
        final Particle<?> particle = packet.getParticle();
        if (particle.getData() instanceof final ParticleTrailData trail) {
            trail.setTarget(trail.getTarget().add(offset));
        }
        return new WrapperPlayServerParticle(particle, packet.isLongDistance(), packet.getPosition().add(offset), packet.getOffset(),
            packet.getMaxSpeedVec(), packet.getParticleCount(), packet.isAlwaysShow(), packet.getRandomizationType());
    }

    private void write(final PacketWrapper<?> packet) {
        PacketEvents.getAPI().getProtocolManager().writePacket(this.channel, packet);
    }
}
