/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemSwingAnimation;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntitySoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerExplosion;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerHurtAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSwingAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTickingState;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTickingStep;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWaypoint;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import org.jetbrains.annotations.Nullable;

// The caster's screen. Packets about everyone else are held back and replayed at world speed.
// Public methods only leave work for his network thread.
public final class CasterView {

    // Added to the id of an attacked entity, so the server does not hit it where it really stands
    private static final int TARGET_ID_BASE = Integer.MIN_VALUE;
    private static final int AWAKE_TICKS = 12;
    private static final double EXPLOSION_RADIUS = 4.0;
    private static final double ENTITY_SOUND_RADIUS = 2.5;
    private static final int CROWD = 128;
    private static final double WAKE_DISTANCE = 48.0;
    private static final int MAX_HISTORY = 50_000;
    private static final int MAX_SWING_TICKS = 400;
    private static final int HEALTH_INDEX = 9;

    private final Object channel;
    private final int selfId;
    private final IntSet targetIds;
    private final double worldSpeed;
    private final boolean slowMobs;
    private final boolean bedrock;
    private final @Nullable IntConsumer attacks;
    private final boolean freezes;
    private final Runnable onReleased;
    private Anchor anchor;
    private int tick;
    private final Int2ObjectMap<Track> tracks = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Track> fading = new Int2ObjectOpenHashMap<>();
    private final Set<Track> busy = new ReferenceLinkedOpenHashSet<>();
    private final ArrayDeque<Entry> history = new ArrayDeque<>(512);
    private final Int2ObjectMap<RawPacket> passengers = new Int2ObjectLinkedOpenHashMap<>();
    private final IntSet decorations = new IntOpenHashSet();
    private final Map<Object, RawPacket> waypoints = new HashMap<>();
    private final List<RawPacket> waypointChanges = new ArrayList<>();
    private int beats;
    private int awakeUntil;
    private double owed;
    private boolean frozen;
    private float tickRate;
    private @Nullable Vector3d explosion;
    private int explodedAt = -1;
    private boolean active;
    private boolean writing;

    CasterView(
        final Object channel, final int selfId, final IntSet targetIds, final List<Neighbor> neighbors, final Anchor anchor,
        final ViewRules rules, final Runnable onReleased
    ) {
        this.channel = channel;
        this.selfId = selfId;
        this.targetIds = targetIds;
        this.anchor = anchor;
        this.worldSpeed = rules.worldSpeed();
        this.slowMobs = rules.slowMobs();
        this.bedrock = rules.bedrock();
        this.attacks = rules.attacks();
        this.freezes = !this.bedrock || this.worldSpeed == 0.0;
        this.onReleased = onReleased;
        for (final Neighbor neighbor : neighbors) {
            final Track track = new Track(neighbor.id(), neighbor.player() || this.bedrock && neighbor.living(), neighbor.exact(), -1.0,
                new Vector3d(neighbor.x(), neighbor.y(), neighbor.z()), neighbor.yaw(), neighbor.pitch(), neighbor.yaw());
            track.live = neighbor.free() || !this.freezes && !neighbor.living();
            track.effect = neighbor.free();
            this.tracks.put(neighbor.id(), track);
        }
    }

    public void tick(final int tick, final Anchor anchor) {
        PacketGate.inEventLoop(this.channel, () -> {
            this.tick = tick;
            this.anchor = anchor;
        });
    }

    public void play(final Beat beat) {
        PacketGate.inEventLoop(this.channel, () -> this.playNow(beat));
    }

    public void observe(final int time, final List<Sample> samples) {
        if (this.bedrock) {
            return;
        }
        PacketGate.inEventLoop(this.channel, () -> {
            for (final Sample sample : samples) {
                final Track track = this.active ? this.tracks.get(sample.id()) : null;
                if (track != null && !track.live) {
                    track.sampled(time, sample);
                    this.busy.add(track);
                }
            }
        });
    }

    public void decorate(final int entityId) {
        PacketGate.inEventLoop(this.channel, () -> this.decorations.add(entityId));
    }

    public void wakeFor(final int ticks) {
        PacketGate.inEventLoop(this.channel, () -> this.awakeUntil = Math.max(this.awakeUntil, this.tick + ticks));
    }

    public void addTarget(final int entityId) {
        PacketGate.inEventLoop(this.channel, () -> this.targetIds.add(entityId));
    }

    public void flinch(final int entityId) {
        PacketGate.inEventLoop(this.channel, () -> {
            final Track track = this.active ? this.tracks.get(entityId) : null;
            if (track != null && track.visible) {
                this.writeNow(new WrapperPlayServerHurtAnimation(entityId, 0.0F));
            }
        });
    }

    public void fell(final int entityId) {
        PacketGate.inEventLoop(this.channel, () -> {
            final Track track = this.active ? this.tracks.get(entityId) : null;
            if (track != null && track.visible) {
                track.fallen = true;
                this.writeNow(new WrapperPlayServerEntityMetadata(entityId,
                    List.<EntityData<?>>of(new EntityData<>(HEALTH_INDEX, EntityDataTypes.FLOAT, 0.0F))));
            }
        });
    }

    public static boolean isTargetId(final int entityId) {
        return entityId < 0;
    }

    public static int realId(final int targetId) {
        return targetId - TARGET_ID_BASE;
    }

    public void release(final float tickRate, final boolean serverFrozen) {
        PacketGate.inEventLoop(this.channel, () -> this.releaseNow(tickRate, serverFrozen));
    }

    void begin(final float tickRate) {
        this.active = true;
        this.tickRate = tickRate;
        if (this.freezes) {
            this.writing = true;
            this.freeze(true);
            this.writing = false;
            ChannelHelper.flush(this.channel);
        }
    }

    void redirectAttack(final PacketReceiveEvent event) {
        if (!this.active) {
            return;
        }
        final int target = Peek.varInt(event);
        if (!this.targetIds.contains(target)) {
            return;
        }
        if (this.attacks != null) {
            event.setCancelled(true);
            this.attacks.accept(target);
        } else {
            final WrapperPlayClientAttack attack = new WrapperPlayClientAttack(event);
            attack.setEntityId(TARGET_ID_BASE + target);
            event.markForReEncode(true);
        }
    }

    void intercept(final PacketSendEvent event, final PacketType.Play.Server type) {
        if (!this.active || this.writing) {
            return;
        }
        switch (type) {
            case ENTITY_RELATIVE_MOVE -> {
                final Track track = this.mover(Peek.varInt(event));
                if (track != null) {
                    final var packet = new WrapperPlayServerEntityRelativeMove(event);
                    track.moved(this.tick, packet.getDelta(), packet.isOnGround());
                    this.keepMovement(track, event);
                }
            }
            case ENTITY_RELATIVE_MOVE_AND_ROTATION -> {
                final Track track = this.mover(Peek.varInt(event));
                if (track != null) {
                    final var packet = new WrapperPlayServerEntityRelativeMoveAndRotation(event);
                    track.moved(this.tick, packet.getDelta(), packet.isOnGround());
                    track.turned(this.tick, packet.getYaw(), packet.getPitch(), packet.isOnGround());
                    this.keepMovement(track, event);
                }
            }
            case ENTITY_ROTATION -> {
                final Track track = this.mover(Peek.varInt(event));
                if (track != null) {
                    final var packet = new WrapperPlayServerEntityRotation(event);
                    track.turned(this.tick, packet.getYaw(), packet.getPitch(), packet.isOnGround());
                    this.keepMovement(track, event);
                }
            }
            case ENTITY_POSITION_SYNC -> {
                final Track track = this.mover(Peek.varInt(event));
                if (track != null) {
                    final var packet = new WrapperPlayServerEntityPositionSync(event);
                    track.synced(this.tick, packet.getPosition(), packet.getYRot(), packet.getXRot(), packet.getYHeadRot(), packet.isOnGround());
                    this.keepMovement(track, event);
                }
            }
            case ENTITY_HEAD_LOOK -> {
                final Track track = this.track(Peek.varInt(event));
                if (track != null) {
                    track.headTurned(this.tick, new WrapperPlayServerEntityHeadLook(event).getHeadYaw());
                    this.keepMovement(track, event);
                }
            }
            case ENTITY_VELOCITY -> {
                final Track track = this.track(Peek.varInt(event));
                if (track != null) {
                    track.pushed(this.tick, RawPacket.copyOf(event));
                    event.setCancelled(true);
                }
            }
            case SPAWN_ENTITY -> this.spawn(event);
            case DESTROY_ENTITIES -> this.destroy(event);
            case ENTITY_METADATA, ENTITY_EQUIPMENT, UPDATE_ATTRIBUTES, ENTITY_EFFECT, REMOVE_ENTITY_EFFECT, ENTITY_TELEPORT,
                 MOVE_MINECART, PROJECTILE_POWER, ADD_ENTITY_MOTION, BLOCK_BREAK_ANIMATION -> this.keep(this.track(Peek.varInt(event)), event);
            case ENTITY_STATUS, ATTACH_ENTITY -> this.keep(this.track(Peek.rawInt(event)), event);
            case SET_PASSENGERS -> {
                final Track track = this.track(Peek.varInt(event));
                if (track != null) {
                    this.passengers.put(track.id, RawPacket.copyOf(event));
                    this.keep(track, event);
                }
            }
            case COLLECT_ITEM -> {
                final Track track = this.track(Peek.varInt(event));
                if (track == null || Peek.secondVarInt(event) != this.selfId) {
                    this.keep(track, event);
                } else if (track.visible) {
                    this.goLive(track);
                } else {
                    event.setCancelled(true);
                }
            }
            case WAYPOINT -> {
                final var packet = Peek.decode(event, WrapperPlayServerWaypoint::new);
                final Object id = packet.getWaypoint().getIdentifier().get();
                if (packet.getOperation() == WrapperPlayServerWaypoint.Operation.UPDATE) {
                    this.waypoints.put(id, RawPacket.copyOf(event));
                } else {
                    this.waypoints.remove(id);
                    this.waypointChanges.add(RawPacket.copyOf(event));
                }
                event.setCancelled(true);
            }

            case SWING_ANIMATION -> {
                final var packet = Peek.decode(event, WrapperPlayServerSwingAnimation::new);
                final Track track = this.track(packet.getEntityId());
                if (track != null) {
                    event.setCancelled(true);
                    if (track.walks) {
                        this.keepMoment(track, null, new WrapperPlayServerSwingAnimation(track.id, packet.getHand(), this.slowed(packet.getAnimation())));
                    }
                }
            }
            case ENTITY_ANIMATION, HURT_ANIMATION, DAMAGE_EVENT -> {
                final Track track = this.track(Peek.varInt(event));
                if (track != null) {
                    event.setCancelled(true);
                    if (track.walks) {
                        this.keepMoment(track, RawPacket.copyOf(event), null);
                    }
                }
            }
            case ENTITY_SOUND_EFFECT -> {
                final int id = Peek.decode(event, WrapperPlayServerEntitySoundEffect::new).getEntityId();
                if (id != this.selfId) {
                    this.sound(event, this.track(id));
                }
            }
            case SOUND_EFFECT -> {
                final var sound = Peek.decode(event, WrapperPlayServerSoundEffect::new);
                final Vector3d at = sound.getPosition();
                if (!this.anchor.isOwn(at)) {
                    this.sound(event, this.source(at));
                } else if (PacketGate.isSound(sound.getSound(), Sounds.ENTITY_PLAYER_ATTACK_NODAMAGE)) {
                    event.setCancelled(true);
                }
            }
            case EFFECT -> {
                final Vector3i at = Peek.decode(event, WrapperPlayServerEffect::new).getPosition();
                this.effect(event, new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5));
            }
            case PARTICLE -> this.effect(event, Peek.decode(event, WrapperPlayServerParticle::new).getPosition());
            case EXPLOSION -> {
                final var packet = new WrapperPlayServerExplosion(event);
                this.explosion = packet.getPosition();
                this.explodedAt = this.tick;
                packet.setKnockback(null);
                event.markForReEncode(true);
                event.setCancelled(this.worldSpeed == 0.0);
            }

            // /tick must not wake the client up
            case TIME_UPDATE, TICKING_STATE, TICKING_STEP -> event.setCancelled(this.freezes);

            case RESPAWN, JOIN_GAME, CONFIGURATION_START -> this.releaseNow(20.0F, false);
            default -> {
            }
        }
    }

    private @Nullable Track track(final int id) {
        if (id == this.selfId) {
            return null;
        }
        final Track track = this.tracks.computeIfAbsent(id, Track::new);
        return track.live ? null : track;
    }

    private @Nullable Track mover(final int id) {
        final Track track = this.track(id);
        if (track == null && id != this.selfId && this.tracks.get(id).effect) {
            this.wake();
        }
        return track;
    }

    private void wake() {
        this.awakeUntil = Math.max(this.awakeUntil, this.tick + AWAKE_TICKS);
    }

    private void effect(final PacketSendEvent event, final Vector3d at) {
        if (this.anchor.isOwn(at)) {
            this.wake();
        } else if (this.worldSpeed == 0.0) {
            event.setCancelled(true);
        }
    }

    private void keepMovement(final Track track, final PacketSendEvent event) {
        this.busy.add(track);
        event.setCancelled(true);
    }

    private void keep(final @Nullable Track track, final PacketSendEvent event) {
        if (track != null) {
            this.keep(track, new Entry(this.tick, Entry.Kind.STATE, track, RawPacket.copyOf(event), null));
            event.setCancelled(true);
        }
    }

    private void keepMoment(final Track track, final @Nullable RawPacket raw, final @Nullable PacketWrapper<?> packet) {
        if (this.worldSpeed > 0.0 && this.history.size() < MAX_HISTORY) {
            this.keep(track, new Entry(this.tick, Entry.Kind.MOMENT, track, raw, packet));
        }
    }

    private void keep(final Track carrier, final Entry entry) {
        carrier.log.add(entry);
        this.history.add(entry);
        this.busy.add(carrier);
    }

    private ItemSwingAnimation slowed(final ItemSwingAnimation swing) {
        final double ticks = this.worldSpeed == 0.0 ? MAX_SWING_TICKS : Math.min(MAX_SWING_TICKS, swing.getDuration() / this.worldSpeed);
        return new ItemSwingAnimation(swing.getType(), (int) Math.round(ticks));
    }

    private @Nullable Track source(final Vector3d at) {
        for (final Track track : this.busy) {
            if (track.isNear(at, ENTITY_SOUND_RADIUS)) {
                return track;
            }
        }
        return null;
    }

    private void sound(final PacketSendEvent event, final @Nullable Track source) {
        event.setCancelled(true);
        if (this.worldSpeed == 0.0) {
            return;
        }
        final RawPacket slowed = RawPacket.copyOf(event).slowedSound();
        if (source != null && this.busy.contains(source)) {
            this.keepMoment(source, slowed, null);
        } else {
            this.writing = true;
            slowed.write(this.channel);
            this.writing = false;
        }
    }

    private void spawn(final PacketSendEvent event) {
        final var packet = Peek.decode(event, WrapperPlayServerSpawnEntity::new);
        final int id = packet.getEntityId();
        if (id == this.selfId) {
            return;
        }
        final EntityType type = packet.getEntityType();
        final boolean living = type != null && type.isInstanceOf(EntityTypes.LIVINGENTITY);
        final Track track = new Track(id, type == EntityTypes.PLAYER || this.bedrock && living, true, this.tick,
            packet.getPosition(), packet.getYaw(), packet.getPitch(), packet.getHeadYaw());
        final Track before = this.tracks.put(id, track);
        if (before != null && !before.live) {
            this.remove(before);
        }

        final Track old = this.fading.get(id);
        final boolean decoration = this.decorations.contains(id);
        final boolean free = !this.slowMobs && living && type != EntityTypes.PLAYER && !isEffect(type);
        track.effect = !decoration && (free || isBoost(type, packet.getData(), this.selfId) || isEffect(type) && this.anchor.isOwn(packet.getPosition()));
        track.live = track.effect || decoration || !this.freezes && !living;
        if (track.live) {
            if (old != null) {
                this.goLive(old);
            }
            if (track.effect) {
                this.wake();
            }
            return;
        }
        track.visible = false;
        Track carrier = old;
        if (carrier == null && type != null && isProjectile(type)) {
            carrier = this.tracks.get(packet.getData());
            if (carrier != null && (carrier.live || !carrier.visible || !this.busy.contains(carrier))) {
                carrier = null;
            }
        }
        track.waits = carrier != null;
        this.keep(carrier == null ? track : carrier, new Entry(this.tick, Entry.Kind.SPAWN, track, RawPacket.copyOf(event), null));
        event.setCancelled(true);
    }

    static boolean isEffect(final @Nullable EntityType type) {
        return type != null && (type.isInstanceOf(EntityTypes.DISPLAY) || type == EntityTypes.INTERACTION || type == EntityTypes.MARKER || type == EntityTypes.ARMOR_STAND);
    }

    static boolean isBoost(final @Nullable EntityType type, final int ownerId, final int playerId) {
        return type == EntityTypes.FIREWORK_ROCKET && ownerId == playerId;
    }

    private static boolean isProjectile(final EntityType type) {
        return type.isInstanceOf(EntityTypes.PROJECTILE_ABSTRACT) || type.isInstanceOf(EntityTypes.ABSTRACT_ARROW)
            || type.isInstanceOf(EntityTypes.ABSTRACT_FIREBALL) || type == EntityTypes.FISHING_BOBBER;
    }

    private void destroy(final PacketSendEvent event) {
        final int[] ids = Peek.decode(event, WrapperPlayServerDestroyEntities::new).getEntityIds();
        final int[] atOnce = Arrays.stream(ids).filter(id -> {
            if (id == this.selfId) {
                return true;
            }
            Track track = this.tracks.remove(id);
            if (track == null) {
                track = new Track(id);
            }
            if (track.live) {
                return true;
            }
            if (!track.walks && track.visible && this.tick == this.explodedAt && track.isNear(this.explosion, EXPLOSION_RADIUS)) {
                this.goLive(track);
                track.visible = false;
                return true;
            }
            this.remove(track);
            return false;
        }).toArray();
        if (atOnce.length == ids.length) {
            return;
        }
        event.setCancelled(true);
        if (atOnce.length > 0) {
            this.writeNow(new WrapperPlayServerDestroyEntities(atOnce));
        }
    }

    private void remove(final Track track) {
        track.gone = true;
        this.passengers.remove(track.id);
        this.fading.put(track.id, track);
        this.keep(track, new Entry(this.tick, Entry.Kind.DESTROY, track, null, null));
    }

    private void goLive(final Track track) {
        this.writing = true;
        track.log.forEach(entry -> this.show(entry, true));
        if (track.visible) {
            track.settle(this.channel);
        }
        this.writing = false;
        track.live = true;
    }

    private void playNow(final Beat beat) {
        if (!this.active) {
            return;
        }
        this.writing = true;
        try {
            this.beats++;
            final boolean runs = this.runs(beat);
            this.showNews(beat, runs);
            if (runs && this.frozen) {
                this.write(new WrapperPlayServerTickingStep(1));
            }
            this.busy.removeIf(track -> track.live || !track.waits && track.isOver() && (!track.visible || track.isUpToDate()));
            while (!this.history.isEmpty() && this.history.peek().isShown()) {
                this.history.poll();
            }
        } finally {
            this.writing = false;
        }
        ChannelHelper.flush(this.channel);
    }

    private boolean runs(final Beat beat) {
        if (!this.freezes) {
            return true;
        }
        final boolean awake = beat.isRush() || this.tick <= this.awakeUntil;
        if (awake == this.frozen) {
            this.freeze(!awake);
        }
        if (awake) {
            return true;
        }
        this.owed += beat.step();
        if (this.owed < 1.0) {
            return false;
        }
        this.owed -= 1.0;
        return true;
    }

    private void freeze(final boolean frozen) {
        this.frozen = frozen;
        this.owed = 0.0;
        this.write(new WrapperPlayServerTickingState(this.tickRate, frozen));
    }

    private void showNews(final Beat beat, final boolean runs) {
        final int crowd = 1 + this.busy.size() / CROWD;
        for (final Track track : this.busy) {
            if (track.live || track.waits || track.fallen && !beat.isRush()) {
                continue;
            }
            final double now = track.advance(beat);
            while (!track.log.isEmpty() && track.log.peek().tick() <= now) {
                this.show(track.log.poll(), beat.isRush());
            }
            if (!track.visible) {
                continue;
            }
            final boolean turn = track.walks && !this.bedrock || Math.floorMod(track.id + this.beats, crowd) == 0;
            if (track.canWalk()) {
                // clients only move mobs while their world is running
                if (!track.walks && this.worldSpeed > 0.0 && !track.isUpToDate() && track.isSeenWithin(this.anchor, WAKE_DISTANCE)) {
                    this.wake();
                }
                if (turn && (track.walks || runs)) {
                    track.walk(this.channel);
                }
            } else if (!this.bedrock && turn && track.isDue(this.anchor)) {
                track.place(this.channel, this.beats);
            }
        }
    }

    private void show(final Entry entry, final boolean rushed) {
        if (!entry.isNews()) {
            return;
        }
        final Track track = entry.track();
        switch (entry.kind()) {
            case SPAWN -> {
                track.waits = false;
                if (!rushed || !track.gone) {
                    entry.write(this.channel);
                    track.visible = true;
                }
            }
            case DESTROY -> {
                this.fading.remove(track.id, track);
                if (track.visible) {
                    track.visible = false;
                    this.write(new WrapperPlayServerDestroyEntities(track.id));
                }
            }
            case STATE -> {
                if (track.visible) {
                    entry.write(this.channel);
                }
            }
            case MOMENT -> {
                if (!rushed && track.visible) {
                    entry.write(this.channel);
                }
            }
        }
    }

    private void releaseNow(final float tickRate, final boolean serverFrozen) {
        if (!this.active) {
            return;
        }
        this.active = false;
        this.writing = true;
        try {
            if (this.freezes) {
                this.write(new WrapperPlayServerTickingState(tickRate, serverFrozen));
            }
            this.history.forEach(entry -> this.show(entry, true));
            for (final Track track : this.tracks.values()) {
                if (track.visible && !track.live) {
                    track.settle(this.channel);
                }
            }

            this.passengers.values().forEach(packet -> packet.write(this.channel));
            this.waypointChanges.forEach(packet -> packet.write(this.channel));
            this.waypoints.values().forEach(packet -> packet.write(this.channel));
        } finally {
            this.writing = false;
            this.tracks.clear();
            this.fading.clear();
            this.busy.clear();
            this.history.clear();
            this.passengers.clear();
            this.waypoints.clear();
            this.waypointChanges.clear();
            this.onReleased.run();
        }
        ChannelHelper.flush(this.channel);
    }

    private void write(final PacketWrapper<?> packet) {
        PacketEvents.getAPI().getProtocolManager().writePacket(this.channel, packet);
    }

    private void writeNow(final PacketWrapper<?> packet) {
        final boolean before = this.writing;
        this.writing = true;
        this.write(packet);
        this.writing = before;
        ChannelHelper.flush(this.channel);
    }
}
