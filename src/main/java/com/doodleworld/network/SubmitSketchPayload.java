package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record SubmitSketchPayload(
        byte[] pngBytes,
        boolean worldMode,
        int pencilTier,
        double spawnX,
        double spawnY,
        double spawnZ
) implements CustomPayload {
    public static final CustomPayload.Id<SubmitSketchPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "submit_sketch"));

    public static final PacketCodec<RegistryByteBuf, SubmitSketchPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.BYTE_ARRAY, SubmitSketchPayload::pngBytes,
            PacketCodecs.BOOL, SubmitSketchPayload::worldMode,
            PacketCodecs.VAR_INT, SubmitSketchPayload::pencilTier,
            PacketCodecs.DOUBLE, SubmitSketchPayload::spawnX,
            PacketCodecs.DOUBLE, SubmitSketchPayload::spawnY,
            PacketCodecs.DOUBLE, SubmitSketchPayload::spawnZ,
            SubmitSketchPayload::new
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
