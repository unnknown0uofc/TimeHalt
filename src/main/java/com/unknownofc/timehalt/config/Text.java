/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.config;

import java.util.regex.Pattern;
import org.bukkit.command.CommandSender;

public final class Text {

    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern CODE = Pattern.compile("&([0-9a-fk-orA-FK-OR])");

    private Text() {
    }

    public static String color(final String text) {
        return CODE.matcher(HEX.matcher(text).replaceAll(match -> hex(match.group(1)))).replaceAll("§$1");
    }

    public static String hex(final String digits) {
        final StringBuilder code = new StringBuilder("§x");
        for (final char digit : digits.toCharArray()) {
            code.append('§').append(digit);
        }
        return code.toString();
    }

    public static String fill(final String text, final String... values) {
        String filled = color(text);
        for (int i = 0; i + 1 < values.length; i += 2) {
            filled = filled.replace("{" + values[i] + "}", values[i + 1]);
        }
        return filled;
    }

    public static void send(final CommandSender to, final String text, final String... values) {
        if (!text.isEmpty()) {
            fill(text, values).lines().forEach(to::sendMessage);
        }
    }
}
