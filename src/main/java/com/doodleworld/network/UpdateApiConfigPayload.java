package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record UpdateApiConfigPayload(String apiKey, String model) implements CustomPayload {
    public static final CustomPayload.Id<UpdateApiConfigPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "update_api_config"));

    public static final PacketCodec<RegistryByteBuf, UpdateApiConfigPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, UpdateApiConfigPayload::apiKey,
            PacketCodecs.STRING, UpdateApiConfigPayload::model,
            UpdateApiConfigPayload::new
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
