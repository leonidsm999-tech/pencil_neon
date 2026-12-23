package com.doodleworld.registry;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.component.CustomDoodleData;
import com.mojang.serialization.Codec;
import net.minecraft.component.ComponentType;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class ModComponents {
    public static final ComponentType<CustomDoodleData> DOODLE_DATA = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_data"),
            ComponentType.<CustomDoodleData>builder()
                    .codec(CustomDoodleData.CODEC)
                    .packetCodec(CustomDoodleData.PACKET_CODEC)
                    .build()
    );

    public static final ComponentType<Integer> PENCIL_INK = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "pencil_ink"),
            ComponentType.<Integer>builder()
                    .codec(Codec.INT)
                    .packetCodec(PacketCodecs.VAR_INT)
                    .build()
    );

    public static final ComponentType<Boolean> WORLD_MODE = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "world_mode"),
            ComponentType.<Boolean>builder()
                    .codec(Codec.BOOL)
                    .packetCodec(PacketCodecs.BOOL)
                    .build()
    );

    public static final ComponentType<Integer> PENCIL_MODE = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "pencil_mode"),
            ComponentType.<Integer>builder()
                    .codec(Codec.INT)
                    .packetCodec(PacketCodecs.VAR_INT)
                    .build()
    );

    public static void register() {
    }
}
