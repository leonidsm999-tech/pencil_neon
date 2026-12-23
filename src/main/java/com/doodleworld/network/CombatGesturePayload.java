package com.doodleworld.network;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record CombatGesturePayload(
        int gestureId, // 0=CROSS, 1=CIRCLE_CAGE, 2=ZIGZAG_LIGHTNING, 3=THIN_WALL, 4=SPRING
        double x,
        double y,
        double z,
        int targetEntityId
) implements CustomPayload {
    public static final int GESTURE_CROSS = 0;
    public static final int GESTURE_CIRCLE = 1;
    public static final int GESTURE_ZIGZAG = 2;
    public static final int GESTURE_WALL = 3;
    public static final int GESTURE_SPRING = 4;

    public static final CustomPayload.Id<CombatGesturePayload> ID =
            new CustomPayload.Id<>(Identifier.of(DoodleWorldMod.MOD_ID, "combat_gesture"));

    public static final PacketCodec<RegistryByteBuf, CombatGesturePayload> CODEC = new PacketCodec<>() {
        @Override
        public CombatGesturePayload decode(RegistryByteBuf buf) {
            return new CombatGesturePayload(
                    buf.readVarInt(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readVarInt()
            );
        }

        @Override
        public void encode(RegistryByteBuf buf, CombatGesturePayload v) {
            buf.writeVarInt(v.gestureId());
            buf.writeDouble(v.x());
            buf.writeDouble(v.y());
            buf.writeDouble(v.z());
            buf.writeVarInt(v.targetEntityId());
        }
    };

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
