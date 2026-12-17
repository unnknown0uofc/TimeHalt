/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

public record Sample(int id, double x, double y, double z, double speedX, double speedY, double speedZ, float yaw, float pitch, boolean onGround) {
}
