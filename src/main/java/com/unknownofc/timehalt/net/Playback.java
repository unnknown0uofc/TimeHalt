/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

// Slow motion replay of one entity. Its clock only slows down once it moves.
public final class Playback {

    private final Trail trail;
    private double time;
    private double known;

    public Playback(final double time, final double x, final double y, final double z) {
        this(time, steps(x), steps(y), steps(z));
    }

    Playback(final double time, final long x, final long y, final long z) {
        this.trail = new Trail(time, x, y, z);
        this.time = time;
        this.known = time;
    }

    public void add(final double from, final double to, final double x, final double y, final double z) {
        this.add(from, to, steps(x), steps(y), steps(z));
    }

    void add(final double from, final double to, final long x, final long y, final long z) {
        this.time = Math.min(this.time, Math.max(from, this.trail.end()));
        this.trail.add(from, to, x, y, z);
    }

    public void advance(final Beat beat) {
        this.advance(beat, Double.POSITIVE_INFINITY, false);
    }

    void advance(final Beat beat, final double nextEvent, final boolean busy) {
        this.known = beat.known();
        if (beat.isRush()) {
            this.time += Math.max(0.0, this.known - this.time) * beat.share();
            return;
        }
        this.time = Math.min(this.time + beat.step(), this.known);
        final double next = Math.min(this.trail.nextMove(this.time, this.known), nextEvent);
        if (next != Double.POSITIVE_INFINITY) {
            this.time = Math.clamp(next, this.time, this.known);
        } else if (!busy) {
            this.time = this.known;
        }
    }

    double time() {
        return this.time;
    }

    boolean isOver() {
        return this.trail.end() <= this.time;
    }

    Trail.Spot spot() {
        return this.trail.at(this.time, this.known);
    }

    public double x() {
        return this.spot().x() / Trail.BLOCK;
    }

    public double y() {
        return this.spot().y() / Trail.BLOCK;
    }

    public double z() {
        return this.spot().z() / Trail.BLOCK;
    }

    private static long steps(final double position) {
        return Math.round(position * Trail.BLOCK);
    }
}
