/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.listener;

import com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent;
import com.unknownofc.timehalt.ability.HaltManager;
import com.unknownofc.timehalt.ability.HaltSession;
import com.unknownofc.timehalt.net.CasterView;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public final class PaperListener implements Listener {

    private final HaltManager manager;

    public PaperListener(final HaltManager manager) {
        this.manager = manager;
    }

    // Fired for the ids from CasterView#redirectAttack
    @EventHandler
    public void onAttack(final PlayerUseUnknownEntityEvent event) {
        if (event.isAttack() && CasterView.isTargetId(event.getEntityId())) {
            final HaltSession session = this.manager.sessionOf(event.getPlayer());
            if (session != null) {
                session.attack(CasterView.realId(event.getEntityId()));
            }
        }
    }
}
