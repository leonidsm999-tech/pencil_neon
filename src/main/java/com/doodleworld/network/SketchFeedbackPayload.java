package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record SketchFeedbackPayload(String message, int quality) implements CustomPayload {
    public static final CustomPayload.Id<SketchFeedbackPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "sketch_feedback"));

    public static final PacketCodec<RegistryByteBuf, SketchFeedbackPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, SketchFeedbackPayload::message,
            PacketCodecs.VAR_INT, SketchFeedbackPayload::quality,
            SketchFeedbackPayload::new
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
