package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record EraseMobPayload(int entityId, boolean upperHalf) implements CustomPayload {
    public static final CustomPayload.Id<EraseMobPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "erase_mob"));

    public static final PacketCodec<RegistryByteBuf, EraseMobPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, EraseMobPayload::entityId,
            PacketCodecs.BOOL, EraseMobPayload::upperHalf,
            EraseMobPayload::new
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
