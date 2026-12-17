/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.UserDisconnectEvent;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.sound.Sound;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.locks.LockSupport;
import org.jetbrains.annotations.Nullable;

public final class PacketGate extends PacketListenerAbstract {

    private static final long MAX_DRAIN_NANOS = 500_000_000L;

    private final Map<Object, CasterView> casters = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<OpponentFeed> feeds = new CopyOnWriteArrayList<>();
    private volatile boolean idle = true;

    // LOWEST: other packet plugins should only see a packet when it is really sent
    public PacketGate() {
        super(PacketListenerPriority.LOWEST);
    }

    public CasterView slowDown(
        final Object channel, final int selfId, final IntSet targetIds, final List<Neighbor> neighbors, final Anchor anchor,
        final float tickRate, final ViewRules rules
    ) {
        final Object key = key(channel);
        final CasterView view = new CasterView(channel, selfId, targetIds, neighbors, anchor, rules, () -> {
            this.casters.remove(key);
            this.refresh();
        });
        inEventLoop(channel, () -> {
            this.casters.put(key, view);
            this.refresh();
            view.begin(tickRate);
        });
        return view;
    }

    public OpponentFeed open(final int casterId, final UUID casterUuid, final Object casterChannel, final Anchor anchor, final IntSet decoration) {
        final OpponentFeed feed = new OpponentFeed(casterId, casterUuid, key(casterChannel), anchor, decoration);
        this.feeds.add(feed);
        this.refresh();
        return feed;
    }

    public boolean close(final OpponentFeed feed) {
        if (!feed.isDone()) {
            return false;
        }
        this.feeds.remove(feed);
        this.refresh();
        return true;
    }

    public void drain() {
        final long deadline = System.nanoTime() + MAX_DRAIN_NANOS;
        while (!this.idle && System.nanoTime() < deadline) {
            this.feeds.forEach(this::close);
            LockSupport.parkNanos(1_000_000L);
        }
    }

    private synchronized void refresh() {
        this.idle = this.casters.isEmpty() && this.feeds.isEmpty();
    }

    @Override
    public void onPacketSend(final PacketSendEvent event) {
        if (this.idle || event.isCancelled() || !(event.getPacketType() instanceof final PacketType.Play.Server type)) {
            return;
        }
        final Object key = key(event.getChannel());
        final CasterView view = this.casters.get(key);
        if (view != null) {
            view.intercept(event, type);
            return;
        }
        for (final OpponentFeed feed : this.feeds) {
            feed.intercept(event, type, key);
            if (event.isCancelled()) {
                return;
            }
        }
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (this.idle || event.getPacketType() != PacketType.Play.Client.ATTACK) {
            return;
        }
        final CasterView view = this.casters.get(key(event.getChannel()));
        if (view != null) {
            view.redirectAttack(event);
        }
    }

    @Override
    public void onUserDisconnect(final UserDisconnectEvent event) {
        final Object key = key(event.getUser().getChannel());
        this.casters.remove(key);
        for (final OpponentFeed feed : this.feeds) {
            feed.forget(key);
        }
        this.refresh();
    }

    static Object key(final Object channel) {
        return ChannelHelper.getPipeline(channel);
    }

    static void inEventLoop(final Object channel, final Runnable task) {
        try {
            ChannelHelper.runInEventLoop(channel, task);
        } catch (final RejectedExecutionException ignored) {
        }
    }

    static boolean isSound(final Sound sound, final Sound expected) {
        return sound.getSoundId().equals(expected.getSoundId());
    }

    public static @Nullable Object channelOf(final Object player) {
        return PacketEvents.getAPI().getPlayerManager().getChannel(player);
    }
}
