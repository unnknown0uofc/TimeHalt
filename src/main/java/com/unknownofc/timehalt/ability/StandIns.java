/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

// Invisible bodies where the caster sees his opponents, so abilities of other plugins can hit them there
final class StandIns {

    private static final int MAX_BODIES = 24;
    private static final double RANGE = 64.0;
    private static final double LEAST_LAG = 0.4;

    private static final class StandIn {

        private final LivingEntity victim;
        private final Mannequin body;
        private final double health;
        private Vector push = new Vector();

        private StandIn(final LivingEntity victim, final Mannequin body) {
            this.victim = victim;
            this.body = body;
            this.health = body.getHealth();
        }
    }

    interface Wound {

        void inflict(LivingEntity victim, double health);
    }

    private final Player caster;
    private final boolean enabled;
    private final Map<UUID, StandIn> byBody = new HashMap<>();
    private final Map<UUID, StandIn> byVictim = new HashMap<>();
    private boolean refused;

    StandIns(final Player caster, final boolean enabled) {
        this.caster = caster;
        this.enabled = enabled;
    }

    @Nullable LivingEntity victimOf(final Entity body) {
        final StandIn standIn = this.byBody.get(body.getUniqueId());
        return standIn == null ? null : standIn.victim;
    }

    void tick(final Iterable<SlowTarget> targets, final Wound wound) {
        if (!this.enabled) {
            return;
        }
        final Location eye = this.caster.getLocation();
        for (final SlowTarget target : targets) {
            final StandIn standIn = this.byVictim.get(target.entity().getUniqueId());
            if (standIn != null) {
                this.examine(standIn, wound);
            }
            final Location at = target.seenAt();
            final boolean needed = !target.isGone() && at.getWorld().equals(eye.getWorld()) && at.distanceSquared(eye) <= RANGE * RANGE
                && target.entity().getLocation().distanceSquared(at) >= LEAST_LAG * LEAST_LAG;
            if (!needed) {
                if (standIn != null) {
                    this.remove(standIn);
                }
            } else if (standIn != null) {
                this.move(standIn, target, at);
            } else if (this.byVictim.size() < MAX_BODIES && !this.refused) {
                this.create(target, at);
            }
        }
    }

    private void create(final SlowTarget target, final Location at) {
        final LivingEntity victim = target.entity();
        final Mannequin body = at.getWorld().spawn(at, Mannequin.class, made -> {
            made.setVisibleByDefault(false);
            made.setPersistent(false);
            made.setSilent(true);
            made.setGravity(false);
            made.setImmovable(true);
            made.setCollidable(false);
            made.setCustomName(victim.getName());
            final AttributeInstance health = made.getAttribute(Attribute.MAX_HEALTH);
            final AttributeInstance real = victim.getAttribute(Attribute.MAX_HEALTH);
            if (health != null && real != null) {
                health.setBaseValue(real.getValue());
                made.setHealth(Math.min(Math.max(victim.getHealth(), 1.0), real.getValue()));
            }
            final EntityEquipment equipment = victim.getEquipment();
            if (equipment != null) {
                made.getEquipment().setArmorContents(equipment.getArmorContents());
            }
        });
        if (!body.isValid()) {
            this.refused = true;
            return;
        }
        final StandIn standIn = new StandIn(victim, body);
        this.byBody.put(body.getUniqueId(), standIn);
        this.byVictim.put(victim.getUniqueId(), standIn);
        this.move(standIn, target, at);
    }

    private void move(final StandIn standIn, final SlowTarget target, final Location at) {
        if (!Internals.place(standIn.body, at)) {
            standIn.body.teleport(at);
        }
        Internals.shape(standIn.body, target.bodyAt(at));
    }

    private void examine(final StandIn standIn, final Wound wound) {
        final Vector push = standIn.body.getVelocity();
        if (push.lengthSquared() > standIn.push.lengthSquared() && push.lengthSquared() > 0.01) {
            standIn.push = push;
        }
        if (push.lengthSquared() > 0.0) {
            standIn.body.setVelocity(new Vector());
        }
        final double lost = standIn.health - standIn.body.getHealth();
        if (lost > 0.01 && !standIn.body.isDead()) {
            standIn.body.setHealth(standIn.health);
            wound.inflict(standIn.victim, lost);
        }
    }

    void passOn() {
        this.byBody.values().forEach(StandIns::passOn);
    }

    private static void passOn(final StandIn standIn) {
        final LivingEntity victim = standIn.victim;
        final Mannequin body = standIn.body;
        if (!victim.isValid() || victim.isDead()) {
            return;
        }
        if (body.getFireTicks() > victim.getFireTicks()) {
            victim.setFireTicks(body.getFireTicks());
        }
        if (body.getFreezeTicks() > victim.getFreezeTicks()) {
            victim.setFreezeTicks(body.getFreezeTicks());
        }
        for (final PotionEffect effect : new ArrayList<>(body.getActivePotionEffects())) {
            victim.addPotionEffect(effect);
            body.removePotionEffect(effect.getType());
        }
        if (standIn.push.lengthSquared() > 0.0) {
            victim.setVelocity(victim.getVelocity().add(standIn.push));
            standIn.push = new Vector();
        }
        body.setFireTicks(0);
        body.setFreezeTicks(0);
    }

    private void remove(final StandIn standIn) {
        passOn(standIn);
        this.byBody.remove(standIn.body.getUniqueId());
        this.byVictim.remove(standIn.victim.getUniqueId());
        standIn.body.remove();
    }

    void removeAll() {
        List.copyOf(this.byBody.values()).forEach(this::remove);
    }
}
