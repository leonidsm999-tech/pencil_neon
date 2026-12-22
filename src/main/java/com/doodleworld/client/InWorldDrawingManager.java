package com.doodleworld.client;

import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.network.SubmitSketchPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

public class InWorldDrawingManager {
    private static final float PLANE_HALF_SIZE = 1.35f;

    private static boolean active = false;
    private static boolean worldMode = false;
    private static int pencilTier = 1;

    // Anchored 3D drawing plane basis
    private static Vec3d planeOrigin = Vec3d.ZERO;
    private static Vec3d planeNormal = new Vec3d(0, 1, 0);
    private static Vec3d planeRight = new Vec3d(1, 0, 0);
    private static Vec3d planeUp = new Vec3d(0, 0, -1);

    private static final List<List<float[]>> strokes = new ArrayList<>();
    private static List<float[]> currentStroke = null;

    public static boolean isActive() {
        return active;
    }

    public static void clear() {
        active = false;
        strokes.clear();
        currentStroke = null;
    }

    private static ItemStack getHeldPencil(MinecraftClient client) {
        if (client.player == null) return ItemStack.EMPTY;
        ItemStack main = client.player.getMainHandStack();
        if (main.getItem() instanceof MagicPencilItem) return main;
        ItemStack off = client.player.getOffHandStack();
        if (off.getItem() instanceof MagicPencilItem) return off;
        return ItemStack.EMPTY;
    }

    public static void onClientTick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.currentScreen != null) {
            currentStroke = null;
            return;
        }

        ItemStack pencilStack = getHeldPencil(client);
        if (pencilStack.isEmpty()) {
            currentStroke = null;
            return;
        }

        MagicPencilItem pencil = (MagicPencilItem) pencilStack.getItem();
        boolean holdingRmb = client.options.useKey.isPressed() && !client.player.isSneaking();

        if (holdingRmb) {
            if (MagicPencilItem.getInk(pencilStack) <= 0 && !client.player.getAbilities().creativeMode) {
                currentStroke = null;
                return;
            }

            if (!active) {
                anchorPlane(client, MagicPencilItem.isWorldMode(pencilStack), pencil.getTier());
            }

            float[] uv = raycastPlaneUV(client);
            if (uv != null) {
                if (currentStroke == null) {
                    currentStroke = new ArrayList<>();
                    strokes.add(currentStroke);
                }
                if (currentStroke.isEmpty()) {
                    currentStroke.add(uv);
                    client.player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.25f, 1.8f);
                } else {
                    float[] last = currentStroke.get(currentStroke.size() - 1);
                    float dx = uv[0] - last[0];
                    float dy = uv[1] - last[1];
                    if (dx * dx + dy * dy > 0.0005f) {
                        currentStroke.add(uv);
                    }
                }
            }
        } else {
            currentStroke = null;
        }
    }

    private static void anchorPlane(MinecraftClient client, boolean isWorldMode, int tier) {
        active = true;
        worldMode = isWorldMode;
        pencilTier = tier;
        strokes.clear();
        currentStroke = null;

        Vec3d eye = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();

        // Item mode prefers drawing flat on the ground/surface; World mode draws upright in the air
        if (!isWorldMode && client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            Vec3d normal = Vec3d.of(bhr.getSide().getVector()).normalize();
            planeNormal = normal;
            planeOrigin = bhr.getPos().add(normal.multiply(0.03));

            if (Math.abs(normal.y) > 0.9) {
                // Ground or ceiling: align UP with player's horizontal facing
                Vec3d flatLook = new Vec3d(look.x, 0, look.z);
                if (flatLook.lengthSquared() < 0.001) flatLook = new Vec3d(0, 0, 1);
                planeUp = flatLook.normalize();
                planeRight = planeUp.crossProduct(planeNormal).normalize();
            } else {
                // Wall
                planeUp = new Vec3d(0, 1, 0);
                planeRight = planeUp.crossProduct(planeNormal).normalize();
            }
        } else {
            // In the air in front of the player
            double dist = isWorldMode ? 4.0 : 2.8;
            planeOrigin = eye.add(look.multiply(dist));
            planeNormal = look.multiply(-1).normalize();
            Vec3d worldUp = Math.abs(planeNormal.y) > 0.95 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0);
            planeRight = worldUp.crossProduct(planeNormal).normalize();
            planeUp = planeNormal.crossProduct(planeRight).normalize();
        }
    }

    private static float[] raycastPlaneUV(MinecraftClient client) {
        Vec3d eye = client.player.getCameraPosVec(1.0f);
        Vec3d dir = client.player.getRotationVec(1.0f).normalize();

        double denom = dir.dotProduct(planeNormal);
        if (Math.abs(denom) < 1e-4) return null;

        double t = planeOrigin.subtract(eye).dotProduct(planeNormal) / denom;
        if (t < 0.2 || t > 14.0) return null;

        Vec3d hit = eye.add(dir.multiply(t));
        Vec3d rel = hit.subtract(planeOrigin);
        float u = (float) (rel.dotProduct(planeRight) / PLANE_HALF_SIZE);
        float v = (float) (rel.dotProduct(planeUp) / PLANE_HALF_SIZE);

        if (u < -1.0f || u > 1.0f || v < -1.0f || v > 1.0f) return null;
        return new float[]{u, v};
    }

    public static void materialize(MinecraftClient client) {
        if (!active || strokes.isEmpty()) return;

        try {
            int size = 128;
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = img.createGraphics();
            g.setColor(new Color(235, 236, 232));
            g.fillRect(0, 0, size, size);
            g.setColor(new Color(10, 10, 10));
            g.setStroke(new BasicStroke(5.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            for (List<float[]> stroke : strokes) {
                if (stroke.size() == 1) {
                    int x = toPx(stroke.get(0)[0], size);
                    int y = toPx(-stroke.get(0)[1], size);
                    g.fillOval(x - 3, y - 3, 6, 6);
                } else {
                    for (int i = 1; i < stroke.size(); i++) {
                        int x1 = toPx(stroke.get(i - 1)[0], size);
                        int y1 = toPx(-stroke.get(i - 1)[1], size);
                        int x2 = toPx(stroke.get(i)[0], size);
                        int y2 = toPx(-stroke.get(i)[1], size);
                        g.drawLine(x1, y1, x2, y2);
                    }
                }
            }
            g.dispose();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);

            ClientPlayNetworking.send(new SubmitSketchPayload(
                    out.toByteArray(), worldMode, pencilTier,
                    planeOrigin.x, planeOrigin.y, planeOrigin.z
            ));
        } catch (Exception ignored) {
        }

        clear();
    }

    private static int toPx(float norm, int size) {
        int p = Math.round((norm * 0.5f + 0.5f) * (size - 1));
        return Math.max(0, Math.min(size - 1, p));
    }

    public static void onWorldRender(WorldRenderContext ctx) {
        if (!active) return;

        MatrixStack matrices = ctx.matrixStack();
        VertexConsumerProvider consumers = ctx.consumers();
        if (matrices == null || consumers == null) return;

        Vec3d cam = ctx.camera().getPos();
        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry entry = matrices.peek();

        // Draw subtle dashed frame corners so player sees drawing bounds in air/ground
        drawBorderRibbon(vc, entry, -1, -1, 1, -1, 0.015f, 10, 10, 10, 90);
        drawBorderRibbon(vc, entry, 1, -1, 1, 1, 0.015f, 10, 10, 10, 90);
        drawBorderRibbon(vc, entry, 1, 1, -1, 1, 0.015f, 10, 10, 10, 90);
        drawBorderRibbon(vc, entry, -1, 1, -1, -1, 0.015f, 10, 10, 10, 90);

        // Draw thick crude black marker strokes directly in 3D space (double-sided)
        for (List<float[]> stroke : strokes) {
            for (int i = 1; i < stroke.size(); i++) {
                float[] a = stroke.get(i - 1);
                float[] b = stroke.get(i);
                drawBorderRibbon(vc, entry, a[0], a[1], b[0], b[1], 0.045f, 10, 10, 10, 255);
            }
        }

        matrices.pop();
    }

    private static void drawBorderRibbon(VertexConsumer vc, MatrixStack.Entry entry,
                                         float u1, float v1, float u2, float v2,
                                         float halfWidth, int r, int g, int b, int a) {
        Vec3d p1 = uvToWorld(u1, v1);
        Vec3d p2 = uvToWorld(u2, v2);
        Vec3d seg = p2.subtract(p1);
        if (seg.lengthSquared() < 1e-6) return;

        Vec3d perp = seg.crossProduct(planeNormal).normalize().multiply(halfWidth);

        Vec3d q1 = p1.subtract(perp);
        Vec3d q2 = p1.add(perp);
        Vec3d q3 = p2.add(perp);
        Vec3d q4 = p2.subtract(perp);

        // Front face
        putVert(vc, entry, q1, r, g, b, a);
        putVert(vc, entry, q2, r, g, b, a);
        putVert(vc, entry, q3, r, g, b, a);
        putVert(vc, entry, q4, r, g, b, a);
        // Back face (visible from both sides in the air)
        putVert(vc, entry, q4, r, g, b, a);
        putVert(vc, entry, q3, r, g, b, a);
        putVert(vc, entry, q2, r, g, b, a);
        putVert(vc, entry, q1, r, g, b, a);
    }

    private static Vec3d uvToWorld(float u, float v) {
        return planeOrigin
                .add(planeRight.multiply(u * PLANE_HALF_SIZE))
                .add(planeUp.multiply(v * PLANE_HALF_SIZE));
    }

    private static void putVert(VertexConsumer vc, MatrixStack.Entry entry, Vec3d p, int r, int g, int b, int a) {
        vc.vertex(entry, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a);
    }

    public static void onHudRender(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.currentScreen != null) return;
        if (!active && getHeldPencil(client).isEmpty()) return;

        int sw = client.getWindow().getScaledWidth();
        int sh = client.getWindow().getScaledHeight();

        String text = active
                ? "[ПКМ] Рисовать  |  [G] Материализовать!  |  [X] Стереть  |  [K] API"
                : "Карандаш: зажми [ПКМ] чтобы рисовать прямо в мире  |  [Shift+ПКМ] Режим  |  [K] API";

        int tw = client.textRenderer.getWidth(text);
        int x = (sw - tw) / 2;
        int y = sh - 54;
        ctx.fill(x - 6, y - 3, x + tw + 6, y + 11, 0xAA0A0A0A);
        ctx.drawTextWithShadow(client.textRenderer, Text.literal(text), x, y, active ? 0xFFFFEE55 : 0xFFEBECE8);
    }
}
