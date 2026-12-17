/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import java.util.function.Function;

final class Peek {

    private Peek() {
    }

    static int varInt(final ProtocolPacketEvent event) {
        final Object buffer = event.getByteBuf();
        final int index = ByteBufHelper.readerIndex(buffer);
        final int value = ByteBufHelper.readVarInt(buffer);
        ByteBufHelper.readerIndex(buffer, index);
        return value;
    }

    static int secondVarInt(final ProtocolPacketEvent event) {
        final Object buffer = event.getByteBuf();
        final int index = ByteBufHelper.readerIndex(buffer);
        ByteBufHelper.readVarInt(buffer);
        final int value = ByteBufHelper.readVarInt(buffer);
        ByteBufHelper.readerIndex(buffer, index);
        return value;
    }

    static int rawInt(final ProtocolPacketEvent event) {
        final Object buffer = event.getByteBuf();
        final int index = ByteBufHelper.readerIndex(buffer);
        final int value = ByteBufHelper.readInt(buffer);
        ByteBufHelper.readerIndex(buffer, index);
        return value;
    }

    static <W extends PacketWrapper<W>> W decode(final PacketSendEvent event, final Function<PacketSendEvent, W> type) {
        final Object buffer = event.getByteBuf();
        final int index = ByteBufHelper.readerIndex(buffer);
        final PacketWrapper<?> previous = event.getLastUsedWrapper();
        final W wrapper = type.apply(event);
        event.setLastUsedWrapper(previous);
        ByteBufHelper.readerIndex(buffer, index);
        return wrapper;
    }
}
