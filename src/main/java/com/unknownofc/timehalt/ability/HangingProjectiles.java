/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AbstractWindCharge;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrowableProjectile;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

final class HangingProjectiles {

    private static final double GAP = 1.5;
    private static final double WALL_DISTANCE = 0.5;
    private static final double CREEP = 0.003;

    private final Plugin plugin;
    private final Player caster;
    private final List<Hanging> hanging = new ArrayList<>();
    private final Set<UUID> ids = new HashSet<>();

    HangingProjectiles(final Plugin plugin, final Player caster) {
        this.plugin = plugin;
        this.caster = caster;
    }

    static boolean canHang(final Projectile projectile) {
        return projectile instanceof AbstractArrow || projectile instanceof ThrowableProjectile || projectile instanceof AbstractWindCharge;
    }

    void hang(final Projectile projectile) {
        final Vector velocity = projectile.getVelocity();
        this.hanging.add(new Hanging(projectile, velocity, projectile.hasGravity()));
        this.ids.add(projectile.getUniqueId());

        this.moveAhead(projectile, velocity);

        projectile.setVelocity(velocity.lengthSquared() < 1.0E-6 ? new Vector() : velocity.clone().normalize().multiply(CREEP));
        projectile.setGravity(false);
        projectile.setVisibleByDefault(false);
        this.caster.showEntity(this.plugin, projectile);
    }

    boolean contains(final Projectile projectile) {
        return this.ids.contains(projectile.getUniqueId());
    }

    void release() {
        this.ids.clear();
        for (final Hanging entry : this.hanging) {
            if (entry.projectile.isValid()) {
                entry.projectile.setGravity(entry.gravity);
                entry.projectile.setVelocity(entry.velocity);
                entry.projectile.setVisibleByDefault(true);
            }
        }
        this.hanging.clear();
    }

    private void moveAhead(final Projectile projectile, final Vector velocity) {
        if (velocity.lengthSquared() < 1.0E-6) {
            return;
        }
        final Vector direction = velocity.clone().normalize();
        final Location start = projectile.getLocation();
        final RayTraceResult wall = start.getWorld().rayTraceBlocks(start, direction, GAP + WALL_DISTANCE, FluidCollisionMode.NEVER, true);
        final double distance = wall == null ? GAP : Math.max(0.0, wall.getHitPosition().distance(start.toVector()) - WALL_DISTANCE);
        final Location target = start.add(direction.multiply(distance));

        Internals.place(projectile, target);
    }

    private record Hanging(Projectile projectile, Vector velocity, boolean gravity) {
    }
}
