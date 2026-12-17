/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.net.Beat;
import com.unknownofc.timehalt.net.Playback;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;

final class SlowTarget {

    private final LivingEntity entity;
    private final Playback playback;
    private Location last;
    private boolean gone;

    SlowTarget(final LivingEntity entity, final double time) {
        this.entity = entity;
        this.last = entity.getLocation();
        this.playback = new Playback(time, this.last.getX(), this.last.getY(), this.last.getZ());
    }

    LivingEntity entity() {
        return this.entity;
    }

    void tick(final Beat beat) {
        if (!this.entity.isValid() || this.entity.isDead()) {
            this.gone = true;
        } else if (!this.gone) {
            final Location now = this.entity.getLocation();
            if (now.getX() != this.last.getX() || now.getY() != this.last.getY() || now.getZ() != this.last.getZ()) {
                this.playback.add(beat.known() - 1.0, beat.known(), now.getX(), now.getY(), now.getZ());
                this.last = now;
            }
        }
        this.playback.advance(beat);
    }

    boolean isGone() {
        return this.gone;
    }

    Location seenAt() {
        return new Location(this.last.getWorld(), this.playback.x(), this.playback.y(), this.playback.z());
    }

    BoundingBox bodyAt(final Location at) {
        final Location now = this.entity.getLocation();
        return this.entity.getBoundingBox().shift(at.getX() - now.getX(), at.getY() - now.getY(), at.getZ() - now.getZ());
    }
}
