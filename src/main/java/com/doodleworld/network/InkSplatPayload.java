package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record InkSplatPayload(int durationTicks) implements CustomPayload {
    public static final CustomPayload.Id<InkSplatPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "ink_splat"));

    public static final PacketCodec<RegistryByteBuf, InkSplatPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, InkSplatPayload::durationTicks,
            InkSplatPayload::new
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
