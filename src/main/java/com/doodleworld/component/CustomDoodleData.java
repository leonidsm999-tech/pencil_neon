package com.doodleworld.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;

public record CustomDoodleData(String pixelsBase64, int quality, String comment, String targetId) {
    public static final Codec<CustomDoodleData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("pixels").forGetter(CustomDoodleData::pixelsBase64),
            Codec.INT.fieldOf("quality").forGetter(CustomDoodleData::quality),
            Codec.STRING.fieldOf("comment").forGetter(CustomDoodleData::comment),
            Codec.STRING.fieldOf("target").forGetter(CustomDoodleData::targetId)
    ).apply(instance, CustomDoodleData::new));

    public static final PacketCodec<ByteBuf, CustomDoodleData> PACKET_CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, CustomDoodleData::pixelsBase64,
            PacketCodecs.VAR_INT, CustomDoodleData::quality,
            PacketCodecs.STRING, CustomDoodleData::comment,
            PacketCodecs.STRING, CustomDoodleData::targetId,
            CustomDoodleData::new
    );
}
