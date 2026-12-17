/*
 * TimeHalt - https://unknownofc.com/
 * Copyright (c) 2026 unknown
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.unknownofc.timehalt.net;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import java.nio.ByteBuffer;

record RawPacket(int packetId, byte[] body) {

    private static final float LOWEST_PITCH = 0.5F;

    static RawPacket copyOf(final PacketSendEvent event) {
        return new RawPacket(event.getPacketId(), ByteBufHelper.copyBytes(event.getByteBuf()));
    }

    RawPacket slowedSound() {
        final ByteBuffer bytes = ByteBuffer.wrap(this.body.clone());
        final int index = bytes.capacity() - Long.BYTES - Float.BYTES;
        bytes.putFloat(index, Math.max(LOWEST_PITCH, bytes.getFloat(index) * LOWEST_PITCH));
        return new RawPacket(this.packetId, bytes.array());
    }

    void write(final Object channel) {
        final Object buffer = ChannelHelper.pooledByteBuf(channel);
        ByteBufHelper.writeVarInt(buffer, this.packetId);
        ByteBufHelper.writeBytes(buffer, this.body);

        PacketEvents.getAPI().getProtocolManager().writePacket(channel, buffer);
    }
}
