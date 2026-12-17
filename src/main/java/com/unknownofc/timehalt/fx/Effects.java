/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.fx;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleType;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleTypes;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.protocol.sound.StaticSound;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPostEffects;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import com.unknownofc.timehalt.config.Settings;
import com.unknownofc.timehalt.config.SoundSpec;
import com.unknownofc.timehalt.config.Text;
import com.unknownofc.timehalt.net.PacketGate;
import com.unknownofc.timehalt.platform.Platform;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntConsumer;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

public final class Effects {

    private static final int WINDUP_PARTICLES = 14;
    private static final double WINDUP_RADIUS = 4.5;
    private static final int MAX_TRAIL_POINTS = 6;
    private static final float TOCK = 0.8F;
    private static final double CHEST_HEIGHT = 1.1;
    private static final double WIDE = 1.3;
    private static final double SLIGHTLY_WIDE = 1.07;
    private static final double NARROW = 0.82;
    private static final int CAMERA_TICKS = 5;
    private static final int WAVE_TICKS = 9;
    private static final double WAVE_SPEED = 2.4;
    private static final int WAVE_PARTICLES = 44;
    private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));
    private static final double LEAST_STRIDE = 1.5;
    private static final int BAR_PARTS = 10;
    private static final double RUSH_PACE = 3.0;

    private final Plugin plugin;
    private final Platform platform;
    private final Player caster;
    private final Settings settings;
    private final Camera camera;
    private final Afterimages afterimages;
    private @Nullable ClockFace clock;
    private Location origin;
    private int resumedAt = -1;
    private boolean broken;

    public Effects(final Plugin plugin, final Platform platform, final Player caster, final Settings settings) {
        this.plugin = plugin;
        this.platform = platform;
        this.caster = caster;
        this.settings = settings;
        this.camera = new Camera(caster);
        this.afterimages = new Afterimages(plugin, platform, caster);
    }

    private void safely(final Runnable effect) {
        try {
            effect.run();
        } catch (final RuntimeException | LinkageError problem) {
            if (!this.broken) {
                this.broken = true;
                this.plugin.getLogger().log(Level.WARNING, "Some effects do not work on this server and are skipped", problem);
            }
        }
    }

    public void windup() {
        if (this.settings.windupParticles()) {
            final ThreadLocalRandom random = ThreadLocalRandom.current();
            final Location center = this.caster.getLocation().add(0.0, 1.0, 0.0);
            for (int i = 0; i < WINDUP_PARTICLES; i++) {
                final double angle = random.nextDouble(Math.TAU);
                final double distance = random.nextDouble(1.5, WINDUP_RADIUS);
                this.glow(center, Math.cos(angle) * distance, random.nextDouble(-0.8, 2.2), Math.sin(angle) * distance);
            }
        }
    }

    public void stopped(final IntConsumer announce) {
        this.origin = this.caster.getLocation();
        this.sounds(this.caster, this.settings.startSounds(), this.origin);
        this.screen(true);
        announce(this.caster, this.settings.messages().stopped());
        if (this.settings.clock()) {
            this.safely(() -> this.clock = new ClockFace(this.plugin, this.caster, announce));
        }
    }

    public void tick(final int tick, final double step) {
        final boolean rushing = this.resumedAt >= 0;
        if (this.settings.camera()) {
            final int since = rushing ? tick - this.resumedAt : tick;
            this.camera.show(rushing ? since < CAMERA_TICKS ? NARROW : 1.0 : since <= CAMERA_TICKS ? WIDE : SLIGHTLY_WIDE);
        }
        if (this.settings.shockwave() && tick <= WAVE_TICKS) {
            this.safely(() -> this.wave(this.origin, tick * WAVE_SPEED));
        }
        this.fade(rushing ? RUSH_PACE : step);
    }

    public boolean fade(final double pace) {
        this.safely(this.afterimages::tick);
        this.safely(() -> {
            if (this.clock != null && !this.clock.isGone()) {
                this.clock.tick(pace);
            }
        });
        return this.afterimages.isGone() && (this.clock == null || this.clock.isGone());
    }

    public void remove() {
        this.safely(this.afterimages::remove);
        this.safely(() -> {
            if (this.clock != null) {
                this.clock.remove();
            }
        });
    }

    private void wave(final Location from, final double radius) {
        for (int i = 0; i < WAVE_PARTICLES; i++) {
            final double height = (i + 0.5) / WAVE_PARTICLES;
            final double width = Math.sqrt(1.0 - height * height);
            this.glow(from, Math.cos(i * GOLDEN_ANGLE + radius) * width * radius, height * radius * 0.7 + 0.2, Math.sin(i * GOLDEN_ANGLE + radius) * width * radius);
        }
    }

    private void glow(final Location from, final double x, final double y, final double z) {
        sparks(List.of(this.caster), ParticleTypes.END_ROD, from.clone().add(x, y, z), 0.0F, 0.0F, 1);
    }

    private static void sparks(final Collection<Player> viewers, final ParticleType<?> type, final Location at, final float spread, final float speed, final int count) {
        for (final Player viewer : viewers) {
            send(viewer, new WrapperPlayServerParticle(new com.github.retrooper.packetevents.protocol.particle.Particle<>(type), true,
                new Vector3d(at.getX(), at.getY(), at.getZ()), new Vector3f(spread, spread, spread), speed, count));
        }
    }

    public void resumed(final int tick) {
        this.resumedAt = tick;
        this.sounds(this.caster, this.settings.resumeSounds(), this.caster.getLocation());
        this.screen(true);
        this.platform.actionBar(this.caster, "");
        announce(this.caster, this.settings.messages().resumed());
    }

    public void released() {
        this.camera.show(1.0);
        this.safely(() -> {
            if (this.clock != null) {
                this.clock.fold();
            }
        });
    }

    public boolean isIllusion(final Entity entity) {
        return this.afterimages.contains(entity);
    }

    @SuppressWarnings("deprecation")
    private static void announce(final Player player, final String text) {
        if (!text.isEmpty()) {
            player.sendTitle(" ", Text.color(text), 2, 14, 6);
        }
    }

    public void screen(final boolean on) {
        final NamespacedKey effect = this.settings.screenEffect();
        if (effect == null || this.settings.screenEffectTicks() == 0
            || PacketEvents.getAPI().getServerManager().getVersion().isOlderThan(ServerVersion.V_26_3)) {
            return;
        }
        final List<ResourceLocation> effects = new ArrayList<>();
        for (final NamespacedKey own : this.platform.screenEffects(this.caster)) {
            effects.add(new ResourceLocation(own.getNamespace(), own.getKey()));
        }
        if (on) {
            effects.add(new ResourceLocation(effect.getNamespace(), effect.getKey()));
        }
        send(this.caster, new WrapperPlayServerPostEffects(effects));
    }

    public void clockTick(final boolean tock) {
        for (final SoundSpec sound : this.settings.clockSounds()) {
            this.sound(this.caster, tock ? new SoundSpec(sound.name(), sound.volume(), sound.pitch() * TOCK) : sound, this.caster.getLocation());
        }
    }

    public void hitStored(final Location at) {
        this.sounds(this.caster, this.settings.hitSounds(), this.caster.getLocation());
        if (this.settings.strikeParticles()) {
            final Location middle = at.clone().add(0.0, CHEST_HEIGHT, 0.0);
            sparks(List.of(this.caster), ParticleTypes.SWEEP_ATTACK, middle, 0.0F, 0.0F, 1);
            sparks(List.of(this.caster), ParticleTypes.CRIT, middle, 0.3F, 0.15F, 8);
        }
    }

    public void hud(final int ticksLeft, final int ticks, final int hits) {
        final String text = this.settings.messages().hud();
        if (!text.isEmpty()) {
            final double left = Math.clamp((double) ticksLeft / ticks, 0.0, 1.0);
            this.platform.actionBar(this.caster, Text.fill(text,
                "bar", bar(left),
                "time", String.format(Locale.ROOT, "%.1f", ticksLeft / 20.0),
                "hits", Integer.toString(hits)));
        }
    }

    private static String bar(final double left) {
        final int full = (int) Math.ceil(left * BAR_PARTS);
        final int red = 0xFF5555;
        final int gold = 0xFFAA00;
        final int color = mix(red, gold, left, 16) | mix(red, gold, left, 8) | mix(red, gold, left, 0);
        return Text.hex(String.format("%06x", color)) + "▰".repeat(full) + "§8" + "▱".repeat(BAR_PARTS - full);
    }

    private static int mix(final int from, final int to, final double part, final int shift) {
        final int start = from >> shift & 0xFF;
        return (int) Math.round(start + ((to >> shift & 0xFF) - start) * part) << shift;
    }

    public void whoosh(final Collection<Player> viewers, final Location at) {
        viewers.forEach(viewer -> this.sounds(viewer, this.settings.flashSounds(), at));
    }

    public void trail(final List<Player> viewers, final Location from, final Location to) {
        final ParticleType<?> particle = this.settings.trail() == null ? null : ParticleTypes.getByName(this.settings.trail().toString());
        final double distance = from.distance(to);
        if (this.settings.afterimages() && !this.broken && distance >= LEAST_STRIDE && !viewers.isEmpty()) {
            this.safely(() -> this.afterimages.leave(from));
        }
        if (particle == null || viewers.isEmpty() || distance < 0.5) {
            return;
        }
        final int points = Math.min(MAX_TRAIL_POINTS, (int) Math.ceil(distance));
        for (int i = 0; i < points; i++) {
            final double part = (i + 0.5) / points;
            sparks(viewers, particle, from.clone().add(to.toVector().subtract(from.toVector()).multiply(part)).add(0.0, CHEST_HEIGHT, 0.0), 0.3F, 0.02F, 4);
        }
    }

    public void strike(final List<Player> viewers, final Location at, final boolean critical) {
        final SoundSpec sound = new SoundSpec(critical ? "minecraft:entity.player.attack.crit" : "minecraft:entity.player.attack.strong", 1.0F, 1.0F);
        viewers.forEach(viewer -> this.sound(viewer, sound, at));
        if (this.settings.strikeParticles() && !viewers.isEmpty()) {
            final Location middle = at.clone().add(0.0, CHEST_HEIGHT, 0.0);
            sparks(viewers, ParticleTypes.SWEEP_ATTACK, middle, 0.0F, 0.0F, 1);
            sparks(viewers, critical ? ParticleTypes.ENCHANTED_HIT : ParticleTypes.CRIT, middle, 0.35F, 0.4F, 14);
        }
    }

    private void sounds(final Player player, final List<SoundSpec> sounds, final Location at) {
        sounds.forEach(sound -> this.sound(player, sound, at));
    }

    private void sound(final Player player, final SoundSpec sound, final Location at) {
        send(player, new WrapperPlayServerSoundEffect(
            new StaticSound(new ResourceLocation(sound.name()), null), SoundCategory.PLAYER,
            new Vector3d(at.getX(), at.getY(), at.getZ()), sound.volume(), sound.pitch()));
    }

    private static void send(final Player player, final PacketWrapper<?> packet) {
        final Object channel = PacketGate.channelOf(player);
        if (channel != null) {
            PacketEvents.getAPI().getProtocolManager().sendPacketSilently(channel, packet);
        }
    }
}
