/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

public final class OpponentFeed {

    private final int casterId;
    private final UUID casterUuid;
    private final Object casterKey;
    private final Map<Object, OpponentStream> streams = new ConcurrentHashMap<>();
    private volatile Anchor anchor;
    private volatile int tick;
    private volatile boolean finishing;
    private final Set<Integer> decoration = ConcurrentHashMap.newKeySet();

    OpponentFeed(final int casterId, final UUID casterUuid, final Object casterKey, final Anchor anchor, final IntSet decoration) {
        this.decoration.addAll(decoration);
        this.casterId = casterId;
        this.casterUuid = casterUuid;
        this.casterKey = casterKey;
        this.anchor = anchor;
    }

    public void watch(final Object channel) {
        this.streams.putIfAbsent(PacketGate.key(channel), new OpponentStream(this, channel));
    }

    public void tick(final int tick, final Anchor anchor) {
        this.tick = tick;
        this.anchor = anchor;
    }

    public void play(final int untilTick, final double offsetX, final double offsetY, final double offsetZ) {
        final long x = Math.round(offsetX * Motion.STEPS);
        final long y = Math.round(offsetY * Motion.STEPS);
        final long z = Math.round(offsetZ * Motion.STEPS);
        this.streams.values().forEach(stream -> PacketGate.inEventLoop(stream.channel(), () -> stream.play(untilTick, x, y, z)));
    }

    public void liven(final int entityId) {
        this.decoration.remove(entityId);
    }

    public void hideEffects() {
        this.streams.values().forEach(stream -> PacketGate.inEventLoop(stream.channel(), stream::hideEffects));
    }

    public void finish() {
        this.finishing = true;
        this.streams.values().forEach(stream -> PacketGate.inEventLoop(stream.channel(), stream::finish));
    }

    boolean isDone() {
        return this.finishing && this.streams.values().stream().allMatch(OpponentStream::isClosed);
    }

    void intercept(final PacketSendEvent event, final PacketType.Play.Server type, final Object key) {
        if (key == this.casterKey) {
            return;
        }
        OpponentStream stream = this.streams.get(key);
        if (!OpponentStream.concerns(event, type, this, stream)) {
            return;
        }
        if (stream == null) {
            if (this.finishing) {
                return;
            }
            stream = new OpponentStream(this, event.getChannel());
            this.streams.put(key, stream);
            if (this.finishing) {
                stream.finish();
                return;
            }
        }
        stream.intercept(event, type);
    }

    void forget(final Object key) {
        this.streams.remove(key);
    }

    int casterId() {
        return this.casterId;
    }

    boolean isCaster(final Object waypointId) {
        return this.casterUuid.equals(waypointId);
    }

    Anchor anchor() {
        return this.anchor;
    }

    boolean isEffect(final int entityId, final @Nullable EntityType type, final Vector3d at) {
        return CasterView.isEffect(type) && !this.decoration.contains(entityId) && this.anchor.isOwn(at);
    }

    int tick() {
        return this.tick;
    }
}
