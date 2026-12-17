/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.util.Vector3d;

// Where the caster stands and looks. Sounds and particles have no owner, so whatever appears there counts as his.
public record Anchor(double x, double y, double z, double sightX, double sightY, double sightZ, double[] others) {

    private static final double HEIGHT = 1.8;
    private static final double EYE_HEIGHT = 1.62;
    private static final double OWN_RADIUS = 3.0;
    private static final double SIGHT_RADIUS = 1.75;
    private static final double SIGHT_HANDICAP = 1.0;

    public Anchor(final double x, final double y, final double z) {
        this(x, y, z, x, y + EYE_HEIGHT, z, new double[0]);
    }

    boolean isNear(final double ox, final double oy, final double oz, final double radius) {
        return this.distanceSquared(ox, oy, oz) <= radius * radius;
    }

    double distanceSquared(final double ox, final double oy, final double oz) {
        return square(this.x - ox) + square(this.y - oy) + square(this.z - oz);
    }

    public boolean isOwn(final double ox, final double oy, final double oz) {
        return this.isOwn(new Vector3d(ox, oy, oz));
    }

    boolean isOwn(final Vector3d at) {
        double distance = body(at, this.x, this.y, this.z);
        if (distance > OWN_RADIUS) {
            final double sight = segment(at, this.x, this.y + EYE_HEIGHT, this.z, this.sightX, this.sightY, this.sightZ);
            if (sight > SIGHT_RADIUS) {
                return false;
            }
            distance = sight + SIGHT_HANDICAP;
        }
        for (int i = 0; i + 2 < this.others.length; i += 3) {
            if (body(at, this.others[i], this.others[i + 1], this.others[i + 2]) < distance) {
                return false;
            }
        }
        return true;
    }

    private static double body(final Vector3d at, final double x, final double y, final double z) {
        return segment(at, x, y, z, x, y + HEIGHT, z);
    }

    private static double segment(final Vector3d at, final double x, final double y, final double z, final double toX, final double toY, final double toZ) {
        final double dx = toX - x;
        final double dy = toY - y;
        final double dz = toZ - z;
        final double length = dx * dx + dy * dy + dz * dz;
        final double part = length == 0.0 ? 0.0 : Math.clamp(((at.x - x) * dx + (at.y - y) * dy + (at.z - z) * dz) / length, 0.0, 1.0);
        return Math.sqrt(square(x + dx * part - at.x) + square(y + dy * part - at.y) + square(z + dz * part - at.z));
    }

    private static double square(final double value) {
        return value * value;
    }
}
