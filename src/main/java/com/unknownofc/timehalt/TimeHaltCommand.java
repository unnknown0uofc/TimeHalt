/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt;

import com.unknownofc.timehalt.ability.AbilityItem;
import com.unknownofc.timehalt.ability.HaltManager;
import com.unknownofc.timehalt.config.Messages;
import com.unknownofc.timehalt.config.Text;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

final class TimeHaltCommand implements TabExecutor {

    private static final String USE = "timehalt.use";
    private static final String ADMIN = "timehalt.admin";

    private final TimeHaltPlugin plugin;
    private final HaltManager manager;
    private final AbilityItem item;

    TimeHaltCommand(final TimeHaltPlugin plugin, final HaltManager manager, final AbilityItem item) {
        this.plugin = plugin;
        this.manager = manager;
        this.item = item;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command, final String label, final String[] args) {
        final Messages messages = this.manager.settings().messages();
        final String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!sender.hasPermission(action.isEmpty() ? USE : ADMIN)) {
            Text.send(sender, messages.noPermission());
            return true;
        }
        switch (action) {
            case "" -> {
                if (sender instanceof final Player player) {
                    this.manager.toggle(player);
                } else {
                    Text.send(sender, messages.playersOnly());
                }
            }
            case "give" -> this.give(sender, args.length > 1 ? args[1] : null);
            case "reload" -> {
                this.plugin.reloadSettings();
                Text.send(sender, this.manager.settings().messages().reloaded());
            }
            default -> Text.send(sender, messages.usage());
        }
        return true;
    }

    private void give(final CommandSender sender, final @Nullable String name) {
        final Messages messages = this.manager.settings().messages();
        final Player target = name != null ? Bukkit.getPlayerExact(name) : sender instanceof final Player player ? player : null;
        if (target == null) {
            Text.send(sender, name == null ? messages.playersOnly() : messages.unknownPlayer(), "player", String.valueOf(name));
            return;
        }
        target.getInventory().addItem(this.item.create(this.manager.settings())).values()
            .forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
        Text.send(sender, messages.itemGiven(), "player", target.getName());
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command, final String label, final String[] args) {
        if (!sender.hasPermission(ADMIN) || args.length == 0) {
            return List.of();
        }
        final Stream<String> options = switch (args.length) {
            case 1 -> Stream.of("give", "reload");
            case 2 -> args[0].equalsIgnoreCase("give") ? Bukkit.getOnlinePlayers().stream().map(Player::getName) : Stream.empty();
            default -> Stream.empty();
        };
        final String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
