/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.fx;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class ClockFace {

    private static final int UNFOLD_TICKS = 8;
    private static final int FOLD_TICKS = 6;
    private static final int HOURS = 12;
    private static final int RING_PARTS = 20;
    private static final double RING_RADIUS = 3.1;
    private static final float THICKNESS = 0.03F;
    private static final float NOTHING = 0.001F;

    private static final class Part {

        private final BlockDisplay display;
        private final Transformation shape;
        private final double speed;
        private double yaw;

        private Part(final BlockDisplay display, final Transformation shape, final double speed, final double yaw) {
            this.display = display;
            this.shape = shape;
            this.speed = speed;
            this.yaw = yaw;
        }
    }

    private final Plugin plugin;
    private final Player viewer;
    private final Location center;
    private final IntConsumer announce;
    private final List<Part> parts = new ArrayList<>();
    private int age;
    private int foldedAt = -1;

    ClockFace(final Plugin plugin, final Player viewer, final IntConsumer announce) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.announce = announce;
        this.center = viewer.getLocation().add(0.0, 0.03, 0.0);
        this.center.setPitch(0.0F);

        for (int hour = 0; hour < HOURS; hour++) {
            final boolean quarter = hour % 3 == 0;
            this.add(Material.GOLD_BLOCK, hour * 360.0 / HOURS, quarter ? 0.22F : 0.12F, quarter ? 0.8F : 0.5F, quarter ? 2.1F : 2.4F, 0.0F, 0.0);
        }
        final float side = (float) (2.0 * RING_RADIUS * Math.tan(Math.PI / RING_PARTS));
        for (int part = 0; part < RING_PARTS; part++) {
            this.add(Material.GOLD_BLOCK, part * 360.0 / RING_PARTS, side, 0.07F, (float) RING_RADIUS, 0.0F, 0.0);
        }
        this.add(Material.SMOOTH_QUARTZ, 0.0, 0.16F, 1.3F, 0.0F, 0.02F, 2.0);
        this.add(Material.SMOOTH_QUARTZ, 0.0, 0.10F, 2.1F, 0.0F, 0.04F, 8.0);
        this.add(Material.REDSTONE_BLOCK, 0.0, 0.04F, 2.7F, -0.4F, 0.06F, 24.0);
        this.add(Material.GOLD_BLOCK, 45.0, 0.26F, 0.26F, -0.13F, 0.07F, 0.0);
    }

    private void add(final Material material, final double yaw, final float width, final float length, final float from, final float height, final double speed) {
        final Location at = this.center.clone();
        at.setYaw((float) yaw);
        final BlockDisplay display = at.getWorld().spawn(at, BlockDisplay.class, made -> {
            made.setVisibleByDefault(false);
            made.setPersistent(false);
            made.setBlock(material.createBlockData());
            made.setBrightness(new Display.Brightness(15, 15));
            made.setShadowRadius(0.0F);
            made.setTransformation(shape(0.0F, NOTHING, NOTHING, 0.0F));
            made.setInterpolationDuration(UNFOLD_TICKS);
            this.announce.accept(made.getEntityId());
            this.viewer.showEntity(this.plugin, made);
        });
        this.parts.add(new Part(display, shape(from, width, length, height), speed, yaw));
    }

    private static Transformation shape(final float from, final float width, final float length, final float height) {
        return new Transformation(new Vector3f(-width / 2.0F, height, from), new Quaternionf(), new Vector3f(width, THICKNESS, length), new Quaternionf());
    }

    void tick(final double pace) {
        this.age++;
        for (final Part part : this.parts) {
            if (this.age == 2) {
                part.display.setInterpolationDelay(0);
                part.display.setTransformation(part.shape);
            }
            if (part.speed > 0.0) {
                part.yaw += part.speed * pace;
                part.display.setRotation((float) (part.yaw % 360.0), 0.0F);
            }
        }
        if (this.foldedAt >= 0 && this.age >= this.foldedAt + FOLD_TICKS) {
            this.remove();
        }
    }

    void fold() {
        if (this.foldedAt < 0) {
            this.foldedAt = this.age;
            for (final Part part : this.parts) {
                part.display.setInterpolationDuration(FOLD_TICKS);
                part.display.setInterpolationDelay(0);
                part.display.setTransformation(shape(0.0F, NOTHING, NOTHING, 0.0F));
            }
        }
    }

    boolean isGone() {
        return this.parts.isEmpty();
    }

    void remove() {
        this.parts.forEach(part -> part.display.remove());
        this.parts.clear();
    }
}
