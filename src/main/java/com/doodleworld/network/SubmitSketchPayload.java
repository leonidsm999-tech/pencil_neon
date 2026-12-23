package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record SubmitSketchPayload(
        byte[] pngBytes,
        boolean worldMode,
        int pencilTier,
        double spawnX,
        double spawnY,
        double spawnZ,
        int faceOrdinal,
        boolean lookingDown,
        float drawnBlocksSpan
) implements CustomPayload {
    public static final CustomPayload.Id<SubmitSketchPayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "submit_sketch"));

    public static final PacketCodec<RegistryByteBuf, SubmitSketchPayload> CODEC = new PacketCodec<>() {
        @Override
        public SubmitSketchPayload decode(RegistryByteBuf buf) {
            byte[] png = buf.readByteArray();
            boolean worldMode = buf.readBoolean();
            int tier = buf.readVarInt();
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            int faceOrdinal = buf.readVarInt();
            boolean lookingDown = buf.readBoolean();
            float drawnBlocksSpan = buf.readFloat();
            return new SubmitSketchPayload(png, worldMode, tier, x, y, z, faceOrdinal, lookingDown, drawnBlocksSpan);
        }

        @Override
        public void encode(RegistryByteBuf buf, SubmitSketchPayload value) {
            buf.writeByteArray(value.pngBytes());
            buf.writeBoolean(value.worldMode());
            buf.writeVarInt(value.pencilTier());
            buf.writeDouble(value.spawnX());
            buf.writeDouble(value.spawnY());
            buf.writeDouble(value.spawnZ());
            buf.writeVarInt(value.faceOrdinal());
            buf.writeBoolean(value.lookingDown());
            buf.writeFloat(value.drawnBlocksSpan());
        }
    };

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
