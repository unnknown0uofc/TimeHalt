/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

public record Neighbor(int id, boolean player, boolean living, boolean exact, boolean free, double x, double y, double z, float yaw, float pitch) {
}
