// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.platform;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import top.aihmc.voxitect.protocol.Message;

public record BridgePayload(byte[] data) implements CustomPacketPayload {
    public static final Type<BridgePayload> TYPE = new Type<>(ResourceLocation.parse(Message.CHANNEL));
    public static final StreamCodec<FriendlyByteBuf, BridgePayload> CODEC = CustomPacketPayload.codec(
            BridgePayload::write, BridgePayload::read);

    private static BridgePayload read(FriendlyByteBuf buffer) {
        int length = buffer.readableBytes();
        if (length > Message.LIMIT) {
            buffer.skipBytes(length);
            return new BridgePayload(new byte[0]);
        }
        byte[] data = new byte[length];
        buffer.readBytes(data);
        return new BridgePayload(data);
    }

    private void write(FriendlyByteBuf buffer) {
        buffer.writeBytes(data);
    }

    @Override
    public Type<BridgePayload> type() {
        return TYPE;
    }
}
