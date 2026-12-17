/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.util.PEVersion;
import com.unknownofc.timehalt.ability.AbilityItem;
import com.unknownofc.timehalt.ability.Combat;
import com.unknownofc.timehalt.ability.HaltManager;
import com.unknownofc.timehalt.config.Settings;
import com.unknownofc.timehalt.listener.AbilityListener;
import com.unknownofc.timehalt.listener.CombatListener;
import com.unknownofc.timehalt.listener.PaperListener;
import com.unknownofc.timehalt.net.PacketGate;
import com.unknownofc.timehalt.platform.Platform;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class TimeHaltPlugin extends JavaPlugin {

    private static final PEVersion REQUIRED_PACKET_EVENTS = new PEVersion(2, 15, 1);

    private HaltManager manager;
    private PacketGate gate;

    @Override
    public void onEnable() {
        final PEVersion installed = PacketEvents.getAPI().getVersion();
        if (installed.isOlderThan(REQUIRED_PACKET_EVENTS)) {
            this.getLogger().severe("PacketEvents " + installed + " is too old, " + REQUIRED_PACKET_EVENTS + " or newer is required.");
            this.getServer().getPluginManager().disablePlugin(this);
            return;
        }
        this.saveDefaultConfig();

        final Platform platform = Platform.detect();
        final Combat combat = new Combat(platform);
        final AbilityItem item = new AbilityItem(this);
        this.gate = new PacketGate();
        this.manager = new HaltManager(this, platform, this.gate, combat, this.readSettings());

        PacketEvents.getAPI().getEventManager().registerListener(this.gate);
        final PluginManager plugins = this.getServer().getPluginManager();
        plugins.registerEvents(new AbilityListener(this.manager, item), this);
        plugins.registerEvents(new CombatListener(this.manager, combat), this);
        if (platform.isPaper()) {
            plugins.registerEvents(new PaperListener(this.manager), this);
        }

        final PluginCommand command = this.getCommand("timehalt");
        if (command != null) {
            command.setExecutor(new TimeHaltCommand(this, this.manager, item));
        }
    }

    @Override
    public void onDisable() {
        if (this.manager != null) {
            this.manager.shutdown();
            this.gate.drain();
            PacketEvents.getAPI().getEventManager().unregisterListener(this.gate);
        }
    }

    void reloadSettings() {
        this.reloadConfig();
        this.manager.settings(this.readSettings());
    }

    private Settings readSettings() {
        return Settings.load(this.getConfig(), problem -> this.getLogger().warning("config.yml: " + problem));
    }
}
