/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.config.Settings;
import com.unknownofc.timehalt.fx.Effects;
import com.unknownofc.timehalt.net.Anchor;
import com.unknownofc.timehalt.net.Beat;
import com.unknownofc.timehalt.net.CasterView;
import com.unknownofc.timehalt.net.Neighbor;
import com.unknownofc.timehalt.net.OpponentFeed;
import com.unknownofc.timehalt.net.PacketGate;
import com.unknownofc.timehalt.net.ViewRules;
import com.unknownofc.timehalt.platform.Platform;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.bukkit.Location;
import org.bukkit.ServerTickManager;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.Nullable;

// One use of the ability. The server keeps running at 20 TPS, only the packets decide who sees what.
public final class HaltSession {

    private static final int LANDING_TICKS = 12;
    private static final int MIN_FLASH_GAP = 8;
    private static final double FLASH_DISTANCE = 1.0;
    private static final double BLOCKS_PER_TICK = 0.6;
    private static final int MIN_RADIUS = 24;
    private static final int MAX_RADIUS = 128;
    private static final int RESUME_EFFECT_TICKS = 5;
    private static final int OPENING_TICKS = 12;
    private static final int CLOCK_TICKS = 10;
    private static final int EFFECT_TICKS = 4;
    private static final int FLINCH_TICKS = 10;

    private enum Phase {

        WINDUP,
        STOPPED,
        CATCHING_UP,
        OVER
    }

    private final Plugin plugin;
    private final Platform platform;
    private final PacketGate gate;
    private final Combat combat;
    private final Player caster;
    private final Object channel;
    private final Settings settings;
    private final Effects effects;
    private final Runnable onResumed;
    private final Surroundings surroundings;
    private final WorldClock clock;
    private final StandIns standIns;
    private final List<Mob> calmedMobs = new ArrayList<>();
    private final List<StoredHit> hits = new ArrayList<>();
    private final Path path = new Path();
    private final Queue<Integer> attacks = new ConcurrentLinkedQueue<>();
    private Phase phase = Phase.WINDUP;
    private int tick;
    private CasterView view;
    private OpponentFeed feed;
    private HangingProjectiles projectiles;
    private boolean landed;
    private @Nullable Flash flash;
    private boolean showy;
    private boolean flashRequested;
    private boolean lastFlashPlanned;
    private int resumedTick;
    private boolean released;
    private int lastFlashTick;
    private int effectsUntil;
    private int lastFlinch = -FLINCH_TICKS;
    private int shownTick;
    private int charge;
    private Location shownAt;

    HaltSession(
        final Plugin plugin, final Platform platform, final PacketGate gate, final Combat combat,
        final Player caster, final Object channel, final Settings settings, final Runnable onResumed
    ) {
        this.plugin = plugin;
        this.platform = platform;
        this.gate = gate;
        this.combat = combat;
        this.caster = caster;
        this.channel = channel;
        this.settings = settings;
        this.effects = new Effects(plugin, platform, caster, settings);
        this.onResumed = onResumed;
        this.surroundings = new Surroundings(caster, settings.slowMobs());
        this.surroundings.prepare();
        this.clock = new WorldClock(settings.worldSpeed());
        this.standIns = new StandIns(caster, settings.standIns());
    }

    public Player caster() {
        return this.caster;
    }

    public boolean isStopped() {
        return this.phase == Phase.STOPPED;
    }

    boolean isOver() {
        return this.phase == Phase.OVER;
    }

    int age() {
        return this.phase == Phase.WINDUP ? this.tick : this.tick + this.settings.windupTicks();
    }

    void tick() {
        this.takeAttacks();
        this.tick++;
        switch (this.phase) {
            case WINDUP -> this.tickWindup();
            case STOPPED -> this.tickStopped();
            case CATCHING_UP -> this.tickCatchingUp();
            case OVER -> {
            }
        }
    }

    // Servers without an event for attacks on unknown entities: the attack waits here for the main thread. By then
    // the swing that came with it has already reset the attack cooldown, so the old value is put back for a moment.
    private void takeAttacks() {
        if (this.platform.isPaper()) {
            return;
        }
        for (Integer target = this.attacks.poll(); target != null; target = this.attacks.poll()) {
            Internals.charge(this.caster, this.charge + 1);
            this.attack(target);
            Internals.charge(this.caster, 0);
            this.charge = 0;
        }
        this.charge = Internals.charge(this.caster);
    }

    private void tickWindup() {
        if (this.tick <= this.settings.windupTicks()) {
            this.effects.windup();
        } else {
            this.stopTime();
        }
    }

    private void stopTime() {
        this.phase = Phase.STOPPED;
        this.tick = 0;
        this.shownAt = this.caster.getLocation();
        this.recordPosition();

        final double radius = Math.clamp(this.settings.durationTicks() * BLOCKS_PER_TICK, MIN_RADIUS, MAX_RADIUS);
        final boolean bedrock = this.platform.isBedrock(this.caster);
        final Anchor anchor = this.surroundings.look();
        final List<Neighbor> neighbors = this.surroundings.begin(anchor, radius, bedrock);
        for (final SlowTarget target : this.surroundings.targets()) {
            if (target.entity() instanceof final Mob mob && this.caster.equals(mob.getTarget())) {
                this.calmedMobs.add(mob);
                mob.setTarget(null);
            }
        }

        this.feed = this.gate.open(this.caster.getEntityId(), this.caster.getUniqueId(), this.channel, anchor, this.surroundings.decoration());
        for (final Player viewer : this.viewers()) {
            final Object connection = PacketGate.channelOf(viewer);
            if (connection != null) {
                this.feed.watch(connection);
            }
        }
        this.surroundings.presentEffects(this.plugin, this.feed);
        this.view = this.gate.slowDown(
            this.channel, this.caster.getEntityId(), this.surroundings.targetIds(), neighbors, anchor,
            this.tickManager().getTickRate(),
            new ViewRules(this.settings.worldSpeed(), this.settings.slowMobs(), bedrock, this.platform.isPaper() ? null : this.attacks::add));
        this.projectiles = new HangingProjectiles(this.plugin, this.caster);
        this.effects.stopped(this.view::decorate);
        this.view.wakeFor(OPENING_TICKS);
    }

    private void tickStopped() {
        this.advance();
        this.surroundings.presentEffects(this.plugin, this.feed);
        final Beat beat = this.clock.next(this.tick);
        this.surroundings.tick(beat, this.view);
        this.standIns.tick(this.surroundings.targets(), (victim, damage) -> this.hurt(victim, damage, DamageType.GENERIC));
        if (!this.landed) {
            this.finishJump();
        }
        if (!this.clock.isRushing()) {
            this.tickEffects();
        }
        this.effects.tick(this.tick, beat.step());
        if (this.landed && this.settings.flashes()) {
            this.tickFlash(this.tick - 1);
        }
        if (this.tick == this.effectsUntil && this.flash == null) {
            this.feed.hideEffects();
        }
        if (this.clock.hasCaughtUp()) {
            this.phase = Phase.CATCHING_UP;
            this.releaseCaster();
        } else if (this.tick >= this.settings.durationTicks()) {
            this.resumeTime();
        }
        this.tickResumeEffect();
    }

    private void tickEffects() {
        if (this.tick == this.settings.screenEffectTicks()) {
            this.effects.screen(false);
        }
        if (this.tick % CLOCK_TICKS == 0) {
            this.effects.clockTick(this.tick / CLOCK_TICKS % 2 == 0);
        }
        if (this.tick % 2 == 0) {
            this.effects.hud(this.settings.durationTicks() - this.tick, this.settings.durationTicks(), this.hits.size());
        }
    }

    private void tickResumeEffect() {
        if (this.clock.isRushing() && this.tick == this.resumedTick + RESUME_EFFECT_TICKS) {
            this.effects.screen(false);
        }
    }

    private void finishJump() {
        this.landed = this.isResting() || this.tick >= LANDING_TICKS;
        this.show(this.tick - 1, null);
    }

    private void tickFlash(final int limit) {
        if (this.flash == null) {
            final int wait = this.flashRequested ? MIN_FLASH_GAP : this.settings.flashIntervalTicks();
            if (this.tick - this.lastFlashTick < wait) {
                return;
            }
            this.planFlash(this.path.settle(this.shownTick, limit));
        }
        this.playFlash();
    }

    private void planFlash(final int until) {
        final List<StoredHit> due = this.hits.stream().filter(hit -> hit.tick() <= until).toList();
        this.hits.removeAll(due);
        this.showy = !due.isEmpty() || this.path.moved(this.shownTick, until, FLASH_DISTANCE);
        this.flash = this.showy
            ? Flash.plan(this.shownTick, until, due, this.settings.followVictim())
            : Flash.quiet(until);
        this.flashRequested = false;
        this.lastFlashTick = this.tick;
        if (this.showy) {
            this.effects.whoosh(this.viewers(), due.isEmpty() ? this.path.at(until) : due.getFirst().victim().getLocation());
        }
    }

    private void playFlash() {
        final Flash.Step step = this.nextStep();
        if (step != null) {
            final Location before = this.shownAt;
            this.show(step.untilTick(), step.aim());
            if (this.showy) {
                this.effects.trail(this.viewers(), before, this.shownAt);
            }
            step.hits().forEach(this::deal);
        }
        if (this.flash.isOver()) {
            this.flash = null;
            this.standIns.passOn();
        }
    }

    private void show(final int untilTick, final @Nullable StoredHit aim) {
        final Location drift = aim == null ? null : aim.drift();
        final Location at = this.path.at(untilTick);
        if (drift == null) {
            this.feed.play(untilTick, 0.0, 0.0, 0.0);
        } else {
            this.feed.play(untilTick, drift.getX(), drift.getY(), drift.getZ());
            at.add(drift.getX(), drift.getY(), drift.getZ());
        }
        this.shownTick = untilTick;
        this.shownAt = at;
        this.effectsUntil = this.tick + EFFECT_TICKS;
    }

    private void deal(final StoredHit hit) {
        if (this.combat.deal(this.caster, hit, this.settings.damageMultiplier())) {
            final List<Player> audience = this.viewers();
            if (!this.isStopped()) {
                audience.add(this.caster);
            }
            this.effects.strike(audience, hit.victim().getLocation(), hit.critical());
            if (this.isStopped() && hit.victim().isDead()) {
                this.view.fell(hit.victim().getEntityId());
            }
        }
    }

    void resumeTime() {
        if (this.phase == Phase.WINDUP) {
            this.phase = Phase.OVER;
        } else if (this.phase == Phase.STOPPED && !this.clock.isRushing()) {
            this.clock.rush();
            this.resumedTick = this.tick;
            this.effects.resumed(this.tick);
        }
    }

    private void tickCatchingUp() {
        this.advance();
        this.effects.fade(1.0);
        if (this.flash == null && !this.lastFlashPlanned) {
            this.lastFlashPlanned = true;
            this.planFlash(this.tick - 1);
        }
        if (this.flash != null) {
            this.playFlash();
        } else {
            this.feed.finish();
            this.phase = Phase.OVER;
        }
    }

    void abort() {
        if (this.phase == Phase.OVER) {
            return;
        }
        this.phase = Phase.OVER;
        try {
            if (this.view != null) {
                this.releaseCaster();
                this.effects.screen(false);
            }

            for (Flash.Step step = this.nextStep(); step != null; step = this.nextStep()) {
                step.hits().forEach(this::deal);
            }
            List.copyOf(this.hits).forEach(this::deal);
            this.hits.clear();
        } finally {
            if (this.feed != null) {
                this.feed.finish();
            }
        }
    }

    private @Nullable Flash.Step nextStep() {
        return this.flash == null ? null : this.flash.next();
    }

    private void releaseCaster() {
        if (this.released) {
            return;
        }
        this.released = true;
        this.view.release(this.tickManager().getTickRate(), this.tickManager().isFrozen());
        this.projectiles.release();
        this.standIns.removeAll();
        this.effects.released();
        for (final Mob mob : this.calmedMobs) {
            if (mob.isValid() && mob.getTarget() == null && mob.getWorld().equals(this.caster.getWorld())) {
                mob.setTarget(this.caster);
            }
        }
        this.onResumed.run();
    }

    boolean isForgotten() {
        return this.effects.fade(1.0) & (this.feed == null || this.gate.close(this.feed));
    }

    void clear() {
        this.effects.remove();
    }

    public void attack(final int entityId) {
        final SlowTarget target = this.surroundings.target(entityId);
        if (this.isStopped() && target != null) {
            final Location at = target.seenAt();
            final StoredHit hit = this.combat.store(this.caster, target.entity(), at, target.bodyAt(at), this.tick);
            if (hit != null) {
                this.hits.add(hit);
                this.effects.hitStored(at);
                this.view.flinch(entityId);
                if (hit.sweep() > 0.0) {
                    this.sweep(hit, target.bodyAt(at));
                }
            }
        }
    }

    private void sweep(final StoredHit hit, final BoundingBox body) {
        for (final SlowTarget other : this.surroundings.targets()) {
            final Location at = other.seenAt();
            if (!other.isGone() && !other.entity().equals(hit.victim()) && !this.caster.equals(other.entity())
                && Combat.isSwept(this.caster, body, at, other.bodyAt(at))) {
                this.hits.add(Combat.foreign(this.caster, other.entity(), at, this.tick, hit.sweep(), hit.type()));
                this.view.flinch(other.entity().getEntityId());
            }
        }
    }

    public boolean isIllusion(final Entity entity) {
        return this.effects.isIllusion(entity);
    }

    public @Nullable LivingEntity ownerOf(final Entity body) {
        return this.standIns.victimOf(body);
    }

    public boolean hurt(final LivingEntity victim, final double damage, final DamageType type) {
        final SlowTarget target = this.surroundings.target(victim.getEntityId());
        if (!this.isStopped() || target == null) {
            return false;
        }
        final StoredHit hit = Combat.foreign(this.caster, victim, target.seenAt(), this.tick, damage, type);

        this.hits.removeIf(other -> hit.isSameAs(other) && other.damage() <= damage);
        if (this.hits.stream().noneMatch(hit::isSameAs)) {
            this.hits.add(hit);
        }
        if (this.tick - this.lastFlinch >= FLINCH_TICKS) {
            this.lastFlinch = this.tick;
            this.view.flinch(victim.getEntityId());
        }
        return true;
    }

    public void requestFlash() {
        if (this.isStopped() && this.settings.flashOnBlockAction()) {
            this.flashRequested = true;
        }
    }

    public void launch(final Projectile projectile) {
        if (this.isStopped() && this.settings.hangProjectiles() && HangingProjectiles.canHang(projectile)) {
            this.surroundings.ignore(projectile);
            this.projectiles.hang(projectile);
        }
    }

    public boolean isHanging(final Projectile projectile) {
        return this.projectiles != null && this.projectiles.contains(projectile);
    }

    public boolean isProtected() {
        return this.isStopped() && this.settings.casterInvulnerable();
    }

    private void advance() {
        this.recordPosition();
        final Anchor anchor = this.surroundings.look();
        this.feed.tick(this.tick, anchor);
        this.view.tick(this.tick, anchor);
    }

    private void recordPosition() {
        this.path.add(this.caster.getLocation(), this.isResting());
    }

    @SuppressWarnings("deprecation")
    private boolean isResting() {
        return this.caster.isOnGround() || this.caster.isFlying() || this.caster.isGliding() || this.caster.isInWater() || this.caster.isClimbing();
    }

    private List<Player> viewers() {
        final List<Player> viewers = new ArrayList<>(this.caster.getTrackedBy());
        viewers.remove(this.caster);
        return viewers;
    }

    private ServerTickManager tickManager() {
        return this.plugin.getServer().getServerTickManager();
    }
}
