package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.entity.DoodlePlaneEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

public class DoodlePlaneRenderer extends EntityRenderer<DoodlePlaneEntity> {
    private static final Identifier TEX = Identifier.of(DoodleWorldMod.MOD_ID, "textures/block/doodle_block.png");

    public DoodlePlaneRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Identifier getTexture(DoodlePlaneEntity entity) {
        return TEX;
    }

    @Override
    public void render(DoodlePlaneEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider consumers, int light) {
        matrices.push();
        matrices.translate(0.0, 0.7, 0.0);

        float rYaw = MathHelper.lerp(tickDelta, entity.prevYaw, entity.getYaw());
        float rPitch = MathHelper.lerp(tickDelta, entity.prevPitch, entity.getPitch());
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-rYaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rPitch));

        // Giant 3.5-block folded 3D paper airplane (fullbright white paper + black marker outlines)
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry e = matrices.peek();

        // Left wing (folded slightly upward)
        putPaperQuad(vc, e,
                0.0f, 0.0f, 1.9f,
                0.0f, 0.0f, -1.6f,
                -1.7f, 0.35f, -1.5f,
                -0.1f, 0.08f, 1.8f,
                235, 236, 232);
        // Right wing
        putPaperQuad(vc, e,
                0.0f, 0.0f, 1.9f,
                0.1f, 0.08f, 1.8f,
                1.7f, 0.35f, -1.5f,
                0.0f, 0.0f, -1.6f,
                225, 226, 220);
        // Central bottom keel fin
        putPaperQuad(vc, e,
                0.0f, 0.0f, 1.9f,
                0.0f, 0.0f, -1.6f,
                0.0f, -0.55f, -1.5f,
                0.0f, -0.05f, 1.8f,
                205, 206, 200);
        // Dark ink crease stripe down the spine
        putPaperQuad(vc, e,
                -0.06f, 0.04f, 1.92f,
                0.06f, 0.04f, 1.92f,
                0.06f, 0.04f, -1.62f,
                -0.06f, 0.04f, -1.62f,
                15, 15, 15);

        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, consumers, light);
    }

    private static void putPaperQuad(VertexConsumer vc, MatrixStack.Entry e,
                                     float x1, float y1, float z1,
                                     float x2, float y2, float z2,
                                     float x3, float y3, float z3,
                                     float x4, float y4, float z4,
                                     int r, int g, int b) {
        // Double-sided so wings are visible from above and below
        vc.vertex(e, x1, y1, z1).color(r, g, b, 255);
        vc.vertex(e, x2, y2, z2).color(r, g, b, 255);
        vc.vertex(e, x3, y3, z3).color(r, g, b, 255);
        vc.vertex(e, x4, y4, z4).color(r, g, b, 255);

        vc.vertex(e, x4, y4, z4).color(r, g, b, 255);
        vc.vertex(e, x3, y3, z3).color(r, g, b, 255);
        vc.vertex(e, x2, y2, z2).color(r, g, b, 255);
        vc.vertex(e, x1, y1, z1).color(r, g, b, 255);
    }
}
