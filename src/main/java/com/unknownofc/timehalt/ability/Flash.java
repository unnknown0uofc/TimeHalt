/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

// The steps of one flash, one per tick: to the victim, strike, and back to where the caster really is
final class Flash {

    private static final int DASH_STEPS = 3;
    private static final int MAX_STRIKES = 5;

    record Step(int untilTick, @Nullable StoredHit aim, List<StoredHit> hits) {

        private boolean isAimedAt(final @Nullable StoredHit other) {
            return this.aim == null ? other == null : other != null && this.aim.victim().equals(other.victim());
        }
    }

    private final Deque<Step> steps;

    private Flash(final Deque<Step> steps) {
        this.steps = steps;
    }

    static Flash plan(final int from, final int to, final List<StoredHit> hits, final boolean followVictim) {
        final Deque<Step> steps = new ArrayDeque<>();
        int shown = from;
        for (final List<StoredHit> strike : strikes(hits)) {
            final StoredHit last = strike.getLast();
            final StoredHit aim = followVictim ? last : null;
            final boolean sameTarget = !steps.isEmpty() && steps.getLast().isAimedAt(aim);
            if (!sameTarget && last.tick() - shown >= 2) {
                steps.add(new Step(shown + (last.tick() - shown) / 2, aim, List.of()));
            }
            shown = Math.max(shown, last.tick());
            steps.add(new Step(shown, aim, strike));
        }
        final int rest = hits.isEmpty() ? DASH_STEPS : 2;
        for (int i = 1; i <= rest; i++) {
            final int until = shown + (int) Math.round((to - shown) * (double) i / rest);
            if (i == rest || until > shown) {
                steps.add(new Step(until, null, List.of()));
            }
        }
        return new Flash(steps);
    }

    static Flash quiet(final int to) {
        return new Flash(new ArrayDeque<>(List.of(new Step(to, null, List.of()))));
    }

    private static List<List<StoredHit>> strikes(final List<StoredHit> hits) {
        final int perStep = Math.ceilDiv(Math.max(1, hits.size()), MAX_STRIKES);
        final List<List<StoredHit>> inOrder = new ArrayList<>();
        for (final StoredHit hit : hits) {
            final List<StoredHit> last = inOrder.isEmpty() ? null : inOrder.getLast();
            if (last != null && last.size() < perStep && last.getLast().victim().equals(hit.victim())) {
                last.add(hit);
            } else {
                inOrder.add(new ArrayList<>(List.of(hit)));
            }
        }
        if (inOrder.size() <= MAX_STRIKES) {
            return inOrder;
        }

        final Map<LivingEntity, List<StoredHit>> byVictim = new LinkedHashMap<>();
        hits.forEach(hit -> byVictim.computeIfAbsent(hit.victim(), victim -> new ArrayList<>()).add(hit));
        final List<List<StoredHit>> shares = List.copyOf(byVictim.values());
        final int steps = Math.min(MAX_STRIKES, shares.size());
        return IntStream.range(0, steps)
            .mapToObj(step -> shares.subList(step * shares.size() / steps, (step + 1) * shares.size() / steps).stream().flatMap(List::stream).toList())
            .toList();
    }

    @Nullable Step next() {
        return this.steps.poll();
    }

    boolean isOver() {
        return this.steps.isEmpty();
    }
}
