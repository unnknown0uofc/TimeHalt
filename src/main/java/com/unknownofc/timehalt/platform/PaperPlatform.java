/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.platform;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

final class PaperPlatform implements Platform {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
        .hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    @Override
    public boolean isPaper() {
        return true;
    }

    @Override
    public boolean isBedrock(final Player player) {
        return "Geyser".equals(player.getClientBrandName());
    }

    @Override
    public void actionBar(final Player player, final String text) {
        player.sendActionBar(LEGACY.deserialize(text));
    }

    @Override
    public void copySkin(final Player from, final Mannequin to) {
        to.setProfile(ResolvableProfile.resolvableProfile(from.getPlayerProfile()));
        to.setDescription(null);
    }

    // Player#postEffects is new in 26.3, the plugin is built against 26.1
    @Override
    public Collection<NamespacedKey> screenEffects(final Player player) {
        try {
            final Method getter = Player.class.getMethod("postEffects");
            final List<NamespacedKey> keys = new ArrayList<>();
            for (final Object key : (Collection<?>) getter.getReturnType().getMethod("values").invoke(getter.invoke(player))) {
                keys.add(new NamespacedKey(((Key) key).namespace(), ((Key) key).value()));
            }
            return keys;
        } catch (final ReflectiveOperationException | RuntimeException exception) {
            return List.of();
        }
    }

    @Override
    public void wearTool(final Player player, final int amount) {
        player.damageItemStack(EquipmentSlot.HAND, amount);
    }
}
