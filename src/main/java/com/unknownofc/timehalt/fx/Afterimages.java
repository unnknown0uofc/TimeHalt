/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.fx;

import com.unknownofc.timehalt.platform.Platform;
import java.util.ArrayDeque;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.plugin.Plugin;

final class Afterimages {

    private static final int LIFE_TICKS = 4;
    private static final int MAX_IMAGES = 5;

    private record Image(Mannequin body, int until) {
    }

    private final Plugin plugin;
    private final Platform platform;
    private final Player caster;
    private final ArrayDeque<Image> images = new ArrayDeque<>();
    private int age;

    Afterimages(final Plugin plugin, final Platform platform, final Player caster) {
        this.plugin = plugin;
        this.platform = platform;
        this.caster = caster;
    }

    void leave(final Location at) {
        if (this.images.size() >= MAX_IMAGES) {
            this.images.poll().body.remove();
        }
        final Mannequin body = at.getWorld().spawn(at, Mannequin.class, made -> {
            this.caster.hideEntity(this.plugin, made);
            made.setPersistent(false);
            made.setSilent(true);
            made.setGravity(false);
            made.setImmovable(true);
            made.setInvulnerable(true);
            made.setCollidable(false);
            this.platform.copySkin(this.caster, made);
            made.setMainHand(this.caster.getMainHand());
            final EntityEquipment equipment = made.getEquipment();
            equipment.setArmorContents(this.caster.getInventory().getArmorContents());
            equipment.setItemInMainHand(this.caster.getInventory().getItemInMainHand());
            equipment.setItemInOffHand(this.caster.getInventory().getItemInOffHand());
        });
        this.images.add(new Image(body, this.age + LIFE_TICKS));
    }

    void tick() {
        this.age++;
        while (!this.images.isEmpty() && this.images.peek().until <= this.age) {
            this.images.poll().body.remove();
        }
    }

    boolean contains(final Entity entity) {
        return this.images.stream().anyMatch(image -> image.body.equals(entity));
    }

    boolean isGone() {
        return this.images.isEmpty();
    }

    void remove() {
        this.images.forEach(image -> image.body.remove());
        this.images.clear();
    }
}
