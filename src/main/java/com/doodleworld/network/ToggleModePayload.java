package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record ToggleModePayload() implements CustomPayload {
    public static final CustomPayload.Id<ToggleModePayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "toggle_mode"));

    public static final PacketCodec<RegistryByteBuf, ToggleModePayload> CODEC =
            PacketCodec.unit(new ToggleModePayload());

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
