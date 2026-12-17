/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.listener;

import com.unknownofc.timehalt.ability.Combat;
import com.unknownofc.timehalt.ability.HaltManager;
import com.unknownofc.timehalt.ability.HaltSession;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;

public final class CombatListener implements Listener {

    private static final double LETHAL_DAMAGE = 1_000_000.0;

    private final HaltManager manager;
    private final Combat combat;

    public CombatListener(final HaltManager manager, final Combat combat) {
        this.manager = manager;
        this.combat = combat;
    }

    // LOWEST, so stored hits and stand-ins never reach protection or combat plugins
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(final EntityDamageEvent event) {
        if (event instanceof final EntityDamageByEntityEvent hit && this.combat.measure(hit)) {
            event.setCancelled(true);
            return;
        }
        if (event.isCancelled()) {
            return;
        }
        if (this.manager.isIllusion(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        final HaltSession bodySession = this.manager.sessionOfBody(event.getEntity());
        if (bodySession != null) {
            event.setCancelled(true);
            if (isAbility(event, bodySession.caster())) {
                bodySession.hurt(bodySession.ownerOf(event.getEntity()), event.getDamage(), event.getDamageSource().getDamageType());
                soothe(event);
            }
            return;
        }
        if (!this.combat.isDealing() && event.getEntity() instanceof final LivingEntity victim
            && event.getDamageSource().getDirectEntity() instanceof final Player attacker && !attacker.equals(victim)) {
            final HaltSession session = this.manager.sessionOf(attacker);
            if (session != null && session.hurt(victim, event.getDamage(), event.getDamageSource().getDamageType())) {
                event.setCancelled(true);
                soothe(event);
                return;
            }
        }
        if (isFromTheWorld(event.getCause()) && this.isProtected(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    // A cancelled hit gives no immunity, abilities that hit every tick would do 20 times the damage
    private static void soothe(final EntityDamageEvent event) {
        if (event.getEntity() instanceof final LivingEntity hurt) {
            hurt.setNoDamageTicks(hurt.getMaximumNoDamageTicks());
            hurt.setLastDamage(event.getDamage());
        }
    }

    private static boolean isAbility(final EntityDamageEvent event, final Player caster) {
        final Entity direct = event.getDamageSource().getDirectEntity();
        final Entity causing = event.getDamageSource().getCausingEntity();
        if (direct != null || causing != null) {
            return caster.equals(direct) || caster.equals(causing) && direct instanceof Projectile;
        }
        return switch (event.getCause()) {
            case CUSTOM, MAGIC, SONIC_BOOM, LIGHTNING, KILL, ENTITY_ATTACK, PROJECTILE, THORNS -> true;
            default -> false;
        };
    }

    private static boolean isFromTheWorld(final EntityDamageEvent.DamageCause cause) {
        return switch (cause) {
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, ENTITY_EXPLOSION, BLOCK_EXPLOSION, PROJECTILE, MAGIC, THORNS,
                 SONIC_BOOM, DRAGON_BREATH, LIGHTNING, FALLING_BLOCK -> true;
            default -> false;
        };
    }

    // Something killed a stand-in directly
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(final EntityDeathEvent event) {
        final HaltSession session = this.manager.sessionOfBody(event.getEntity());
        if (session != null) {
            if (event instanceof final Cancellable death) {
                death.setCancelled(true);
            }
            event.getDrops().clear();
            event.setDroppedExp(0);
            session.hurt(session.ownerOf(event.getEntity()), LETHAL_DAMAGE, DamageType.GENERIC_KILL);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(final EntityInteractEvent event) {
        if (this.manager.sessionOfBody(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMount(final EntityMountEvent event) {
        if (this.manager.sessionOfBody(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamaged(final EntityDamageEvent event) {
        this.combat.confirm(event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTarget(final EntityTargetEvent event) {
        final Entity target = event.getTarget();
        if (target != null && (this.isProtected(target) || this.manager.isIllusion(target) || this.manager.sessionOfBody(target) != null)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(final ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof final Player shooter) {
            final HaltSession session = this.manager.sessionOf(shooter);
            if (session != null) {
                session.launch(event.getEntity());
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onProjectileHit(final ProjectileHitEvent event) {
        final Entity hit = event.getHitEntity();
        final HaltSession bodySession = hit == null ? null : this.manager.sessionOfBody(hit);
        if (hit != null && this.manager.isIllusion(hit) || this.isProtected(hit)
            || bodySession != null && !bodySession.caster().equals(event.getEntity().getShooter())) {
            event.setCancelled(true);
        } else if (event.getEntity().getShooter() instanceof final Player shooter) {
            final HaltSession session = this.manager.sessionOf(shooter);
            if (session != null && session.isHanging(event.getEntity())) {
                event.setCancelled(true);
            }
        }
    }

    private boolean isProtected(final Entity entity) {
        if (entity instanceof final Player player) {
            final HaltSession session = this.manager.sessionOf(player);
            return session != null && session.isProtected();
        }
        return false;
    }
}
