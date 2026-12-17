/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.config.Settings;
import com.unknownofc.timehalt.config.Text;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

public final class AbilityItem {

    private final NamespacedKey mark;

    public AbilityItem(final Plugin plugin) {
        this.mark = new NamespacedKey(plugin, "ability_item");
    }

    @SuppressWarnings("deprecation")
    public ItemStack create(final Settings settings) {
        final ItemStack item = new ItemStack(settings.itemMaterial());
        final ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(Text.color("&r" + settings.itemName()));
        meta.setLore(settings.itemLore().stream().map(line -> Text.color("&r" + line)).toList());
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(this.mark, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    public boolean matches(final @Nullable ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(this.mark);
    }
}
