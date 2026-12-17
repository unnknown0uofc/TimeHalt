/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.config;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.Nullable;

public record Settings(
    int durationTicks,
    int cooldownTicks,
    int windupTicks,
    double worldSpeed,
    boolean slowMobs,
    boolean casterInvulnerable,
    Set<String> disabledWorlds,
    boolean flashes,
    int flashIntervalTicks,
    boolean followVictim,
    boolean flashOnBlockAction,
    @Nullable NamespacedKey trail,
    double damageMultiplier,
    boolean hangProjectiles,
    boolean standIns,
    @Nullable NamespacedKey screenEffect,
    int screenEffectTicks,
    boolean windupParticles,
    boolean shockwave,
    boolean clock,
    boolean camera,
    boolean strikeParticles,
    boolean afterimages,
    List<SoundSpec> startSounds,
    List<SoundSpec> clockSounds,
    List<SoundSpec> hitSounds,
    List<SoundSpec> resumeSounds,
    List<SoundSpec> flashSounds,
    boolean itemEnabled,
    Material itemMaterial,
    String itemName,
    List<String> itemLore,
    Messages messages
) {
    private static final int TICKS = 20;

    public static Settings load(final FileConfiguration config, final Consumer<String> warn) {
        final Reader read = new Reader(config, warn);
        return new Settings(
            read.ticks("ability.duration-seconds", 0.5, 60.0),
            read.ticks("ability.cooldown-seconds", 0.0, 86_400.0),
            (int) read.number("ability.windup-ticks", 0, 40),
            read.number("ability.world-speed", 0.0, 0.9),
            config.getBoolean("ability.slow-mobs"),
            config.getBoolean("ability.caster-invulnerable"),
            Set.copyOf(config.getStringList("ability.disabled-worlds")),
            !"END".equalsIgnoreCase(config.getString("opponent-view.mode")),
            read.ticks("opponent-view.flash-every-seconds", 0.5, 60.0),
            config.getBoolean("opponent-view.follow-victim"),
            config.getBoolean("opponent-view.flash-on-block-action"),
            read.particle("opponent-view.trail-particle"),
            read.number("combat.damage-multiplier", 0.0, 100.0),
            config.getBoolean("projectiles.hang-in-air"),
            config.getBoolean("combat.other-plugins-hit-what-you-see"),
            read.key("effects.screen-effect"),
            (int) read.number("effects.screen-effect-ticks", 0, 200),
            config.getBoolean("effects.windup-particles"),
            config.getBoolean("effects.shockwave"),
            config.getBoolean("effects.clock-on-the-ground"),
            config.getBoolean("effects.camera"),
            config.getBoolean("effects.strike-particles"),
            config.getBoolean("opponent-view.afterimages"),
            read.sounds("effects.sounds.start"),
            read.sounds("effects.sounds.clock"),
            read.sounds("effects.sounds.stored-hit"),
            read.sounds("effects.sounds.resume"),
            read.sounds("effects.sounds.flash"),
            config.getBoolean("item.enabled"),
            read.item("item.material"),
            read.text("item.name"),
            List.copyOf(config.getStringList("item.lore")),
            Messages.load(config)
        );
    }

    // Missing options fall back to the config.yml inside the jar
    private record Reader(ConfigurationSection config, Consumer<String> warn) {

        String text(final String path) {
            final String text = this.config.getString(path);
            return text == null ? "" : text.trim();
        }

        double number(final String path, final double min, final double max) {
            final double value = this.config.getDouble(path);
            final double used = Math.clamp(value, min, max);
            if (used != value) {
                this.warn.accept(path + ": " + value + " is outside " + min + " - " + max + ", using " + used);
            }
            return used;
        }

        int ticks(final String path, final double min, final double max) {
            return (int) Math.round(this.number(path, min, max) * TICKS);
        }

        private static boolean isOff(final String name) {
            return name.isEmpty() || name.equalsIgnoreCase("none");
        }

        @Nullable NamespacedKey key(final String path) {
            final String name = this.text(path);
            if (isOff(name)) {
                return null;
            }
            final NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
            if (key == null) {
                this.warn.accept(path + ": '" + name + "' is not a valid id, the effect is off");
            }
            return key;
        }

        @Nullable NamespacedKey particle(final String path) {
            final NamespacedKey key = this.key(path);
            final Particle particle = key == null ? null : Registry.PARTICLE_TYPE.get(key);
            if (key != null && (particle == null || particle.getDataType() != Void.class)) {
                this.warn.accept(path + ": '" + key + "' is not a simple particle, the trail is off");
                return null;
            }
            return key;
        }

        List<SoundSpec> sounds(final String path) {
            final List<String> texts = this.config.isList(path) ? this.config.getStringList(path) : List.of(this.text(path));
            return texts.stream().map(text -> this.sound(path, text.trim())).filter(Objects::nonNull).toList();
        }

        private @Nullable SoundSpec sound(final String path, final String text) {
            if (isOff(text)) {
                return null;
            }
            final SoundSpec sound = SoundSpec.parse(text);
            if (sound == null) {
                this.warn.accept(path + ": '" + text + "' should look like 'minecraft:block.bell.use 1.0 0.5', the sound is off");
            }
            return sound;
        }

        Material item(final String path) {
            final String name = this.text(path);
            final Material material = Material.matchMaterial(name);
            if (material == null || !material.isItem() || material.isAir()) {
                this.warn.accept(path + ": '" + name + "' is not an item, using CLOCK");
                return Material.CLOCK;
            }
            return material;
        }
    }
}
