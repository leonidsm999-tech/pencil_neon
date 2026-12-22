package com.doodleworld.client.renderer;

import com.doodleworld.block.DoodleStickerBlock;
import com.doodleworld.block.DoodleStickerBlockEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

public class DoodleStickerBlockEntityRenderer implements BlockEntityRenderer<DoodleStickerBlockEntity> {
    public DoodleStickerBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
    }

    @Override
    public void render(DoodleStickerBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        String b64 = entity.getPixelsBase64();
        if (b64 == null || b64.isEmpty()) return;

        Identifier tex = DoodleItemRenderer.getPlainSketchTexture(b64);
        if (tex == null) return;

        Direction facing = entity.getCachedState().contains(DoodleStickerBlock.FACING)
                ? entity.getCachedState().get(DoodleStickerBlock.FACING)
                : Direction.NORTH;

        matrices.push();
        matrices.translate(0.5, 0.5, 0.5);

        switch (facing) {
            case SOUTH -> {
                // Glued to the north side of this block (facing south)
                matrices.translate(0.0, 0.0, -0.49);
            }
            case NORTH -> {
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0f));
                matrices.translate(0.0, 0.0, -0.49);
            }
            case EAST -> {
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90.0f));
                matrices.translate(0.0, 0.0, -0.49);
            }
            case WEST -> {
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90.0f));
                matrices.translate(0.0, 0.0, -0.49);
            }
            case UP -> {
                // Glued flat onto the floor!
                matrices.translate(0.0, -0.49, 0.0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-90.0f));
            }
            case DOWN -> {
                // Glued flat onto the ceiling!
                matrices.translate(0.0, 0.49, 0.0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0f));
            }
        }

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(entry, -0.48f, -0.48f, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.48f, -0.48f, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.48f, 0.48f, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.48f, 0.48f, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
    }
}
