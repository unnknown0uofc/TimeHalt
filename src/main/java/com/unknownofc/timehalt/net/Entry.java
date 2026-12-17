/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import org.jetbrains.annotations.Nullable;

final class Entry {

    enum Kind {

        SPAWN,
        DESTROY,
        STATE,
        MOMENT
    }

    private final int tick;
    private final Kind kind;
    private final Track track;
    private final @Nullable RawPacket raw;
    private final @Nullable PacketWrapper<?> packet;
    private boolean shown;

    Entry(final int tick, final Kind kind, final Track track, final @Nullable RawPacket raw, final @Nullable PacketWrapper<?> packet) {
        this.tick = tick;
        this.kind = kind;
        this.track = track;
        this.raw = raw;
        this.packet = packet;
    }

    int tick() {
        return this.tick;
    }

    Kind kind() {
        return this.kind;
    }

    Track track() {
        return this.track;
    }

    boolean isNews() {
        final boolean news = !this.shown;
        this.shown = true;
        return news;
    }

    boolean isShown() {
        return this.shown;
    }

    void write(final Object channel) {
        if (this.raw != null) {
            this.raw.write(channel);
        } else {
            PacketEvents.getAPI().getProtocolManager().writePacket(channel, this.packet);
        }
    }
}
