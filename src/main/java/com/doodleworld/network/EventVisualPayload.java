package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record EventVisualPayload(
        int kind, // 0=NONE, 1=GIANT_ERASER, 2=GIANT_PENCIL, 3=SCISSORS_BOX, 4=SHREDDER_LINE, 5=PAGE_FLIP
        double x,
        double y,
        double z,
        float progress,
        float scale
) implements CustomPayload {
    public static final int NONE = 0;
    public static final int GIANT_ERASER = 1;
    public static final int GIANT_PENCIL = 2;
    public static final int SCISSORS_BOX = 3;
    public static final int SHREDDER_LINE = 4;
    public static final int PAGE_FLIP = 5;

    public static final CustomPayload.Id<EventVisualPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "event_visual"));

    public static final PacketCodec<RegistryByteBuf, EventVisualPayload> CODEC = new PacketCodec<>() {
        @Override
        public EventVisualPayload decode(RegistryByteBuf buf) {
            return new EventVisualPayload(
                    buf.readVarInt(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat()
            );
        }

        @Override
        public void encode(RegistryByteBuf buf, EventVisualPayload v) {
            buf.writeVarInt(v.kind());
            buf.writeDouble(v.x()); buf.writeDouble(v.y()); buf.writeDouble(v.z());
            buf.writeFloat(v.progress());
            buf.writeFloat(v.scale());
        }
    };

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
