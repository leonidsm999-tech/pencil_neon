package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.registry.ModComponents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DoodleItemRenderer {
    private static final Map<String, Identifier> TEXTURE_CACHE = new ConcurrentHashMap<>();

    public static void renderDoodleItem(ItemStack stack, ModelTransformationMode mode, boolean leftHanded,
                                        MatrixStack matrices, VertexConsumerProvider consumers, int overlay) {
        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
        if (data == null || data.pixelsBase64().isEmpty()) return;

        Identifier texId = getOrCreateTexture(data.pixelsBase64(), data.quality() >= 8);
        if (texId == null) return;

        matrices.push();
        if (mode == ModelTransformationMode.GUI) {
            matrices.translate(0.0f, 0.0f, 0.0f);
            matrices.scale(0.95f, 0.95f, 0.95f);
        } else if (mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND || mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND) {
            matrices.translate(0.0f, 0.12f, 0.0f);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(leftHanded ? 20f : -20f));
            matrices.scale(0.85f, 0.85f, 0.85f);
        } else if (mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND || mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND) {
            matrices.translate(0.0f, 0.15f, 0.05f);
            matrices.scale(0.65f, 0.65f, 0.65f);
        } else {
            matrices.scale(0.55f, 0.55f, 0.55f);
        }

        // Fullbright unshaded paper cutout quad
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(texId));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(entry, -0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
    }

    private static Identifier getOrCreateTexture(String b64, boolean goldBorder) {
        String key = (goldBorder ? "G:" : "N:") + b64.hashCode();
        return TEXTURE_CACHE.computeIfAbsent(key, k -> {
            try {
                byte[] bytes = Base64.getDecoder().decode(b64);
                BufferedImage src = ImageIO.read(new ByteArrayInputStream(bytes));
                int w = src.getWidth();
                int h = src.getHeight();

                boolean[][] isBlack = new boolean[h][w];
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        isBlack[y][x] = (src.getRGB(x, y) & 0xFF) < 150;
                    }
                }

                // Flood-fill outside background to transparent so inside stays matte paper-white (#EBECE8)
                boolean[][] outside = new boolean[h][w];
                ArrayDeque<int[]> q = new ArrayDeque<>();
                for (int x = 0; x < w; x++) {
                    if (!isBlack[0][x]) { outside[0][x] = true; q.add(new int[]{x, 0}); }
                    if (!isBlack[h - 1][x]) { outside[h - 1][x] = true; q.add(new int[]{x, h - 1}); }
                }
                for (int y = 0; y < h; y++) {
                    if (!isBlack[y][0]) { outside[y][0] = true; q.add(new int[]{0, y}); }
                    if (!isBlack[y][w - 1]) { outside[y][w - 1] = true; q.add(new int[]{w - 1, y}); }
                }
                int[] dx = {1, -1, 0, 0}, dy = {0, 0, 1, -1};
                while (!q.isEmpty()) {
                    int[] cur = q.poll();
                    for (int i = 0; i < 4; i++) {
                        int nx = cur[0] + dx[i], ny = cur[1] + dy[i];
                        if (nx >= 0 && ny >= 0 && nx < w && ny < h && !outside[ny][nx] && !isBlack[ny][nx]) {
                            outside[ny][nx] = true;
                            q.add(new int[]{nx, ny});
                        }
                    }
                }

                NativeImage nativeImg = new NativeImage(w, h, true);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (isBlack[y][x]) {
                            nativeImg.setColor(x, y, 0xFF0A0A0A); // ABGR black
                        } else if (!outside[y][x]) {
                            nativeImg.setColor(x, y, 0xFFE8ECEB); // ABGR off-white paper (#EBECE8)
                        } else if (goldBorder && hasNeighborBlack(isBlack, x, y, w, h)) {
                            nativeImg.setColor(x, y, 0xFF33D7FF); // ABGR gold outline for Masterpiece
                        } else {
                            nativeImg.setColor(x, y, 0x00000000);
                        }
                    }
                }

                NativeImageBackedTexture tex = new NativeImageBackedTexture(nativeImg);
                return MinecraftClient.getInstance().getTextureManager()
                        .registerDynamicTexture(DoodleWorldMod.MOD_ID + "_item_" + Math.abs(k.hashCode()), tex);
            } catch (Exception e) {
                return null;
            }
        });
    }

    private static boolean hasNeighborBlack(boolean[][] b, int x, int y, int w, int h) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int nx = x + dx, ny = y + dy;
                if (nx >= 0 && ny >= 0 && nx < w && ny < h && b[ny][nx]) return true;
            }
        }
        return false;
    }
}
