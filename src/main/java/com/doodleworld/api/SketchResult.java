package com.doodleworld.api;

public record SketchResult(
        String type,       // "i" (item), "s" (structure), "e" (entity)
        String id,         // minecraft item/entity id
        int quality,       // 0..10
        String comment,    // short Russian reaction
        String structType, // house|wall|bridge|tower|extrude
        int width,
        int height
) {}
