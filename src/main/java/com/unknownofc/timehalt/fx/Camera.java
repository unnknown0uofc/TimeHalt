/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.fx;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerAbilities;
import com.unknownofc.timehalt.net.PacketGate;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

// Changes the field of view by changing the walk speed the client compares itself with. Nobody gets faster.
final class Camera {

    private static final float HALF = 0.5F;

    private final Player player;
    private double shown = 1.0;

    Camera(final Player player) {
        this.player = player;
    }

    void show(final double width) {
        if (width == this.shown) {
            return;
        }
        this.shown = width;
        final Object channel = PacketGate.channelOf(this.player);
        if (channel != null) {
            PacketEvents.getAPI().getProtocolManager().sendPacketSilently(channel, new WrapperPlayServerPlayerAbilities(
                this.player.getGameMode() == GameMode.CREATIVE, this.player.isFlying(), this.player.getAllowFlight(),
                this.player.getGameMode() == GameMode.CREATIVE, this.player.getFlySpeed() * HALF,
                (float) (this.player.getWalkSpeed() * HALF / (2.0 * width - 1.0))));
        }
    }
}
