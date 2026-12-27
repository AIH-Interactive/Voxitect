// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.platform;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.aihmc.voxitect.protocol.Message;

/** Raw Bridge packets have no Forge discriminator. Copy before the network callback releases the buffer. */
public record BridgePayload(byte[] data) {
    public static final ResourceLocation ID = new ResourceLocation(Message.CHANNEL);

    public static BridgePayload copy(FriendlyByteBuf buffer) {
        if (buffer == null || buffer.readableBytes() > Message.LIMIT) return new BridgePayload(new byte[0]);
        byte[] data = new byte[buffer.readableBytes()];
        buffer.getBytes(buffer.readerIndex(), data);
        return new BridgePayload(data);
    }

    public FriendlyByteBuf buffer() {
        return new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
    }
}
