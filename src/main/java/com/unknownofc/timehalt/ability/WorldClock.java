/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import com.unknownofc.timehalt.net.Beat;

// Brakes, crawls, and rushes through everything that was missed once time is back
final class WorldClock {

    private static final int BRAKING_TICKS = 6;
    static final int RUSH_TICKS = 12;

    private final double speed;
    private int rushed = -1;

    WorldClock(final double speed) {
        this.speed = speed;
    }

    Beat next(final int tick) {
        final double known = tick - 1.0;
        if (this.isRushing()) {
            this.rushed++;

            final double partsLeft = (RUSH_TICKS * (RUSH_TICKS + 1) - this.rushed * (this.rushed - 1)) / 2.0;
            return new Beat(0.0, Math.min(1.0, this.rushed / partsLeft), known);
        }
        final double braking = Math.max(0.0, 1.0 - tick / (BRAKING_TICKS + 1.0));
        return new Beat(this.speed + (1.0 - this.speed) * braking * braking, 0.0, known);
    }

    void rush() {
        if (!this.isRushing()) {
            this.rushed = 0;
        }
    }

    boolean isRushing() {
        return this.rushed >= 0;
    }

    boolean hasCaughtUp() {
        return this.rushed >= RUSH_TICKS;
    }
}
