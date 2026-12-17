/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import java.util.Arrays;

final class Trail {

    static final double BLOCK = Motion.STEPS;
    private static final double SMOOTHING = 3.0;
    private static final long JUMP = 8L * 4096L;
    private static final double REST = 5.0;
    private static final int TIDY = 64;

    private double[] times = new double[8];
    private long[] xs = new long[8];
    private long[] ys = new long[8];
    private long[] zs = new long[8];
    private boolean[] jumps = new boolean[8];
    private int size;
    private int reached;

    record Spot(long x, long y, long z) {

        boolean isFarFrom(final Spot other) {
            return Math.max(Math.abs(this.x - other.x), Math.max(Math.abs(this.y - other.y), Math.abs(this.z - other.z))) > JUMP;
        }
    }

    Trail(final double time, final long x, final long y, final long z) {
        this.append(time, x, y, z);
    }

    void add(final double from, final double to, final long x, final long y, final long z) {
        final int last = this.size - 1;
        if (x == this.xs[last] && y == this.ys[last] && z == this.zs[last]) {
            return;
        }
        if (to <= this.times[last]) {
            this.xs[last] = x;
            this.ys[last] = y;
            this.zs[last] = z;
            this.jumps[last] = last > 0 && this.spot(last).isFarFrom(this.spot(last - 1));
            return;
        }
        if (from > this.times[last]) {
            this.append(from, this.xs[last], this.ys[last], this.zs[last]);
        }
        this.append(to, x, y, z);
    }

    private void append(final double time, final long x, final long y, final long z) {
        if (this.size == this.times.length) {
            this.makeRoom();
        }
        this.times[this.size] = time;
        this.xs[this.size] = x;
        this.ys[this.size] = y;
        this.zs[this.size] = z;
        this.jumps[this.size] = this.size > 0 && this.spot(this.size).isFarFrom(this.spot(this.size - 1));
        this.size++;
    }

    private void makeRoom() {
        int unused = this.reached;
        while (unused > 0 && this.times[unused] > this.times[this.reached] - SMOOTHING) {
            unused--;
        }
        if (unused >= TIDY) {
            final int kept = this.size - unused;
            for (final Object array : new Object[] {this.times, this.xs, this.ys, this.zs, this.jumps}) {
                System.arraycopy(array, unused, array, 0, kept);
            }
            this.size = kept;
            this.reached -= unused;
            return;
        }
        final int length = this.size * 2;
        this.times = Arrays.copyOf(this.times, length);
        this.xs = Arrays.copyOf(this.xs, length);
        this.ys = Arrays.copyOf(this.ys, length);
        this.zs = Arrays.copyOf(this.zs, length);
        this.jumps = Arrays.copyOf(this.jumps, length);
    }

    private Spot spot(final int index) {
        return new Spot(this.xs[index], this.ys[index], this.zs[index]);
    }

    double end() {
        return this.times[this.size - 1];
    }

    private void reach(final double when) {
        while (this.reached + 1 < this.size && this.times[this.reached + 1] <= when) {
            this.reached++;
        }
    }

    private boolean isRest(final int index, final double known) {
        if (index + 1 == this.size) {
            return known - this.times[index] >= REST;
        }
        return this.times[index + 1] - this.times[index] >= REST
            && this.xs[index] == this.xs[index + 1] && this.ys[index] == this.ys[index + 1] && this.zs[index] == this.zs[index + 1];
    }

    double nextMove(final double when, final double known) {
        this.reach(when);
        if (when < this.times[this.reached] || !this.isRest(this.reached, known)) {
            return when;
        }
        return this.reached + 1 == this.size ? Double.POSITIVE_INFINITY : this.times[this.reached + 1];
    }

    Spot at(final double when, final double known) {
        this.reach(when);
        if (this.isRest(this.reached, known)) {
            return this.exactly(when);
        }
        final double reach = Math.min(SMOOTHING, Math.min(when - this.smoothFrom(when, known), this.smoothTo(when, known) - when));
        if (reach < 0.01) {
            return this.exactly(when);
        }
        return this.average(when - reach, when + reach);
    }

    private double smoothFrom(final double when, final double known) {
        int index = this.reached;
        while (index > 0 && !this.jumps[index] && !this.isRest(index - 1, known) && this.times[index] > when - SMOOTHING) {
            index--;
        }
        return this.times[index];
    }

    private double smoothTo(final double when, final double known) {
        for (int index = this.reached + 1; index < this.size && this.times[index] < when + SMOOTHING; index++) {
            if (this.jumps[index] || this.isRest(index, known)) {
                return Math.min(known, this.times[index]);
            }
        }
        return known;
    }

    private Spot exactly(final double when) {
        final int next = this.reached + 1;
        if (next >= this.size || this.jumps[next] || when <= this.times[this.reached]) {
            return this.spot(this.reached);
        }
        final double part = (when - this.times[this.reached]) / (this.times[next] - this.times[this.reached]);
        return new Spot(between(this.xs, this.reached, part), between(this.ys, this.reached, part), between(this.zs, this.reached, part));
    }

    private static long between(final long[] values, final int index, final double part) {
        return values[index] + Math.round((values[index + 1] - values[index]) * part);
    }

    private Spot average(final double from, final double to) {
        int index = this.reached;
        while (index > 0 && this.times[index] > from) {
            index--;
        }
        final long baseX = this.xs[index];
        final long baseY = this.ys[index];
        final long baseZ = this.zs[index];
        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        for (; index < this.size && (index == 0 || this.times[index] < to); index++) {
            final boolean last = index + 1 == this.size;
            final double begin = index == 0 ? from : Math.max(from, this.times[index]);
            final double end = last ? to : Math.min(to, this.times[index + 1]);
            if (end <= begin) {
                continue;
            }
            final double length = end - begin;
            final double part = last || this.jumps[index + 1] ? 0.0
                : Math.max(0.0, (begin + end) / 2.0 - this.times[index]) / (this.times[index + 1] - this.times[index]);
            x += (this.xs[index] - baseX + (part == 0.0 ? 0.0 : (this.xs[index + 1] - this.xs[index]) * part)) * length;
            y += (this.ys[index] - baseY + (part == 0.0 ? 0.0 : (this.ys[index + 1] - this.ys[index]) * part)) * length;
            z += (this.zs[index] - baseZ + (part == 0.0 ? 0.0 : (this.zs[index + 1] - this.zs[index]) * part)) * length;
        }
        final double total = to - from;
        return new Spot(baseX + Math.round(x / total), baseY + Math.round(y / total), baseZ + Math.round(z / total));
    }
}
