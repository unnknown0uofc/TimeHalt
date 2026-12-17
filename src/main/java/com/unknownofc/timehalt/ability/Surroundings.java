/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.net.Anchor;
import com.unknownofc.timehalt.net.Beat;
import com.unknownofc.timehalt.net.CasterView;
import com.unknownofc.timehalt.net.Neighbor;
import com.unknownofc.timehalt.net.OpponentFeed;
import com.unknownofc.timehalt.net.Sample;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.DoubleStream;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.EnderSignal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Marker;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

final class Surroundings {

    private static final double SIGHT = 128.0;
    private static final double THING_SIGHT = 64.0;
    private static final double LINE_OF_SIGHT = 64.0;
    private static final double EFFECT_RADIUS = 4.0;

    private final Player caster;
    private final boolean slowMobs;
    private final Int2ObjectMap<SlowTarget> targets = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Location> things = new Int2ObjectOpenHashMap<>();
    private IntSet flying = new IntOpenHashSet();
    private final IntSet ignored = new IntOpenHashSet();
    private final Map<Entity, Location> effects = new HashMap<>();
    private final IntSet decoration = new IntOpenHashSet();
    private List<Entity> nearby = List.of();

    Surroundings(final Player caster, final boolean slowMobs) {
        this.caster = caster;
        this.slowMobs = slowMobs;
    }

    Anchor look() {
        this.nearby = this.caster.getNearbyEntities(THING_SIGHT, THING_SIGHT, THING_SIGHT);
        final double[] others = this.nearby.stream().filter(this::isBody).map(Entity::getLocation)
            .flatMapToDouble(at -> DoubleStream.of(at.getX(), at.getY(), at.getZ())).toArray();
        final Location feet = this.caster.getLocation();
        final Location eye = this.caster.getEyeLocation();
        final Vector direction = eye.getDirection();
        final RayTraceResult wall = eye.getWorld().rayTraceBlocks(eye, direction, LINE_OF_SIGHT, FluidCollisionMode.NEVER, true);
        final Vector end = wall == null ? eye.toVector().add(direction.multiply(LINE_OF_SIGHT)) : wall.getHitPosition();
        return new Anchor(feet.getX(), feet.getY(), feet.getZ(), end.getX(), end.getY(), end.getZ(), others);
    }

    void prepare() {
        for (final Entity entity : this.caster.getNearbyEntities(EFFECT_RADIUS, EFFECT_RADIUS, EFFECT_RADIUS)) {
            if (isEffect(entity) && !entity.isInsideVehicle()) {
                this.effects.put(entity, entity.getLocation());
            }
        }
    }

    List<Neighbor> begin(final Anchor anchor, final double targetRadius, final boolean bedrock) {
        final List<Neighbor> neighbors = new ArrayList<>();
        for (final Entity entity : this.caster.getNearbyEntities(SIGHT, SIGHT, SIGHT)) {
            final Location at = entity.getLocation();
            final boolean thing = isThing(entity);
            final boolean own = isEffect(entity) && anchor.isOwn(at.getX(), at.getY(), at.getZ());
            if (isEffect(entity)) {
                this.decoration.add(entity.getEntityId());
                if (own && !entity.isInsideVehicle()) {
                    this.effects.putIfAbsent(entity, null);
                }
            } else if (thing) {
                this.things.put(entity.getEntityId(), at);
            } else if (this.isTarget(entity) && at.distanceSquared(this.caster.getLocation()) <= targetRadius * targetRadius) {
                this.targets.put(entity.getEntityId(), new SlowTarget((LivingEntity) entity, -1.0));
            }
            final boolean player = entity instanceof Player || entity.getPassengers().stream().anyMatch(Player.class::isInstance);
            final boolean free = own || !this.slowMobs && !player && entity instanceof LivingEntity;
            final Vector told = thing ? null : Internals.lastSent(entity);
            neighbors.add(new Neighbor(entity.getEntityId(), player, !thing, told != null, free,
                told == null ? at.getX() : told.getX(), told == null ? at.getY() : told.getY(), told == null ? at.getZ() : told.getZ(),
                at.getYaw(), at.getPitch()));
        }
        return neighbors;
    }

    void ignore(final Entity entity) {
        this.ignored.add(entity.getEntityId());
    }

    @Nullable SlowTarget target(final int entityId) {
        final SlowTarget target = this.targets.get(entityId);
        return target == null || target.isGone() ? null : target;
    }

    Iterable<SlowTarget> targets() {
        return this.targets.values();
    }

    IntSet targetIds() {
        return new IntOpenHashSet(this.targets.keySet());
    }

    IntSet decoration() {
        return this.decoration;
    }

    void presentEffects(final Plugin plugin, final OpponentFeed feed) {
        this.effects.entrySet().removeIf(entry -> {
            final Entity effect = entry.getKey();
            if (!effect.isValid()) {
                return true;
            }
            if (effect.getLocation().equals(entry.getValue())) {
                return false;
            }
            feed.liven(effect.getEntityId());
            if (effect.isVisibleByDefault()) {
                for (final Player viewer : List.copyOf(effect.getTrackedBy())) {
                    if (!viewer.equals(this.caster)) {
                        viewer.hideEntity(plugin, effect);
                        viewer.showEntity(plugin, effect);
                    }
                }
            }
            return true;
        });
    }

    void tick(final Beat beat, final CasterView view) {
        this.targets.values().forEach(target -> target.tick(beat));
        final int time = (int) beat.known();
        final List<Sample> samples = new ArrayList<>();
        final IntSet moved = new IntOpenHashSet();
        for (final Entity entity : this.nearby) {
            final int id = entity.getEntityId();
            if (isThing(entity)) {
                if (!this.ignored.contains(id)) {
                    this.watch(entity, moved, samples);
                }
            } else if (this.target(id) == null && this.isTarget(entity)) {
                this.targets.put(id, new SlowTarget((LivingEntity) entity, time));
                view.addTarget(id);
            }
        }
        this.flying = moved;
        if (!samples.isEmpty()) {
            view.observe(time, samples);
        }
        view.play(beat);
    }

    private void watch(final Entity thing, final IntSet moved, final List<Sample> samples) {
        final int id = thing.getEntityId();
        final Location at = thing.getLocation();
        final Location before = this.things.put(id, at);
        final boolean moves = before == null || at.getX() != before.getX() || at.getY() != before.getY() || at.getZ() != before.getZ();
        if (moves) {
            moved.add(id);
        }
        if (moves || this.flying.contains(id)) {
            final Vector speed = thing.getVelocity();
            samples.add(new Sample(id, at.getX(), at.getY(), at.getZ(), speed.getX(), speed.getY(), speed.getZ(), at.getYaw(), at.getPitch(), thing.isOnGround()));
        }
    }

    private boolean isTarget(final Entity entity) {
        return (this.slowMobs || entity instanceof Player) && this.isBody(entity);
    }

    private boolean isBody(final Entity entity) {
        return entity instanceof LivingEntity && !isEffect(entity) && !entity.isDead() && this.caster.canSee(entity);
    }

    private static boolean isThing(final Entity entity) {
        return entity instanceof Projectile || entity instanceof Item || entity instanceof FallingBlock || entity instanceof TNTPrimed
            || entity instanceof ExperienceOrb || entity instanceof EnderSignal;
    }

    private static boolean isEffect(final Entity entity) {
        return entity instanceof Display || entity instanceof Interaction || entity instanceof Marker || entity instanceof ArmorStand;
    }
}
