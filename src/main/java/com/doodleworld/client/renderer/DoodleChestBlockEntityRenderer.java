package com.doodleworld.client.renderer;

import com.doodleworld.block.DoodleChestBlock;
import com.doodleworld.block.DoodleChestBlockEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

public class DoodleChestBlockEntityRenderer implements BlockEntityRenderer<DoodleChestBlockEntity> {
    public DoodleChestBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
    }

    @Override
    public void render(DoodleChestBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        String b64 = entity.getPixelsBase64();
        if (b64 == null || b64.isEmpty()) return;

        Identifier tex = DoodleItemRenderer.getPlainSketchTexture(b64);
        if (tex == null) return;

        Direction facing = entity.getCachedState().contains(DoodleChestBlock.FACING)
                ? entity.getCachedState().get(DoodleChestBlock.FACING)
                : Direction.NORTH;

        matrices.push();
        matrices.translate(0.5, 0.5, 0.5);
        float rotY = switch (facing) {
            case SOUTH -> 0.0f;
            case WEST -> -90.0f;
            case NORTH -> 180.0f;
            case EAST -> 90.0f;
            default -> 0.0f;
        };
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rotY));
        matrices.translate(0.0, 0.0, 0.506);

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(entry, -0.45f, -0.45f, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.45f, -0.45f, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.45f, 0.45f, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.45f, 0.45f, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
    }
}
