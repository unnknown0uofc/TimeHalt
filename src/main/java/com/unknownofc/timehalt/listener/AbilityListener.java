/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.listener;

import com.unknownofc.timehalt.ability.AbilityItem;
import com.unknownofc.timehalt.ability.HaltManager;
import com.unknownofc.timehalt.ability.HaltSession;
import com.unknownofc.timehalt.config.Text;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class AbilityListener implements Listener {

    private static final String USE = "timehalt.use";
    private static final int TICKS_BETWEEN_PRESSES = 10;

    private final HaltManager manager;
    private final AbilityItem item;
    private final Map<UUID, Integer> lastClicks = new HashMap<>();

    public AbilityListener(final HaltManager manager, final AbilityItem item) {
        this.manager = manager;
        this.item = item;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(final PlayerInteractEvent event) {
        final Player player = event.getPlayer();
        if (isRightClick(event.getAction()) && event.getHand() == EquipmentSlot.HAND
            && this.manager.settings().itemEnabled() && this.item.matches(event.getItem())) {
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);
            if (this.isNewPress(player)) {
                if (player.hasPermission(USE)) {
                    this.manager.toggle(player);
                } else {
                    Text.send(player, this.manager.settings().messages().noPermission());
                }
            }
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() != Event.Result.DENY
            && event.getClickedBlock() != null && isInteractable(event.getClickedBlock())) {
            this.flash(player);
        }
    }

    private static boolean isRightClick(final Action action) {
        return action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
    }

    // A held button repeats the click every few ticks
    private boolean isNewPress(final Player player) {
        final int now = player.getTicksLived();
        final Integer last = this.lastClicks.put(player.getUniqueId(), now);
        return last == null || Math.abs(now - last) >= TICKS_BETWEEN_PRESSES;
    }

    @SuppressWarnings("deprecation")
    private static boolean isInteractable(final Block block) {
        return block.getType().isInteractable();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(final BlockBreakEvent event) {
        this.flash(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(final BlockPlaceEvent event) {
        this.flash(event.getPlayer());
    }

    private void flash(final Player player) {
        final HaltSession session = this.manager.sessionOf(player);
        if (session != null) {
            session.requestFlash();
        }
    }

    // The entity is not really where he clicked
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(final PlayerInteractEntityEvent event) {
        if (this.isStopped(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractAt(final PlayerInteractAtEntityEvent event) {
        if (this.isStopped(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMount(final EntityMountEvent event) {
        if (event.getEntity() instanceof final Player player && this.isStopped(player)) {
            event.setCancelled(true);
        }
    }

    private boolean isStopped(final Player player) {
        final HaltSession session = this.manager.sessionOf(player);
        return session != null && session.isStopped();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(final PlayerTeleportEvent event) {
        if (event.getTo() != null && !event.getFrom().getWorld().equals(event.getTo().getWorld())) {
            this.manager.abort(event.getPlayer());
        }
    }

    @EventHandler
    public void onWorldChange(final PlayerChangedWorldEvent event) {
        this.manager.abort(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(final PlayerDeathEvent event) {
        this.manager.abort(event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(final PlayerQuitEvent event) {
        this.manager.abort(event.getPlayer());
        this.lastClicks.remove(event.getPlayer().getUniqueId());
    }
}
