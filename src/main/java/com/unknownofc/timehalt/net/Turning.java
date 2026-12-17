/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import java.util.ArrayDeque;

final class Turning {

    private static final double TURN_TICKS = 2.0;

    private record Turn(double time, float yaw, float pitch) {
    }

    private final ArrayDeque<Turn> ahead = new ArrayDeque<>(4);
    private boolean known;
    private float fromYaw;
    private float fromPitch;
    private float yaw;
    private float pitch;

    void start(final float yaw, final float pitch) {
        this.known = true;
        this.fromYaw = yaw;
        this.fromPitch = pitch;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    void add(final double time, final float yaw, final float pitch) {
        this.ahead.add(new Turn(time, yaw, pitch));
    }

    boolean advance(final double when) {
        if (this.ahead.isEmpty()) {
            return false;
        }
        final boolean first = !this.known;
        while (!this.ahead.isEmpty() && this.ahead.peek().time <= when) {
            final Turn passed = this.ahead.poll();
            this.known = true;
            this.fromYaw = passed.yaw;
            this.fromPitch = passed.pitch;
        }
        if (!this.known) {
            return false;
        }
        float newYaw = this.fromYaw;
        float newPitch = this.fromPitch;
        final Turn next = this.ahead.peek();
        if (next != null && when > next.time - TURN_TICKS) {
            final float part = (float) (1.0 - (next.time - when) / TURN_TICKS);
            newYaw += wrap(next.yaw - this.fromYaw) * part;
            newPitch += (next.pitch - this.fromPitch) * part;
        }
        final boolean visible = first || packed(newYaw) != packed(this.yaw) || packed(newPitch) != packed(this.pitch);
        if (visible) {
            this.yaw = newYaw;
            this.pitch = newPitch;
        }
        return visible;
    }

    boolean isOver() {
        return this.ahead.isEmpty();
    }

    float yaw() {
        return this.yaw;
    }

    float pitch() {
        return this.pitch;
    }

    private static int packed(final float degrees) {
        return (int) Math.floor(degrees * 256.0F / 360.0F) & 0xFF;
    }

    private static float wrap(final float degrees) {
        return degrees - 360.0F * Math.round(degrees / 360.0F);
    }
}
