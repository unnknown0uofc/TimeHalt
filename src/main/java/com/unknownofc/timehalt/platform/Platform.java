/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.platform;

import java.util.Collection;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

public interface Platform {

    static Platform detect() {
        try {
            Class.forName("com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent");
            return new PaperPlatform();
        } catch (final ClassNotFoundException exception) {
            return new SpigotPlatform();
        }
    }

    boolean isPaper();

    boolean isBedrock(Player player);

    void actionBar(Player player, String text);

    void copySkin(Player from, Mannequin to);

    Collection<NamespacedKey> screenEffects(Player player);

    void wearTool(Player player, int amount);
}
