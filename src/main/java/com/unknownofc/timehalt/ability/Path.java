/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;

final class Path {

    private record Point(Location location, boolean resting) {
    }

    private final List<Point> points = new ArrayList<>();

    void add(final Location location, final boolean resting) {
        this.points.add(new Point(location, resting));
    }

    Location at(final int tick) {
        return this.points.get(Math.clamp(tick, 0, this.points.size() - 1)).location.clone();
    }

    int settle(final int from, final int to) {
        for (int tick = Math.min(to, this.points.size() - 1); tick > from; tick--) {
            if (this.points.get(tick).resting) {
                return tick;
            }
        }
        return to;
    }

    boolean moved(final int from, final int to, final double distance) {
        final Location start = this.at(from);
        for (int tick = from + 1; tick <= to; tick++) {
            if (this.at(tick).distanceSquared(start) > distance * distance) {
                return true;
            }
        }
        return false;
    }
}
