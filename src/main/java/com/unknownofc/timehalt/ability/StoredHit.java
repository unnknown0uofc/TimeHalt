/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

record StoredHit(
    LivingEntity victim,
    Location at,
    int tick,
    double damage,
    boolean critical,
    DamageType type,
    Material weapon,
    int weaponWear,
    double knockback,
    int fireTicks,
    double pushX,
    double pushZ,
    double sweep,
    boolean foreign
) {
    private static final double MAX_DRIFT = 60.0;

    boolean isSameAs(final StoredHit other) {
        return this.foreign && other.foreign && this.tick == other.tick && this.type == other.type && this.victim.equals(other.victim);
    }

    boolean isDue() {
        return isInReach(this.victim, this.at);
    }

    static boolean isInReach(final LivingEntity victim, final Location at) {
        return victim.isValid() && !victim.isDead() && victim.getWorld().equals(at.getWorld())
            && victim.getLocation().distanceSquared(at) <= MAX_DRIFT * MAX_DRIFT;
    }

    @Nullable Location drift() {
        return this.isDue() ? this.victim.getLocation().subtract(this.at) : null;
    }
}
