/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.platform.Platform;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

public final class Combat {

    private static final double REACH_LENIENCY = 3.0;
    private static final double SPRINT_KNOCKBACK = 0.5;
    private static final double KNOCKBACK_PER_LEVEL = 0.5;
    private static final int FIRE_TICKS_PER_LEVEL = 80;
    private static final float FULL_STRENGTH = 0.9F;
    private static final double SWEEP_REACH = 3.0;

    private final Platform platform;
    private @Nullable Measurement measurement;
    private @Nullable Delivery delivery;

    public Combat(final Platform platform) {
        this.platform = platform;
    }

    // Lets the server work out the damage with everything that other plugins change, then takes the hit back
    @Nullable StoredHit store(final Player caster, final LivingEntity victim, final Location at, final BoundingBox body, final int tick) {
        if (!StoredHit.isInReach(victim, at) || !this.inReach(caster, body)) {
            return null;
        }
        final ItemStack weapon = caster.getInventory().getItemInMainHand();
        final boolean strong = caster.getAttackCooldown() > FULL_STRENGTH;
        final boolean sprintHit = caster.isSprinting() && strong;
        final boolean critical = strong && !caster.isSprinting() && isFalling(caster);
        final int immuneTicks = victim.getNoDamageTicks();
        final double lastDamage = victim.getLastDamage();
        final Measurement measured = new Measurement(caster, victim);
        this.measurement = measured;
        try {
            victim.setNoDamageTicks(0);
            caster.attack(victim);
        } finally {
            this.measurement = null;
            victim.setNoDamageTicks(immuneTicks);
            victim.setLastDamage(lastDamage);
        }
        if (measured.event == null) {
            return null;
        }

        final DamageType type = measured.event.getDamageSource().getDamageType();
        if (type == DamageType.MACE_SMASH) {
            caster.setFallDistance(0.0F);
        }

        final Vector push = push(caster, at);
        final AttributeInstance attribute = caster.getAttribute(Attribute.ATTACK_KNOCKBACK);
        return new StoredHit(
            victim, at, tick, measured.event.getDamage(), critical, type,
            weapon.getType(), wear(weapon.getType()),
            (sprintHit ? SPRINT_KNOCKBACK : 0.0)
                + weapon.getEnchantmentLevel(Enchantment.KNOCKBACK) * KNOCKBACK_PER_LEVEL
                + (attribute == null ? 0.0 : attribute.getValue() / 2.0),
            weapon.getEnchantmentLevel(Enchantment.FIRE_ASPECT) * FIRE_TICKS_PER_LEVEL,
            push.getX(), push.getZ(),
            strong && !sprintHit && !critical && isGrounded(caster) && weapon.getType().name().endsWith("_SWORD")
                ? 1.0 + sweepingRatio(caster) * measured.event.getDamage() : 0.0,
            false
        );
    }

    @SuppressWarnings("deprecation")
    private static boolean isGrounded(final Player player) {
        return player.isOnGround();
    }

    private static boolean isFalling(final Player player) {
        return player.getFallDistance() > 0.0F && !isGrounded(player) && !player.isClimbing() && !player.isInWater()
            && !player.isInsideVehicle() && !player.hasPotionEffect(PotionEffectType.BLINDNESS);
    }

    private static int wear(final Material weapon) {
        final String name = weapon.name();
        if (name.endsWith("_SWORD") || name.endsWith("_SPEAR") || weapon == Material.TRIDENT || weapon == Material.MACE) {
            return 1;
        }
        return name.endsWith("_AXE") || name.endsWith("_PICKAXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE") ? 2 : 0;
    }

    private static double sweepingRatio(final Player caster) {
        final AttributeInstance attribute = caster.getAttribute(Attribute.SWEEPING_DAMAGE_RATIO);
        return attribute == null ? 0.0 : attribute.getValue();
    }

    static boolean isSwept(final Player caster, final BoundingBox victim, final Location at, final BoundingBox body) {
        return victim.clone().expand(1.0, 0.25, 1.0).overlaps(body) && caster.getLocation().distanceSquared(at) < SWEEP_REACH * SWEEP_REACH;
    }

    static StoredHit foreign(final Player caster, final LivingEntity victim, final Location at, final int tick, final double damage, final DamageType type) {
        final Vector push = push(caster, at);
        return new StoredHit(victim, at, tick, damage, false, type, Material.AIR, 0, 0.0, 0, push.getX(), push.getZ(), 0.0, true);
    }

    private static Vector push(final Player caster, final Location at) {
        final Location from = caster.getLocation();
        final Vector push = at.toVector().subtract(from.toVector()).setY(0.0);
        return push.lengthSquared() < 1.0E-8 ? from.getDirection() : push.normalize();
    }

    private boolean inReach(final Player caster, final BoundingBox body) {
        final AttributeInstance attribute = caster.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        final double reach = (attribute == null ? 3.0 : attribute.getValue()) + REACH_LENIENCY;
        final Vector eye = caster.getEyeLocation().toVector();
        final double dx = eye.getX() - Math.clamp(eye.getX(), body.getMinX(), body.getMaxX());
        final double dy = eye.getY() - Math.clamp(eye.getY(), body.getMinY(), body.getMaxY());
        final double dz = eye.getZ() - Math.clamp(eye.getZ(), body.getMinZ(), body.getMaxZ());
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    boolean deal(final Player caster, final StoredHit hit, final double damageMultiplier) {
        final LivingEntity victim = hit.victim();
        if (!hit.isDue() || !victim.getWorld().equals(caster.getWorld())) {
            return false;
        }
        final Delivery dealt = new Delivery(victim);
        final Vector before = victim.getVelocity();
        this.delivery = dealt;
        try {
            victim.setNoDamageTicks(0);
            victim.damage(hit.damage() * damageMultiplier, DamageSource.builder(hit.type())
                .withCausingEntity(caster).withDirectEntity(caster).build());
            if (!dealt.hurt) {
                return false;
            }
            push(victim, before, hit);
        } finally {
            this.delivery = null;
        }
        if (hit.fireTicks() > victim.getFireTicks()) {
            final EntityCombustByEntityEvent fire = new EntityCombustByEntityEvent(caster, victim, hit.fireTicks() / 20.0F);
            Bukkit.getPluginManager().callEvent(fire);
            if (!fire.isCancelled()) {
                victim.setFireTicks(Math.round(fire.getDuration() * 20.0F));
            }
        }
        if (hit.weaponWear() > 0 && caster.getGameMode() != GameMode.CREATIVE
            && caster.getInventory().getItemInMainHand().getType() == hit.weapon()) {
            this.platform.wearTool(caster, hit.weaponWear());
        }
        return true;
    }

    // The server pushes the victim away from where the caster stands now, the push has to come from where he hit
    private static void push(final LivingEntity victim, final Vector before, final StoredHit hit) {
        final Vector speed = victim.getVelocity();
        boolean pushed = false;
        if (!speed.equals(before)) {
            final double force = Math.hypot(speed.getX() - before.getX() / 2.0, speed.getZ() - before.getZ() / 2.0);
            speed.setX(before.getX() / 2.0 + hit.pushX() * force);
            speed.setZ(before.getZ() / 2.0 + hit.pushZ() * force);
            pushed = true;
        }
        final AttributeInstance resistance = victim.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        final double extra = hit.knockback() * (1.0 - (resistance == null ? 0.0 : resistance.getValue()));
        if (extra > 0.0) {
            speed.setX(speed.getX() / 2.0 + hit.pushX() * extra);
            speed.setZ(speed.getZ() / 2.0 + hit.pushZ() * extra);
            if (victim.isOnGround()) {
                speed.setY(Math.min(0.4, speed.getY() / 2.0 + extra));
            }
            pushed = true;
        }
        if (pushed) {
            victim.setVelocity(speed);
        }
    }

    public boolean isDealing() {
        return this.delivery != null;
    }

    public boolean measure(final EntityDamageByEntityEvent event) {
        final Measurement current = this.measurement;
        if (current == null || !event.getEntity().equals(current.victim) || !event.getDamager().equals(current.caster)) {
            return false;
        }
        current.event = event;
        return true;
    }

    @SuppressWarnings("deprecation")
    public void confirm(final EntityDamageEvent event) {
        final Delivery current = this.delivery;
        if (current != null && event.getEntity().equals(current.victim)) {
            current.hurt = !event.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                || event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) >= 0.0;
        }
    }

    private static final class Measurement {

        private final Player caster;
        private final LivingEntity victim;
        private @Nullable EntityDamageByEntityEvent event;

        Measurement(final Player caster, final LivingEntity victim) {
            this.caster = caster;
            this.victim = victim;
        }
    }

    private static final class Delivery {

        private final LivingEntity victim;
        private boolean hurt;

        Delivery(final LivingEntity victim) {
            this.victim = victim;
        }
    }
}
