/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.platform;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

@SuppressWarnings({"deprecation", "removal"})
final class SpigotPlatform implements Platform {

    @Override
    public boolean isPaper() {
        return false;
    }

    // Floodgate gives Bedrock players UUIDs that start with zeros
    @Override
    public boolean isBedrock(final Player player) {
        return player.getUniqueId().getMostSignificantBits() == 0L;
    }

    @Override
    public void actionBar(final Player player, final String text) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    @Override
    public void copySkin(final Player from, final Mannequin to) {
        try {
            final Method getter = Player.class.getMethod("getPlayerProfile");
            Mannequin.class.getMethod("setPlayerProfile", getter.getReturnType()).invoke(to, getter.invoke(from));
            Mannequin.class.getMethod("setHideDescription", boolean.class).invoke(to, true);
        } catch (final ReflectiveOperationException exception) {
            throw new IllegalStateException("This server has no mannequin skins", exception);
        }
    }

    @Override
    public Collection<NamespacedKey> screenEffects(final Player player) {
        return List.of();
    }

    @Override
    public void wearTool(final Player player, final int amount) {
        final ItemStack tool = player.getInventory().getItemInMainHand();
        if (!(tool.getItemMeta() instanceof final Damageable meta) || meta.isUnbreakable()) {
            return;
        }
        final int durability = meta.hasMaxDamage() ? meta.getMaxDamage() : tool.getType().getMaxDurability();
        final int unbreaking = tool.getEnchantmentLevel(Enchantment.UNBREAKING);
        int damage = 0;
        for (int i = 0; i < amount; i++) {
            if (ThreadLocalRandom.current().nextInt(unbreaking + 1) == 0) {
                damage++;
            }
        }
        if (durability <= 0 || damage == 0) {
            return;
        }
        final PlayerItemDamageEvent event = new PlayerItemDamageEvent(player, tool, damage);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }
        if (meta.getDamage() + event.getDamage() < durability) {
            meta.setDamage(meta.getDamage() + event.getDamage());
            tool.setItemMeta(meta);
        } else {
            player.playEffect(EntityEffect.BREAK_EQUIPMENT_MAIN_HAND);
            tool.setAmount(tool.getAmount() - 1);
        }
        player.getInventory().setItemInMainHand(tool);
    }
}
