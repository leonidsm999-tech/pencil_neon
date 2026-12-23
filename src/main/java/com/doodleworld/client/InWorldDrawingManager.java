package com.doodleworld.client;

import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.network.CombatGesturePayload;
import com.doodleworld.network.SubmitSketchPayload;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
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
    private static final float PLANE_HALF_SIZE = 12.0f; // 24x24 invisible drawing space
    private static double drawDistance = 4.5;           // Adjustable via Shift + Mouse Scroll (1.5 .. 16.0)
    private static long lastDistChangeMs = 0L;

    private static boolean active = false;
    private static boolean processing = false;
    private static long processingStartMs = 0L;
    private static boolean worldMode = false;
    private static boolean combatMode = false;
    private static long lastCombatStrokeReleaseMs = 0L;
    private static int combatTargetEntityId = -1;

    private record LightningFx(Vec3d a, Vec3d b, long expireMs) {}
    private static final List<LightningFx> LIGHTNING_FX = new ArrayList<>();

    public static void addLightningFx(Vec3d a, Vec3d b) {
        LIGHTNING_FX.add(new LightningFx(a, b, System.currentTimeMillis() + 550L));
    }
    private static int pencilTier = 1;
    private static int anchoredFaceOrdinal = -1;
    private static boolean anchoredLookingDown = false;
    private static boolean waitForRmbRelease = false;

    private static Vec3d planeOrigin = Vec3d.ZERO;
    private static Vec3d planeNormal = new Vec3d(0, 1, 0);
    private static Vec3d planeRight = new Vec3d(1, 0, 0);
    private static Vec3d planeUp = new Vec3d(0, 0, -1);

    private static final List<List<float[]>> strokes = new ArrayList<>();
    private static List<float[]> currentStroke = null;

    public static boolean isActive() {
        return active && !strokes.isEmpty();
    }

    public static boolean handleMouseScroll(MinecraftClient client, double vertical) {
        if (client.player == null) return false;
        ItemStack pencilStack = getHeldPencil(client);
        if (pencilStack.isEmpty()) return false;

        // Adjust distance with Shift + Scroll OR Scroll while holding RMB
        boolean wantsAdjust = client.player.isSneaking() || client.options.useKey.isPressed();
        if (!wantsAdjust) return false;

        double delta = vertical > 0 ? 0.5 : -0.5;
        drawDistance = Math.max(1.5, Math.min(16.0, Math.round((drawDistance + delta) * 2.0) / 2.0));
        lastDistChangeMs = System.currentTimeMillis();

        // If already drawing in air, shift the plane smoothly to the new distance!
        if (active && !processing && worldMode) {
            Vec3d eye = client.player.getCameraPosVec(1.0f);
            Vec3d look = client.player.getRotationVec(1.0f).normalize();
            planeOrigin = eye.add(look.multiply(drawDistance));
        }

        client.player.sendMessage(Text.literal(String.format("Дистанция рисования: %.1f бл.", drawDistance))
                .formatted(Formatting.AQUA), true);
        return true;
    }

    public static void clear() {
        active = false;
        processing = false;
        strokes.clear();
        currentStroke = null;
    }

    public static void onProcessingFinished() {
        if (processing) {
            clear();
        }
    }

    public static void clear(MinecraftClient client) {
        boolean hadSketch = active || !strokes.isEmpty();
        clear();
        if (client != null) {
            if (client.options.useKey.isPressed()) {
                waitForRmbRelease = true;
            }
            if (hadSketch && client.player != null) {
                client.player.playSound(SoundEvents.BLOCK_WOOL_BREAK, 0.7f, 1.4f);
                client.player.sendMessage(Text.literal("Набросок стёрт").formatted(Formatting.GRAY), true);
            }
        }
    }

    private static ItemStack getHeldPencil(MinecraftClient client) {
        if (client.player == null) return ItemStack.EMPTY;
        ItemStack main = client.player.getMainHandStack();
        if (main.getItem() instanceof MagicPencilItem) return main;
        ItemStack off = client.player.getOffHandStack();
        if (off.getItem() instanceof MagicPencilItem) return off;
        return ItemStack.EMPTY;
    }

    private static void sampleStroke(MinecraftClient client, float tickDelta) {
        if (processing) {
            if (System.currentTimeMillis() - processingStartMs > 20000L) {
                clear();
            }
            return;
        }
        if (client.player == null || client.world == null || client.currentScreen != null) {
            currentStroke = null;
            return;
        }

        boolean holdingRmb = client.options.useKey.isPressed();
        if (!holdingRmb) {
            waitForRmbRelease = false;
            if (currentStroke != null) {
                currentStroke = null;
                if (combatMode && active && !strokes.isEmpty()) {
                    lastCombatStrokeReleaseMs = System.currentTimeMillis();
                    tryTriggerCombatGesture(client, false);
                }
            } else if (combatMode && active && !strokes.isEmpty() && lastCombatStrokeReleaseMs > 0L
                    && System.currentTimeMillis() - lastCombatStrokeReleaseMs > 1250L) {
                tryTriggerCombatGesture(client, true);
            }
            return;
        }
        if (waitForRmbRelease) {
            return;
        }

        ItemStack pencilStack = getHeldPencil(client);
        if (pencilStack.isEmpty()) {
            currentStroke = null;
            return;
        }

        MagicPencilItem pencil = (MagicPencilItem) pencilStack.getItem();
        if (MagicPencilItem.getInk(pencilStack) <= 0 && !client.player.getAbilities().creativeMode) {
            currentStroke = null;
            return;
        }

        if (!active) {
            anchorPlane(client, MagicPencilItem.getMode(pencilStack), pencil.getTier(), tickDelta);
        }

        float[] uv = raycastPlaneUV(client, tickDelta);
        if (uv != null) {
            if (currentStroke == null) {
                currentStroke = new ArrayList<>();
                strokes.add(currentStroke);
            }
            if (currentStroke.isEmpty()) {
                currentStroke.add(uv);
                client.player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.2f, 1.85f);
            } else {
                float[] last = currentStroke.get(currentStroke.size() - 1);
                float dx = uv[0] - last[0];
                float dy = uv[1] - last[1];
                if (dx * dx + dy * dy > 0.000012f) {
                    currentStroke.add(uv);
                }
            }
        }
    }

    private static void anchorPlane(MinecraftClient client, int mode, int tier, float tickDelta) {
        boolean isWorldMode = (mode == MagicPencilItem.MODE_WORLD);
        boolean isCombat = (mode == MagicPencilItem.MODE_COMBAT);
        active = true;
        processing = false;
        worldMode = isWorldMode;
        combatMode = isCombat;
        pencilTier = tier;
        lastCombatStrokeReleaseMs = 0L;
        combatTargetEntityId = -1;
        strokes.clear();
        currentStroke = null;

        if (isCombat && client.player != null) {
            Vec3d eye = client.player.getCameraPosVec(tickDelta);
            Vec3d look = client.player.getRotationVec(tickDelta).normalize();
            Box box = client.player.getBoundingBox().stretch(look.multiply(14.0)).expand(1.2);
            EntityHitResult ehr = ProjectileUtil.raycast(client.player, eye, eye.add(look.multiply(14.0)), box,
                    e -> e instanceof LivingEntity && e != client.player && e.isAlive(), 196.0);
            if (ehr != null) combatTargetEntityId = ehr.getEntity().getId();
            planeOrigin = eye.add(look.multiply(2.8));
            planeNormal = look.multiply(-1).normalize();
            Vec3d worldUp = Math.abs(planeNormal.y) > 0.95 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0);
            planeRight = worldUp.crossProduct(planeNormal).normalize();
            planeUp = planeNormal.crossProduct(planeRight).normalize();
            return;
        }

        Vec3d eye = client.player.getCameraPosVec(tickDelta);
        Vec3d look = client.player.getRotationVec(tickDelta).normalize();

        // If looking down at the ground (pitch > 40 deg) even in World mode -> anchor flat at feet/ground so bridges can be drawn right under your feet!
        boolean lookingDown = client.player.getPitch() > 38.0f;
        anchoredLookingDown = lookingDown;
        anchoredFaceOrdinal = -1;

        if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK && (!isWorldMode || lookingDown || eye.distanceTo(bhr.getPos()) <= 5.5)) {
            anchoredFaceOrdinal = bhr.getSide().getId();
            Vec3d normal = Vec3d.of(bhr.getSide().getVector()).normalize();
            planeNormal = normal;
            planeOrigin = bhr.getPos().add(normal.multiply(0.025));

            if (Math.abs(normal.y) > 0.9) {
                Vec3d flatLook = new Vec3d(look.x, 0, look.z);
                if (flatLook.lengthSquared() < 0.001) flatLook = new Vec3d(0, 0, 1);
                planeUp = flatLook.normalize();
                planeRight = planeUp.crossProduct(planeNormal).normalize();
            } else {
                planeUp = new Vec3d(0, 1, 0);
                planeRight = planeUp.crossProduct(planeNormal).normalize();
            }
        } else if (lookingDown && isWorldMode) {
            // Looking down over a chasm/void: anchor horizontal plane right under player's feet!
            planeNormal = new Vec3d(0, 1, 0);
            anchoredFaceOrdinal = net.minecraft.util.math.Direction.UP.getId();
            planeOrigin = new Vec3d(client.player.getX(), client.player.getY() + 0.03, client.player.getZ());
            Vec3d flatLook = new Vec3d(look.x, 0, look.z);
            if (flatLook.lengthSquared() < 0.001) flatLook = new Vec3d(0, 0, 1);
            planeUp = flatLook.normalize();
            planeRight = planeUp.crossProduct(planeNormal).normalize();
        } else {
            double dist = isWorldMode ? drawDistance : Math.min(drawDistance, 4.5);
            planeOrigin = eye.add(look.multiply(dist));
            planeNormal = look.multiply(-1).normalize();
            Vec3d worldUp = Math.abs(planeNormal.y) > 0.95 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0);
            planeRight = worldUp.crossProduct(planeNormal).normalize();
            planeUp = planeNormal.crossProduct(planeRight).normalize();
        }
    }

    private static float[] raycastPlaneUV(MinecraftClient client, float tickDelta) {
        Vec3d eye = client.player.getCameraPosVec(tickDelta);
        Vec3d dir = client.player.getRotationVec(tickDelta).normalize();

        double denom = dir.dotProduct(planeNormal);
        if (Math.abs(denom) < 1e-4) return null;

        double t = planeOrigin.subtract(eye).dotProduct(planeNormal) / denom;
        if (t < 0.2 || t > 48.0) return null;

        Vec3d hit = eye.add(dir.multiply(t));
        Vec3d rel = hit.subtract(planeOrigin);
        float u = (float) (rel.dotProduct(planeRight) / PLANE_HALF_SIZE);
        float v = (float) (rel.dotProduct(planeUp) / PLANE_HALF_SIZE);

        if (u < -1.0f || u > 1.0f || v < -1.0f || v > 1.0f) return null;
        return new float[]{u, v};
    }

    public static void materialize(MinecraftClient client) {
        if (!active || processing || strokes.isEmpty()) return;

        try {
            float minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE;
            float minV = Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
            int totalPts = 0;
            for (List<float[]> stroke : strokes) {
                for (float[] pt : stroke) {
                    if (pt[0] < minU) minU = pt[0];
                    if (pt[0] > maxU) maxU = pt[0];
                    if (pt[1] < minV) minV = pt[1];
                    if (pt[1] > maxV) maxV = pt[1];
                    totalPts++;
                }
            }
            if (totalPts < 2) {
                clear();
                return;
            }

            float centerU = (minU + maxU) * 0.5f;
            float centerV = (minV + maxV) * 0.5f;
            float span = Math.max(0.02f, Math.max(maxU - minU, maxV - minV));
            float paddedSpan = span * 1.28f;

            int size = 128;
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(235, 236, 232));
            g.fillRect(0, 0, size, size);
            g.setColor(new Color(10, 10, 10));
            g.setStroke(new BasicStroke(4.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            for (List<float[]> stroke : strokes) {
                if (stroke.size() == 1) {
                    int x = mapCoord(stroke.get(0)[0], centerU, paddedSpan, size, false);
                    int y = mapCoord(stroke.get(0)[1], centerV, paddedSpan, size, true);
                    g.fillOval(x - 2, y - 2, 4, 4);
                } else {
                    for (int i = 1; i < stroke.size(); i++) {
                        int x1 = mapCoord(stroke.get(i - 1)[0], centerU, paddedSpan, size, false);
                        int y1 = mapCoord(stroke.get(i - 1)[1], centerV, paddedSpan, size, true);
                        int x2 = mapCoord(stroke.get(i)[0], centerU, paddedSpan, size, false);
                        int y2 = mapCoord(stroke.get(i)[1], centerV, paddedSpan, size, true);
                        g.drawLine(x1, y1, x2, y2);
                    }
                }
            }
            g.dispose();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);

            Vec3d spawnCenter = uvToWorld(centerU, centerV);
            processing = true;
            processingStartMs = System.currentTimeMillis();
            currentStroke = null;
            if (client.player != null) {
                client.player.sendMessage(Text.literal("Оживляем рисунок...").formatted(Formatting.GRAY), true);
            }

            float drawnBlocksSpan = span * PLANE_HALF_SIZE;
            ClientPlayNetworking.send(new SubmitSketchPayload(
                    out.toByteArray(), worldMode, pencilTier,
                    spawnCenter.x, spawnCenter.y, spawnCenter.z,
                    anchoredFaceOrdinal, anchoredLookingDown, drawnBlocksSpan
            ));
        } catch (Exception ignored) {
            clear();
        }
    }


    private static void tryTriggerCombatGesture(MinecraftClient client, boolean timedOut) {
        if (strokes.isEmpty()) return;

        // 1) Two strokes -> Cross (X) immediately!
        if (strokes.size() >= 2) {
            sendCombatGesture(CombatGesturePayload.GESTURE_CROSS);
            clear();
            return;
        }

        List<float[]> s = strokes.get(0);
        if (s.size() < 3) {
            if (timedOut) clear();
            return;
        }

        float minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE;
        float minV = Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
        float pathLen = 0f;
        for (int i = 0; i < s.size(); i++) {
            float[] p = s.get(i);
            if (p[0] < minU) minU = p[0];
            if (p[0] > maxU) maxU = p[0];
            if (p[1] < minV) minV = p[1];
            if (p[1] > maxV) maxV = p[1];
            if (i > 0) {
                pathLen += (float) Math.hypot(p[0] - s.get(i - 1)[0], p[1] - s.get(i - 1)[1]);
            }
        }
        float w = Math.max(0.001f, maxU - minU);
        float h = Math.max(0.001f, maxV - minV);
        float[] first = s.get(0);
        float[] last = s.get(s.size() - 1);
        float endDist = (float) Math.hypot(last[0] - first[0], last[1] - first[1]);
        float diag = (float) Math.hypot(w, h);

        int xTurns = 0, yTurns = 0;
        int prevDx = 0, prevDy = 0;
        for (int i = 2; i < s.size(); i += 2) {
            float dx = s.get(i)[0] - s.get(i - 2)[0];
            float dy = s.get(i)[1] - s.get(i - 2)[1];
            int sx = Math.abs(dx) > 0.008f ? (dx > 0 ? 1 : -1) : 0;
            int sy = Math.abs(dy) > 0.008f ? (dy > 0 ? 1 : -1) : 0;
            if (sx != 0 && prevDx != 0 && sx != prevDx) xTurns++;
            if (sy != 0 && prevDy != 0 && sy != prevDy) yTurns++;
            if (sx != 0) prevDx = sx;
            if (sy != 0) prevDy = sy;
        }

        // 2) Closed loop -> Circle (Paper Cage)
        if (endDist < diag * 0.42f && pathLen > diag * 2.1f) {
            sendCombatGesture(CombatGesturePayload.GESTURE_CIRCLE);
            clear();
            return;
        }

        // 3) Single-stroke Cross (X drawn in one continuous self-intersecting / figure-8 / hourglass motion!)
        if (hasSelfIntersection(s) || (xTurns >= 1 && yTurns >= 2 && endDist > diag * 0.35f)) {
            sendCombatGesture(CombatGesturePayload.GESTURE_CROSS);
            clear();
            return;
        }

        // 4) V-shape / check mark -> Spring Bounce!
        if (yTurns == 1 && xTurns == 0 && h > w * 0.35f) {
            sendCombatGesture(CombatGesturePayload.GESTURE_SPRING);
            clear();
            return;
        }

        // 5) Flat horizontal line -> Thin Paper Shield Wall!
        if (w > h * 2.4f && yTurns == 0) {
            sendCombatGesture(CombatGesturePayload.GESTURE_WALL);
            clear();
            return;
        }

        // Single diagonal/vertical line: wait up to 1.25s for the 2nd stroke of Cross (X)!
        if (!timedOut) {
            return;
        }
        // If timed out: looking down -> Spring, otherwise just clear cleanly (never unwanted wall!)
        if (client.player != null && client.player.getPitch() > 38.0f) {
            sendCombatGesture(CombatGesturePayload.GESTURE_SPRING);
        }
        clear();
    }

    private static boolean hasSelfIntersection(List<float[]> s) {
        int n = s.size();
        if (n < 6) return false;
        // Sample every 2nd point for fast intersection test
        for (int i = 0; i < n - 4; i += 2) {
            float[] a = s.get(i), b = s.get(i + 2);
            for (int j = i + 4; j < n - 2; j += 2) {
                float[] c = s.get(j), d = s.get(j + 2);
                if (segmentsIntersect(a[0], a[1], b[0], b[1], c[0], c[1], d[0], d[1])) return true;
            }
        }
        return false;
    }

    private static boolean segmentsIntersect(float ax, float ay, float bx, float by,
                                             float cx, float cy, float dx, float dy) {
        float d1 = cross2D(cx, cy, dx, dy, ax, ay);
        float d2 = cross2D(cx, cy, dx, dy, bx, by);
        float d3 = cross2D(ax, ay, bx, by, cx, cy);
        float d4 = cross2D(ax, ay, bx, by, dx, dy);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private static float cross2D(float ax, float ay, float bx, float by, float px, float py) {
        return (bx - ax) * (py - ay) - (by - ay) * (px - ax);
    }

    private static void sendCombatGesture(int gestureId) {
        float sumU = 0f, sumV = 0f;
        int n = 0;
        for (List<float[]> st : strokes) {
            for (float[] p : st) { sumU += p[0]; sumV += p[1]; n++; }
        }
        Vec3d center = n > 0 ? uvToWorld(sumU / n, sumV / n) : planeOrigin;
        ClientPlayNetworking.send(new CombatGesturePayload(gestureId, center.x, center.y, center.z, combatTargetEntityId));
    }

    private static void renderLightningBolts(WorldRenderContext ctx, Vec3d cam) {
        if (LIGHTNING_FX.isEmpty()) return;
        long now = System.currentTimeMillis();
        LIGHTNING_FX.removeIf(fx -> now > fx.expireMs());
        if (LIGHTNING_FX.isEmpty()) return;

        MatrixStack matrices = ctx.matrixStack();
        VertexConsumerProvider consumers = ctx.consumers();
        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry e = matrices.peek();

        for (LightningFx fx : LIGHTNING_FX) {
            Vec3d diff = fx.b().subtract(fx.a());
            int segs = 10;
            Vec3d prev = fx.a();
            for (int i = 1; i <= segs; i++) {
                double t = (double) i / segs;
                Vec3d cur = fx.a().add(diff.multiply(t));
                if (i < segs) {
                    double zig = ((i % 2 == 0) ? 0.35 : -0.35);
                    cur = cur.add(0, zig, zig * 0.5);
                }
                Vec3d up = new Vec3d(0, 0.09, 0);
                // Crisp black-and-white ink lightning ribbon
                vc.vertex(e, (float) prev.x, (float) (prev.y - up.y), (float) prev.z).color(15, 15, 15, 255);
                vc.vertex(e, (float) prev.x, (float) (prev.y + up.y), (float) prev.z).color(240, 240, 235, 255);
                vc.vertex(e, (float) cur.x,  (float) (cur.y + up.y),  (float) cur.z).color(240, 240, 235, 255);
                vc.vertex(e, (float) cur.x,  (float) (cur.y - up.y),  (float) cur.z).color(15, 15, 15, 255);
                prev = cur;
            }
        }
        matrices.pop();
    }

    private static int mapCoord(float val, float center, float span, int size, boolean invert) {
        float norm = (val - center) / span;
        if (invert) norm = -norm;
        int p = Math.round((norm + 0.5f) * (size - 1));
        return Math.max(2, Math.min(size - 3, p));
    }

    public static void onWorldRender(WorldRenderContext ctx) {
        MinecraftClient client = MinecraftClient.getInstance();
        float tickDelta = ctx.tickCounter().getTickDelta(false);
        sampleStroke(client, tickDelta);

        MatrixStack matrices = ctx.matrixStack();
        VertexConsumerProvider consumers = ctx.consumers();
        if (matrices == null || consumers == null) return;

        Vec3d cam = ctx.camera().getPos();

        // Show subtle depth-preview marker for 2 seconds after scrolling distance (when not actively drawing)
        if (!active && client.player != null && !getHeldPencil(client).isEmpty()
                && (System.currentTimeMillis() - lastDistChangeMs < 2000L || client.player.isSneaking())) {
            Vec3d eye = client.player.getCameraPosVec(tickDelta);
            Vec3d look = client.player.getRotationVec(tickDelta).normalize();
            Vec3d previewPos = eye.add(look.multiply(drawDistance));
            Vec3d right = new Vec3d(0, 1, 0).crossProduct(look);
            if (right.lengthSquared() < 1e-4) right = new Vec3d(1, 0, 0);
            else right = right.normalize();
            Vec3d up = look.crossProduct(right).normalize();

            matrices.push();
            matrices.translate(-cam.x, -cam.y, -cam.z);
            VertexConsumer pvc = consumers.getBuffer(RenderLayer.getDebugQuads());
            MatrixStack.Entry pe = matrices.peek();
            float r = (float) Math.max(0.03, drawDistance * 0.012);
            Vec3d c1 = previewPos.subtract(right.multiply(r)).subtract(up.multiply(r));
            Vec3d c2 = previewPos.add(right.multiply(r)).subtract(up.multiply(r));
            Vec3d c3 = previewPos.add(right.multiply(r)).add(up.multiply(r));
            Vec3d c4 = previewPos.subtract(right.multiply(r)).add(up.multiply(r));
            pvc.vertex(pe, (float) c1.x, (float) c1.y, (float) c1.z).color(20, 20, 20, 190);
            pvc.vertex(pe, (float) c2.x, (float) c2.y, (float) c2.z).color(20, 20, 20, 190);
            pvc.vertex(pe, (float) c3.x, (float) c3.y, (float) c3.z).color(20, 20, 20, 190);
            pvc.vertex(pe, (float) c4.x, (float) c4.y, (float) c4.z).color(20, 20, 20, 190);
            matrices.pop();
        }

        renderLightningBolts(ctx, cam);
        if (!active || strokes.isEmpty()) return;

        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry entry = matrices.peek();

        double distToPlane = cam.distanceTo(planeOrigin);
        float halfWidth = (float) Math.max(0.011, Math.min(0.032, distToPlane * 0.0035));

        int shade = 12;
        if (processing) {
            double pulse = 0.5 + 0.5 * Math.sin((System.currentTimeMillis() - processingStartMs) * 0.012);
            shade = (int) (12 + pulse * 120);
        }

        for (List<float[]> stroke : strokes) {
            int n = stroke.size();
            if (n < 2) continue;

            Vec3d[] pts = new Vec3d[n];
            for (int i = 0; i < n; i++) {
                pts[i] = uvToWorld(stroke.get(i)[0], stroke.get(i)[1]);
            }

            Vec3d[] leftPts = new Vec3d[n];
            Vec3d[] rightPts = new Vec3d[n];
            for (int i = 0; i < n; i++) {
                Vec3d tangent;
                if (i == 0) {
                    tangent = pts[1].subtract(pts[0]);
                } else if (i == n - 1) {
                    tangent = pts[n - 1].subtract(pts[n - 2]);
                } else {
                    Vec3d d1 = pts[i].subtract(pts[i - 1]);
                    Vec3d d2 = pts[i + 1].subtract(pts[i]);
                    if (d1.lengthSquared() > 1e-8) d1 = d1.normalize();
                    if (d2.lengthSquared() > 1e-8) d2 = d2.normalize();
                    tangent = d1.add(d2);
                }
                if (tangent.lengthSquared() < 1e-8) {
                    tangent = planeRight;
                } else {
                    tangent = tangent.normalize();
                }
                Vec3d perp = tangent.crossProduct(planeNormal);
                if (perp.lengthSquared() < 1e-8) perp = planeUp;
                else perp = perp.normalize();

                Vec3d offset = perp.multiply(halfWidth);
                leftPts[i] = pts[i].subtract(offset);
                rightPts[i] = pts[i].add(offset);
            }

            for (int i = 0; i < n - 1; i++) {
                Vec3d aL = leftPts[i];
                Vec3d aR = rightPts[i];
                Vec3d bR = rightPts[i + 1];
                Vec3d bL = leftPts[i + 1];

                putVert(vc, entry, aL, shade);
                putVert(vc, entry, aR, shade);
                putVert(vc, entry, bR, shade);
                putVert(vc, entry, bL, shade);

                putVert(vc, entry, bL, shade);
                putVert(vc, entry, bR, shade);
                putVert(vc, entry, aR, shade);
                putVert(vc, entry, aL, shade);
            }
        }

        matrices.pop();
    }

    private static Vec3d uvToWorld(float u, float v) {
        return planeOrigin
                .add(planeRight.multiply(u * PLANE_HALF_SIZE))
                .add(planeUp.multiply(v * PLANE_HALF_SIZE));
    }

    private static void putVert(VertexConsumer vc, MatrixStack.Entry entry, Vec3d p, int s) {
        vc.vertex(entry, (float) p.x, (float) p.y, (float) p.z).color(s, s, s, 255);
    }
}
