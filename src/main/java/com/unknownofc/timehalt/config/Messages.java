/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.config;

import org.bukkit.configuration.ConfigurationSection;

public record Messages(
    String stopped,
    String resumed,
    String hud,
    String cooldown,
    String notNow,
    String inVehicle,
    String disabledWorld,
    String noPermission,
    String itemGiven,
    String reloaded,
    String playersOnly,
    String unknownPlayer,
    String usage
) {
    static Messages load(final ConfigurationSection config) {
        return new Messages(
            text(config, "stopped"),
            text(config, "resumed"),
            text(config, "hud"),
            text(config, "cooldown"),
            text(config, "not-now"),
            text(config, "in-vehicle"),
            text(config, "disabled-world"),
            text(config, "no-permission"),
            text(config, "item-given"),
            text(config, "reloaded"),
            text(config, "players-only"),
            text(config, "unknown-player"),
            text(config, "usage")
        );
    }

    private static String text(final ConfigurationSection config, final String key) {
        final String text = config.getString("messages." + key);
        return text == null ? "" : text;
    }
}
