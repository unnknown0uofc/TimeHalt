/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.ability;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

// The few things the API has no methods for. Spigot and Paper both use Mojang names since 26.1
final class Internals {

    private static final class Getter {

        private final String name;
        private final boolean field;
        private final Map<Class<?>, AccessibleObject> found = new HashMap<>();

        private Getter(final String name, final boolean field) {
            this.name = name;
            this.field = field;
        }

        private AccessibleObject member(final Object owner) throws ReflectiveOperationException {
            AccessibleObject member = this.found.get(owner.getClass());
            if (member == null) {
                member = this.field ? field(owner.getClass(), this.name) : owner.getClass().getMethod(this.name);
                this.found.put(owner.getClass(), member);
            }
            return member;
        }

        private Object get(final Object owner) throws ReflectiveOperationException {
            return this.member(owner) instanceof final Field value ? value.get(owner) : ((Method) this.member(owner)).invoke(owner);
        }

        private void set(final Object owner, final Object value) throws ReflectiveOperationException {
            ((Field) this.member(owner)).set(owner, value);
        }

        private static Field field(final Class<?> owner, final String name) throws NoSuchFieldException {
            for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
                for (final Field field : type.getDeclaredFields()) {
                    if (field.getName().equals(name)) {
                        field.setAccessible(true);
                        return field;
                    }
                }
            }
            throw new NoSuchFieldException(name);
        }
    }

    private static final Getter HANDLE = new Getter("getHandle", false);
    private static final Getter TRACKER = new Getter("moonrise$getTrackedEntity", false);
    private static final Getter SERVER_ENTITY = new Getter("serverEntity", true);
    private static final Getter POSITION_CODEC = new Getter("positionCodec", true);
    private static final Getter BASE = new Getter("base", true);
    private static final Getter X = new Getter("x", false);
    private static final Getter Y = new Getter("y", false);
    private static final Getter Z = new Getter("z", false);
    private static final Getter LEVEL = new Getter("level", false);
    private static final Getter CHUNK_SOURCE = new Getter("getChunkSource", false);
    private static final Getter CHUNK_MAP = new Getter("chunkMap", true);
    private static final Getter ENTITY_MAP = new Getter("entityMap", true);
    private static final Getter ID = new Getter("getId", false);
    private static final Getter CHARGE = new Getter("attackStrengthTicker", true);
    private static final Getter BOX = new Getter("getBoundingBox", false);
    private static boolean knowsLastSent = true;
    private static boolean hasTrackerGetter = true;
    private static boolean knowsBoxes = true;
    private static @Nullable Constructor<?> newBox;
    private static @Nullable Method setBox;
    private static @Nullable Method setPosition;

    private Internals() {
    }

    static @Nullable Vector lastSent(final Entity entity) {
        if (!knowsLastSent) {
            return null;
        }
        try {
            final Object tracker = tracker(HANDLE.get(entity));
            if (tracker == null) {
                return null;
            }
            final Object base = BASE.get(POSITION_CODEC.get(SERVER_ENTITY.get(tracker)));
            return new Vector((double) X.get(base), (double) Y.get(base), (double) Z.get(base));
        } catch (final ReflectiveOperationException | RuntimeException exception) {
            knowsLastSent = false;
            return null;
        }
    }

    private static @Nullable Object tracker(final Object handle) throws ReflectiveOperationException {
        if (hasTrackerGetter) {
            try {
                return TRACKER.get(handle);
            } catch (final NoSuchMethodException exception) {
                hasTrackerGetter = false;
            }
        }
        final Object map = ENTITY_MAP.get(CHUNK_MAP.get(CHUNK_SOURCE.get(LEVEL.get(handle))));
        return ((Int2ObjectMap<?>) map).get((int) ID.get(handle));
    }

    static int charge(final Player player) {
        try {
            return (int) CHARGE.get(HANDLE.get(player));
        } catch (final ReflectiveOperationException | RuntimeException exception) {
            return 0;
        }
    }

    static void charge(final Player player, final int ticks) {
        try {
            CHARGE.set(HANDLE.get(player), ticks);
        } catch (final ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    static boolean place(final Entity entity, final Location at) {
        try {
            final Object handle = HANDLE.get(entity);
            setPosition(handle.getClass()).invoke(handle, at.getX(), at.getY(), at.getZ());
            return true;
        } catch (final ReflectiveOperationException | RuntimeException exception) {
            return false;
        }
    }

    private static Method setPosition(final Class<?> type) throws NoSuchMethodException {
        Method method = setPosition;
        if (method == null || !method.getDeclaringClass().isAssignableFrom(type)) {
            method = type.getMethod("setPos", double.class, double.class, double.class);
            setPosition = method;
        }
        return method;
    }

    static void shape(final Entity entity, final BoundingBox body) {
        if (!knowsBoxes) {
            return;
        }
        try {
            final Object handle = HANDLE.get(entity);
            if (newBox == null || setBox == null) {
                final Class<?> type = BOX.get(handle).getClass();
                newBox = type.getConstructor(double.class, double.class, double.class, double.class, double.class, double.class);
                setBox = handle.getClass().getMethod("setBoundingBox", type);
            }
            setBox.invoke(handle, newBox.newInstance(body.getMinX(), body.getMinY(), body.getMinZ(), body.getMaxX(), body.getMaxY(), body.getMaxZ()));
        } catch (final ReflectiveOperationException | RuntimeException exception) {
            knowsBoxes = false;
        }
    }
}
