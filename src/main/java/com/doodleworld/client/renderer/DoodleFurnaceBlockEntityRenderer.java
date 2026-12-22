package com.doodleworld.client.renderer;

import com.doodleworld.block.DoodleFurnaceBlockEntity;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

public class DoodleFurnaceBlockEntityRenderer implements BlockEntityRenderer<DoodleFurnaceBlockEntity> {
    public DoodleFurnaceBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
    }

    @Override
    public void render(DoodleFurnaceBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        String b64 = entity.getPixelsBase64();
        if (b64 == null || b64.isEmpty()) return;

        boolean lit = entity.getCachedState().contains(AbstractFurnaceBlock.LIT)
                && entity.getCachedState().get(AbstractFurnaceBlock.LIT);
        Identifier tex = DoodleItemRenderer.getFurnaceSketchTexture(b64, lit);
        if (tex == null) return;

        Direction facing = entity.getCachedState().contains(AbstractFurnaceBlock.FACING)
                ? entity.getCachedState().get(AbstractFurnaceBlock.FACING)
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
        // Glue flat against the back wall!
        matrices.translate(0.0, 0.0, -0.49);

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
