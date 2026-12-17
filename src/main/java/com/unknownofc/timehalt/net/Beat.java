/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

/**
 * @param step  ticks the slow world moves on
 * @param share part of the backlog that is shown while time catches up, 0 while it is slow
 * @param known last tick that is completely over
 */
public record Beat(double step, double share, double known) {

    public boolean isRush() {
        return this.share > 0.0;
    }
}
