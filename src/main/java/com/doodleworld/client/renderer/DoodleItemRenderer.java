package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.registry.ModComponents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DoodleItemRenderer {
    private static final Map<String, Identifier> TEXTURE_CACHE = new ConcurrentHashMap<>();

    // Visual accent modes for dynamic drawn items
    private record AccentStyle(String tag, int abgrColor, boolean topRegion) {}

    public static void renderDoodleItem(ItemStack stack, ModelTransformationMode mode, boolean leftHanded,
                                        MatrixStack matrices, VertexConsumerProvider consumers,
                                        int overlay, BakedModel model) {
        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
        if (data == null || data.pixelsBase64().isEmpty()) return;

        AccentStyle accent = detectAccent(stack);
        Identifier texId = getOrCreateTexture(data.pixelsBase64(), data.quality() >= 8, accent);
        if (texId == null) return;

        matrices.push();
        // Apply the underlying vanilla item's authentic display transformation:
        // Swords, pickaxes, axes, shovels, hoes, bows automatically get handheld tool poses!
        if (model != null) {
            model.getTransformation().getTransformation(mode).apply(leftHanded, matrices);
        }

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(texId));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(entry, -0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
    }

    private static AccentStyle detectAccent(ItemStack stack) {
        Item item = stack.getItem();
        // Water-filled containers -> sketchy blue fill (ABGR: 0xFFFF9E3B)
        if (item == Items.WATER_BUCKET || item == Items.AXOLOTL_BUCKET || item == Items.COD_BUCKET
                || item == Items.SALMON_BUCKET || item == Items.TROPICAL_FISH_BUCKET
                || item == Items.PUFFERFISH_BUCKET || item == Items.TADPOLE_BUCKET
                || item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            return new AccentStyle("WATER", 0xFFFF9E3B, false);
        }
        // Lava bucket -> sketchy orange-red fill (ABGR: 0xFF2255FF)
        if (item == Items.LAVA_BUCKET) {
            return new AccentStyle("LAVA", 0xFF2255FF, false);
        }
        // Milk / Powder Snow bucket -> frosty bright white-blue fill (ABGR: 0xFFFFF4E6)
        if (item == Items.MILK_BUCKET || item == Items.POWDER_SNOW_BUCKET) {
            return new AccentStyle("MILK", 0xFFFFF4E6, false);
        }
        // Honey bottle -> warm amber fill (ABGR: 0xFF28B8FF)
        if (item == Items.HONEY_BOTTLE) {
            return new AccentStyle("HONEY", 0xFF28B8FF, false);
        }
        // Torches / Campfire -> top flame accent
        if (item == Items.TORCH || item == Items.CAMPFIRE) {
            return new AccentStyle("FLAME", 0xFF289EFF, true);
        }
        if (item == Items.SOUL_TORCH || item == Items.SOUL_CAMPFIRE) {
            return new AccentStyle("SOUL", 0xFFFFEA45, true);
        }
        return null;
    }

    private static Identifier getOrCreateTexture(String b64, boolean goldBorder, AccentStyle accent) {
        String accentTag = accent != null ? accent.tag() : "PLAIN";
        String key = (goldBorder ? "G:" : "N:") + accentTag + ":" + b64.hashCode();
        return TEXTURE_CACHE.computeIfAbsent(key, k -> {
            try {
                byte[] bytes = Base64.getDecoder().decode(b64);
                BufferedImage src = ImageIO.read(new ByteArrayInputStream(bytes));
                int w = src.getWidth();
                int h = src.getHeight();

                boolean[][] isBlack = new boolean[h][w];
                int minY = h, maxY = 0;
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        boolean blk = (src.getRGB(x, y) & 0xFF) < 150;
                        isBlack[y][x] = blk;
                        if (blk) {
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }
                if (minY > maxY) {
                    minY = 0;
                    maxY = h - 1;
                }

                // Flood-fill outside background to transparent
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

                // Also detect open-top U-shaped cavity (e.g. hand-drawn bucket without lid)
                boolean[][] inCavity = new boolean[h][w];
                if (accent != null && !accent.topRegion()) {
                    for (int y = 0; y < h; y++) {
                        int leftWall = -1, rightWall = -1;
                        for (int x = 0; x < w; x++) {
                            if (isBlack[y][x]) {
                                if (leftWall == -1) leftWall = x;
                                rightWall = x;
                            }
                        }
                        if (leftWall >= 0 && rightWall > leftWall + 1) {
                            for (int x = leftWall + 1; x < rightWall; x++) {
                                if (!isBlack[y][x] && hasBlackBelow(isBlack, x, y, h)) {
                                    inCavity[y][x] = true;
                                }
                            }
                        }
                    }
                }

                int spanY = Math.max(1, maxY - minY);
                int liquidStartY = minY + (int) (spanY * 0.30f); // Lower 70% fills with liquid
                int flameEndY = minY + (int) (spanY * 0.38f);    // Upper 38% glows for torch

                NativeImage nativeImg = new NativeImage(w, h, true);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (isBlack[y][x]) {
                            nativeImg.setColor(x, y, 0xFF0A0A0A); // ABGR black marker
                        } else if (!outside[y][x] || inCavity[y][x]) {
                            int fill = 0xFFE8ECEB; // Matte paper-white (#EBECE8)
                            if (accent != null) {
                                if (accent.topRegion() && y <= flameEndY) {
                                    fill = accent.abgrColor();
                                } else if (!accent.topRegion() && y >= liquidStartY) {
                                    fill = accent.abgrColor();
                                }
                            }
                            nativeImg.setColor(x, y, fill);
                        } else if (goldBorder && hasNeighborBlack(isBlack, x, y, w, h)) {
                            nativeImg.setColor(x, y, 0xFF33D7FF); // Gold Masterpiece outline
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

    private static boolean hasBlackBelow(boolean[][] b, int x, int startY, int h) {
        for (int y = startY + 1; y < h; y++) {
            if (b[y][x]) return true;
        }
        return false;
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
