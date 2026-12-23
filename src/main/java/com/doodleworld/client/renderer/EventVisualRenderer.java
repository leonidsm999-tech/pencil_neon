package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.network.EventVisualPayload;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

public class EventVisualRenderer {
    private static final Identifier ERASER_TEX = Identifier.of(DoodleWorldMod.MOD_ID, "textures/item/eraser_3d.png");
    private static final Identifier PENCIL_TEX = Identifier.of(DoodleWorldMod.MOD_ID, "textures/item/basic_pencil_3d.png");
    private static final Identifier GRID_TEX = Identifier.of(DoodleWorldMod.MOD_ID, "textures/block/doodle_grid_block.png");

    private static int activeKind = EventVisualPayload.NONE;
    private static double vx, vy, vz;
    private static float vProgress = 0f;
    private static float vScale = 1f;
    private static long lastUpdateMs = 0L;

    public static void update(EventVisualPayload payload) {
        activeKind = payload.kind();
        vx = payload.x();
        vy = payload.y();
        vz = payload.z();
        vProgress = payload.progress();
        vScale = payload.scale();
        lastUpdateMs = System.currentTimeMillis();
    }

    public static void onWorldRender(WorldRenderContext ctx) {
        if (activeKind == EventVisualPayload.NONE) return;
        if (System.currentTimeMillis() - lastUpdateMs > 4000L) {
            activeKind = EventVisualPayload.NONE;
            return;
        }

        MatrixStack matrices = ctx.matrixStack();
        VertexConsumerProvider consumers = ctx.consumers();
        if (matrices == null || consumers == null) return;

        Vec3d cam = ctx.camera().getPos();
        matrices.push();
        matrices.translate(vx - cam.x, vy - cam.y, vz - cam.z);

        switch (activeKind) {
            case EventVisualPayload.GIANT_ERASER -> renderGiantEraser(matrices, consumers);
            case EventVisualPayload.GIANT_PENCIL -> renderGiantPencil(matrices, consumers);
            case EventVisualPayload.SCISSORS_BOX -> renderWhiteDottedBox(matrices, consumers, vScale);
            case EventVisualPayload.SHREDDER_LINE -> renderWhiteDottedLine(matrices, consumers, vScale);
            case EventVisualPayload.PAGE_FLIP -> renderPageFlipSheet(matrices, consumers, vProgress, vScale);
        }

        matrices.pop();
    }

    // Giant 3D textured pink-and-blue rubber eraser sweeping back & forth!
    private static void renderGiantEraser(MatrixStack matrices, VertexConsumerProvider consumers) {
        double time = System.currentTimeMillis() * 0.008;
        float rubZ = (float) Math.sin(time * 2.2) * 2.5f;
        float tilt = (float) Math.sin(time * 2.2) * 14.0f;

        matrices.push();
        matrices.translate(0.0, 2.2, rubZ);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(18.0f + tilt));

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ERASER_TEX));
        // Pink half (x: -4..4, y: 0..4, z: -9..2)
        drawTexturedBox(vc, matrices.peek(), -3.5f, 0f, -9.0f, 3.5f, 4.2f, 2.0f, 0.0f, 0.0f, 0.5f, 0.5f);
        // Blue half (z: 2..9)
        drawTexturedBox(vc, matrices.peek(), -3.5f, 0f, 2.0f, 3.5f, 4.2f, 9.0f, 0.5f, 0.0f, 1.0f, 0.5f);
        // Cardboard sleeve in the middle
        drawTexturedBox(vc, matrices.peek(), -3.7f, -0.2f, -2.5f, 3.7f, 4.4f, 4.5f, 0.0f, 0.5f, 1.0f, 1.0f);

        matrices.pop();
    }

    // Giant 3D textured yellow pencil dipping down from the sky!
    private static void renderGiantPencil(MatrixStack matrices, VertexConsumerProvider consumers) {
        double time = System.currentTimeMillis() * 0.01;
        float bobY = (float) Math.abs(Math.sin(time)) * 1.4f;

        matrices.push();
        matrices.translate(0.0, bobY, 0.0);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(22.0f));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-12.0f));

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(PENCIL_TEX));
        MatrixStack.Entry e = matrices.peek();
        // Graphite tip (y: 0..2)
        drawTexturedBox(vc, e, -0.35f, 0.0f, -0.35f, 0.35f, 2.0f, 0.35f, 0.75f, 0.625f, 1.0f, 1.0f);
        // Sharpened cedar wood cone (y: 2..5.5)
        drawTexturedBox(vc, e, -0.95f, 2.0f, -0.95f, 0.95f, 5.5f, 0.95f, 0.75f, 0.0f, 1.0f, 0.6f);
        // Yellow lacquered barrel (y: 5.5..22)
        drawTexturedBox(vc, e, -1.35f, 5.5f, -1.35f, 1.35f, 22.0f, 1.35f, 0.0f, 0.0f, 0.25f, 1.0f);
        // Metal ferrule (y: 22..24)
        drawTexturedBox(vc, e, -1.42f, 22.0f, -1.42f, 1.42f, 24.0f, 1.42f, 0.25f, 0.0f, 0.5f, 1.0f);
        // Pink eraser top (y: 24..26.5)
        drawTexturedBox(vc, e, -1.30f, 24.0f, -1.30f, 1.30f, 26.5f, 1.30f, 0.5f, 0.0f, 0.75f, 1.0f);

        matrices.pop();
    }

    // Crisp WHITE dotted outline box for Scissors!
    private static void renderWhiteDottedBox(MatrixStack matrices, VertexConsumerProvider consumers, float halfSize) {
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry e = matrices.peek();
        float h = halfSize + 0.5f;
        float y = 0.25f;
        float dashLen = 0.65f;
        float step = 1.25f;
        float w = 0.14f;

        for (float t = -h; t < h; t += step) {
            float t2 = Math.min(h, t + dashLen);
            // North & South edges
            putFlatQuad(vc, e, t, y, -h - w, t2, y, -h + w, 250, 250, 250, 255);
            putFlatQuad(vc, e, t, y,  h - w, t2, y,  h + w, 250, 250, 250, 255);
            // West & East edges
            putFlatQuad(vc, e, -h - w, y, t, -h + w, y, t2, 250, 250, 250, 255);
            putFlatQuad(vc, e,  h - w, y, t,  h + w, y, t2, 250, 250, 250, 255);
        }
    }

    // Crisp WHITE dotted cutting line for Shredder!
    private static void renderWhiteDottedLine(MatrixStack matrices, VertexConsumerProvider consumers, float halfLen) {
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry e = matrices.peek();
        float y = 0.25f;
        float w = 0.22f;
        for (float z = -halfLen; z < halfLen; z += 1.3f) {
            float z2 = Math.min(halfLen, z + 0.75f);
            putFlatQuad(vc, e, -w, y, z, w, y, z2, 250, 250, 250, 255);
        }
    }

    // Giant curving white notebook page physically flipping across the world!
    private static void renderPageFlipSheet(MatrixStack matrices, VertexConsumerProvider consumers, float progress, float halfSize) {
        // Flip animation: hinges along X = -halfSize and sweeps 180 degrees over the terrain!
        float angleDeg = progress * 180.0f;
        int strips = 10;
        float fullW = halfSize * 2.0f;

        matrices.push();
        matrices.translate(-halfSize, 1.5f, 0.0f);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angleDeg));

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(GRID_TEX));
        MatrixStack.Entry e = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        for (int i = 0; i < strips; i++) {
            float t0 = (float) i / strips;
            float t1 = (float) (i + 1) / strips;
            float x0 = t0 * fullW;
            float x1 = t1 * fullW;
            // Smooth paper curl arc while flipping
            float curl = (float) Math.sin(progress * Math.PI) * 5.0f;
            float y0 = (float) Math.sin(t0 * Math.PI) * curl;
            float y1 = (float) Math.sin(t1 * Math.PI) * curl;

            // Top face
            vc.vertex(e, x0, y0, -halfSize).color(255, 255, 255, 255).texture(t0 * 8f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 1, 0);
            vc.vertex(e, x1, y1, -halfSize).color(255, 255, 255, 255).texture(t1 * 8f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 1, 0);
            vc.vertex(e, x1, y1,  halfSize).color(255, 255, 255, 255).texture(t1 * 8f, 8f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 1, 0);
            vc.vertex(e, x0, y0,  halfSize).color(255, 255, 255, 255).texture(t0 * 8f, 8f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 1, 0);
            // Bottom face
            vc.vertex(e, x0, y0,  halfSize).color(240, 240, 236, 255).texture(t0 * 8f, 8f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, -1, 0);
            vc.vertex(e, x1, y1,  halfSize).color(240, 240, 236, 255).texture(t1 * 8f, 8f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, -1, 0);
            vc.vertex(e, x1, y1, -halfSize).color(240, 240, 236, 255).texture(t1 * 8f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, -1, 0);
            vc.vertex(e, x0, y0, -halfSize).color(240, 240, 236, 255).texture(t0 * 8f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, -1, 0);
        }

        matrices.pop();
    }

    private static void putFlatQuad(VertexConsumer vc, MatrixStack.Entry e,
                                    float x1, float y, float z1, float x2, float y2, float z2,
                                    int r, int g, int b, int a) {
        vc.vertex(e, x1, y, z1).color(r, g, b, a);
        vc.vertex(e, x2, y, z1).color(r, g, b, a);
        vc.vertex(e, x2, y2, z2).color(r, g, b, a);
        vc.vertex(e, x1, y2, z2).color(r, g, b, a);

        vc.vertex(e, x1, y2, z2).color(r, g, b, a);
        vc.vertex(e, x2, y2, z2).color(r, g, b, a);
        vc.vertex(e, x2, y, z1).color(r, g, b, a);
        vc.vertex(e, x1, y, z1).color(r, g, b, a);
    }

    private static void drawTexturedBox(VertexConsumer vc, MatrixStack.Entry e,
                                        float x1, float y1, float z1, float x2, float y2, float z2,
                                        float u1, float v1, float u2, float v2) {
        int fb = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int ov = OverlayTexture.DEFAULT_UV;
        // Front (z2)
        quad(vc, e, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, u1, v1, u2, v2, 0, 0, 1, fb, ov);
        // Back (z1)
        quad(vc, e, x2, y1, z1, x1, y1, z1, x1, y2, z1, x2, y2, z1, u1, v1, u2, v2, 0, 0, -1, fb, ov);
        // Left (x1)
        quad(vc, e, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, u1, v1, u2, v2, -1, 0, 0, fb, ov);
        // Right (x2)
        quad(vc, e, x2, y1, z2, x2, y1, z1, x2, y2, z1, x2, y2, z2, u1, v1, u2, v2, 1, 0, 0, fb, ov);
        // Top (y2)
        quad(vc, e, x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1, u1, v1, u2, v2, 0, 1, 0, fb, ov);
        // Bottom (y1)
        quad(vc, e, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, u1, v1, u2, v2, 0, -1, 0, fb, ov);
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry e,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float u1, float v1, float u2, float v2,
                             float nx, float ny, float nz, int light, int ov) {
        vc.vertex(e, x1, y1, z1).color(255, 255, 255, 255).texture(u1, v2).overlay(ov).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x2, y2, z2).color(255, 255, 255, 255).texture(u2, v2).overlay(ov).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x3, y3, z3).color(255, 255, 255, 255).texture(u2, v1).overlay(ov).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x4, y4, z4).color(255, 255, 255, 255).texture(u1, v1).overlay(ov).light(light).normal(e, nx, ny, nz);
    }
}
