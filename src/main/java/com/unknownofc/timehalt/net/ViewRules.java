/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import java.util.function.IntConsumer;
import org.jetbrains.annotations.Nullable;

/**
 * @param attacks receives the attacks on slowed entities on the network thread, or null if the server has an event for them
 */
public record ViewRules(double worldSpeed, boolean slowMobs, boolean bedrock, @Nullable IntConsumer attacks) {
}
