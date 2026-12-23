package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record LightningFxPayload(
        double x1, double y1, double z1,
        double x2, double y2, double z2
) implements CustomPayload {
    public static final CustomPayload.Id<LightningFxPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "lightning_fx"));

    public static final PacketCodec<RegistryByteBuf, LightningFxPayload> CODEC = new PacketCodec<>() {
        @Override
        public LightningFxPayload decode(RegistryByteBuf buf) {
            return new LightningFxPayload(
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble()
            );
        }

        @Override
        public void encode(RegistryByteBuf buf, LightningFxPayload v) {
            buf.writeDouble(v.x1()); buf.writeDouble(v.y1()); buf.writeDouble(v.z1());
            buf.writeDouble(v.x2()); buf.writeDouble(v.y2()); buf.writeDouble(v.z2());
        }
    };

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
