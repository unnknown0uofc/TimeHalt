/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.config;

import java.util.Locale;
import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.Nullable;

public record SoundSpec(String name, float volume, float pitch) {

    static @Nullable SoundSpec parse(final String text) {
        final String[] parts = text.split("\\s+");
        final NamespacedKey key = NamespacedKey.fromString(parts[0].toLowerCase(Locale.ROOT));
        try {
            return key == null ? null : new SoundSpec(key.toString(), number(parts, 1), number(parts, 2));
        } catch (final NumberFormatException exception) {
            return null;
        }
    }

    private static float number(final String[] parts, final int index) {
        return parts.length > index ? Float.parseFloat(parts[index]) : 1.0F;
    }
}
