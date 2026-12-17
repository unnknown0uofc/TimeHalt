/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.config.Messages;
import com.unknownofc.timehalt.config.Settings;
import com.unknownofc.timehalt.config.Text;
import com.unknownofc.timehalt.net.PacketGate;
import com.unknownofc.timehalt.platform.Platform;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.GameMode;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

public final class HaltManager {

    private static final String BYPASS_COOLDOWN = "timehalt.bypass-cooldown";
    private static final long NANOS_PER_TICK = 50_000_000L;
    private static final double EXCLUSIVE_DISTANCE = 256.0;
    private static final int MIN_TICKS_BEFORE_RESUME = 10;

    private final Plugin plugin;
    private final Platform platform;
    private final PacketGate gate;
    private final Combat combat;
    private final Map<UUID, HaltSession> sessions = new HashMap<>();
    private final List<HaltSession> leaving = new ArrayList<>();
    private final Map<UUID, Long> readyAt = new HashMap<>();
    private Settings settings;
    private @Nullable BukkitTask ticker;

    public HaltManager(final Plugin plugin, final Platform platform, final PacketGate gate, final Combat combat, final Settings settings) {
        this.plugin = plugin;
        this.platform = platform;
        this.gate = gate;
        this.combat = combat;
        this.settings = settings;
    }

    public Settings settings() {
        return this.settings;
    }

    public void settings(final Settings settings) {
        this.settings = settings;
    }

    public @Nullable HaltSession sessionOf(final Player player) {
        return this.sessions.get(player.getUniqueId());
    }

    public @Nullable HaltSession sessionOfBody(final Entity entity) {
        if (entity instanceof Mannequin) {
            for (final HaltSession session : this.sessions.values()) {
                if (session.ownerOf(entity) != null) {
                    return session;
                }
            }
        }
        return null;
    }

    public boolean isIllusion(final Entity entity) {
        return entity instanceof Mannequin
            && (this.sessions.values().stream().anyMatch(session -> session.isIllusion(entity)) || this.leaving.stream().anyMatch(session -> session.isIllusion(entity)));
    }

    public void toggle(final Player player) {
        final HaltSession running = this.sessionOf(player);
        if (running != null) {
            if (running.age() >= MIN_TICKS_BEFORE_RESUME) {
                running.resumeTime();
            }
            return;
        }
        final Messages messages = this.settings.messages();
        if (this.settings.disabledWorlds().contains(player.getWorld().getName())) {
            Text.send(player, messages.disabledWorld());
            return;
        }
        if (player.isInsideVehicle()) {
            Text.send(player, messages.inVehicle());
            return;
        }
        final Long ready = this.readyAt.get(player.getUniqueId());
        final long wait = ready == null ? 0L : ready - System.nanoTime();
        if (wait > 0L && !player.hasPermission(BYPASS_COOLDOWN)) {
            Text.send(player, messages.cooldown(), "time", String.format(Locale.ROOT, "%.1f", wait / 1.0E9));
            return;
        }
        final Object channel = PacketGate.channelOf(player);
        if (channel == null || player.isDead() || player.isSleeping() || player.getGameMode() == GameMode.SPECTATOR || this.isSomeoneNear(player)) {
            Text.send(player, messages.notNow());
            return;
        }
        final Settings rules = this.settings;
        this.sessions.put(player.getUniqueId(), new HaltSession(
            this.plugin, this.platform, this.gate, this.combat, player, channel, rules, () -> this.startCooldown(player, rules)));
        if (this.ticker == null) {
            this.ticker = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::tick, 1L, 1L);
        }
    }

    private boolean isSomeoneNear(final Player player) {
        for (final HaltSession other : this.sessions.values()) {
            final Player caster = other.caster();
            if (caster.getWorld().equals(player.getWorld())
                && caster.getLocation().distanceSquared(player.getLocation()) < EXCLUSIVE_DISTANCE * EXCLUSIVE_DISTANCE) {
                return true;
            }
        }
        return false;
    }

    private void tick() {
        for (final HaltSession session : List.copyOf(this.sessions.values())) {
            try {
                session.tick();
            } catch (final RuntimeException exception) {
                this.plugin.getLogger().log(Level.SEVERE, "The ability of " + session.caster().getName() + " failed and was ended", exception);
                this.end(session);
                continue;
            }
            if (session.isOver()) {
                this.remove(session);
            }
        }
        this.leaving.removeIf(HaltSession::isForgotten);
        if (this.sessions.isEmpty() && this.leaving.isEmpty() && this.ticker != null) {
            this.ticker.cancel();
            this.ticker = null;
        }
    }

    public void abort(final Player player) {
        final HaltSession session = this.sessionOf(player);
        if (session != null) {
            this.end(session);
        }
    }

    private void end(final HaltSession session) {
        try {
            session.abort();
        } finally {
            this.remove(session);
        }
    }

    private void remove(final HaltSession session) {
        this.sessions.remove(session.caster().getUniqueId(), session);
        this.leaving.add(session);
    }

    private void startCooldown(final Player caster, final Settings rules) {
        this.readyAt.put(caster.getUniqueId(), System.nanoTime() + rules.cooldownTicks() * NANOS_PER_TICK);
        if (rules.itemEnabled() && !caster.hasPermission(BYPASS_COOLDOWN)) {
            caster.setCooldown(rules.itemMaterial(), rules.cooldownTicks());
        }
    }

    public void shutdown() {
        for (final HaltSession session : List.copyOf(this.sessions.values())) {
            this.end(session);
        }
        this.leaving.forEach(HaltSession::clear);
        if (this.ticker != null) {
            this.ticker.cancel();
            this.ticker = null;
        }
    }
}
