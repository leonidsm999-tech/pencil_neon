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
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.item.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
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

    private enum FillRegion { TOP_OVAL, LOWER_BODY, TOP_FLAME, FURNACE_FIRE }
    private record AccentStyle(String tag, int abgrColor, FillRegion region) {}

    public static void renderDoodleItem(ItemStack stack, ModelTransformationMode mode, boolean leftHanded,
                                        MatrixStack matrices, VertexConsumerProvider consumers,
                                        int overlay, BakedModel model) {
        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
        if (data == null || data.pixelsBase64().isEmpty()) return;

        var client = MinecraftClient.getInstance();
        var player = client.player;
        boolean inWater = player != null && (player.isSubmergedInWater() || player.isTouchingWater());

        int wearStage = 0;
        int shieldScratchStage = 0;
        if (stack.isDamageable() && stack.getMaxDamage() > 0) {
            float dmgRatio = (float) stack.getDamage() / stack.getMaxDamage();
            if (stack.getItem() instanceof ShieldItem) {
                shieldScratchStage = Math.min(4, (int) Math.ceil(dmgRatio * 4.0f));
            } else {
                wearStage = Math.min(5, (int) (dmgRatio * 6.0f));
            }
        }

        int biteStage = 0;
        float bowStretch = 0.0f;
        if (player != null && player.isUsingItem() && player.getActiveItem() == stack) {
            int used = stack.getMaxUseTime(player) - player.getItemUseTimeLeft();
            if (stack.contains(DataComponentTypes.FOOD)) {
                biteStage = Math.min(3, 1 + used / 8);
            } else if (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem) {
                bowStretch = Math.min(1.0f, used / 20.0f);
            }
        }

        boolean toasted = isCookedFood(stack.getItem());
        AccentStyle accent = detectAccent(stack, inWater);
        Identifier texId = getOrCreateTexture(data.pixelsBase64(), accent, wearStage, biteStage, shieldScratchStage, toasted);
        if (texId == null) return;

        matrices.push();

        boolean isShield = stack.getItem() instanceof ShieldItem;
        boolean blocking = isShield && player != null && player.isUsingItem() && player.getActiveItem() == stack;
        boolean isTool = isHandheldTool(stack.getItem());
        if (mode == ModelTransformationMode.GUI) {
            matrices.scale(0.95f, 0.95f, 0.95f);
        } else if (mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND || mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND) {
            float side = leftHanded ? -1.0f : 1.0f;
            if (isShield) {
                if (blocking) {
                    // Raised shield blocking pose across the view
                    matrices.translate(-0.18f * side, 0.08f, -0.05f);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -14.0f));
                    matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * 8.0f));
                    matrices.scale(1.18f, 1.18f, 1.18f);
                } else {
                    // Resting shield pose at the side
                    matrices.translate(0.06f * side, -0.08f, -0.04f);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -28.0f));
                    matrices.scale(1.05f, 1.05f, 1.05f);
                }
            } else if (isTool) {
                matrices.translate(0.05f * side, 0.12f, -0.05f);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -72.0f));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * 18.0f));
                matrices.scale(0.88f, 0.88f, 0.88f);
            } else {
                matrices.translate(0.0f, 0.08f, 0.0f);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(leftHanded ? 20.0f : -20.0f));
                matrices.scale(0.75f, 0.75f, 0.75f);
            }
        } else if (mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND || mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND) {
            float side = leftHanded ? -1.0f : 1.0f;
            if (isShield) {
                if (blocking) {
                    // Held in front of torso when blocking
                    matrices.translate(-0.12f * side, 0.06f, 0.14f);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -20.0f));
                    matrices.scale(0.95f, 0.95f, 0.95f);
                } else {
                    // Mounted flat on the side of the forearm
                    matrices.translate(0.11f * side, 0.02f, 0.04f);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 86.0f));
                    matrices.scale(0.90f, 0.90f, 0.90f);
                }
            } else if (isTool) {
                matrices.translate(0.0f, 0.28f, 0.06f);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 90.0f));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * -38.0f));
                matrices.scale(0.82f, 0.82f, 0.82f);
            } else {
                matrices.translate(0.0f, 0.14f, 0.06f);
                matrices.scale(0.55f, 0.55f, 0.55f);
            }
        } else {
            matrices.scale(0.55f, 0.55f, 0.55f);
        }

        if (bowStretch > 0.01f) {
            matrices.scale(1.0f - bowStretch * 0.18f, 1.0f + bowStretch * 0.16f, 1.0f);
        }

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(texId));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(entry, -0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, -0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 1.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(1.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.5f, 0.5f, 0.0f).color(255, 255, 255, 255).texture(0.0f, 0.0f).overlay(overlay).light(fullbright).normal(entry, 0, 0, 1);

                // Sticking paper arrow on a battle-worn drawn shield!
        if (shieldScratchStage >= 2) {
            matrices.push();
            matrices.translate(0.12f, 0.08f, 0.02f);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(35.0f));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-25.0f));
            VertexConsumer avc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(
                    Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_arrow.png")));
            MatrixStack.Entry ae = matrices.peek();
            avc.vertex(ae, -0.25f, -0.09f, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(overlay).light(fullbright).normal(ae, 0, 0, 1);
            avc.vertex(ae, 0.25f, -0.09f, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(overlay).light(fullbright).normal(ae, 0, 0, 1);
            avc.vertex(ae, 0.25f, 0.09f, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(overlay).light(fullbright).normal(ae, 0, 0, 1);
            avc.vertex(ae, -0.25f, 0.09f, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(overlay).light(fullbright).normal(ae, 0, 0, 1);
            matrices.pop();
        }

        // Live red compass needle pointing toward world spawn!
        if (stack.isOf(Items.COMPASS) && player != null && client.world != null) {
            BlockPos spawn = client.world.getSpawnPos();
            double angleToSpawn = Math.atan2(spawn.getZ() - player.getZ(), spawn.getX() - player.getX());
            double playerYawRad = Math.toRadians(player.getYaw() + 90.0);
            float needleDeg = (float) Math.toDegrees(playerYawRad - angleToSpawn);
            renderColoredQuadOverlay(matrices, consumers, 0.0f, 0.0f, needleDeg, 0.045f, 0.26f, 220, 35, 35);
        }

        // Live Clock sun (yellow) / moon (blue) sliding across the top of the drawn clock!
        if (stack.isOf(Items.CLOCK) && client.world != null) {
            long tod = client.world.getTimeOfDay() % 24000L;
            boolean isDay = tod < 12000L;
            float prog = (tod % 12000L) / 12000.0f; // 0..1 across the arc
            float ox = (prog - 0.5f) * 0.56f;
            float oy = 0.08f + (float) Math.sin(prog * Math.PI) * 0.16f;
            if (isDay) {
                renderColoredQuadOverlay(matrices, consumers, ox, oy, 0f, 0.09f, 0.09f, 255, 210, 40);
            } else {
                renderColoredQuadOverlay(matrices, consumers, ox, oy, 0f, 0.08f, 0.08f, 90, 165, 255);
            }
        }

        matrices.pop();
    }

    private static void renderColoredQuadOverlay(MatrixStack matrices, VertexConsumerProvider consumers,
                                                 float x, float y, float rotDeg, float hw, float hh,
                                                 int r, int g, int b) {
        matrices.push();
        matrices.translate(x, y, 0.012f);
        if (rotDeg != 0f) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rotDeg));
        }
        VertexConsumer qvc = consumers.getBuffer(RenderLayer.getDebugQuads());
        MatrixStack.Entry e = matrices.peek();
        qvc.vertex(e, -hw, 0.0f, 0.0f).color(r, g, b, 255);
        qvc.vertex(e, hw, 0.0f, 0.0f).color(r, g, b, 255);
        qvc.vertex(e, hw, hh, 0.0f).color(r, g, b, 255);
        qvc.vertex(e, -hw, hh, 0.0f).color(r, g, b, 255);
        matrices.pop();
    }

    private static boolean isHandheldTool(Item item) {
        return item instanceof ToolItem || item instanceof SwordItem || item instanceof TridentItem
                || item instanceof BowItem || item instanceof CrossbowItem || item instanceof FishingRodItem
                || item == Items.STICK || item == Items.BLAZE_ROD;
    }

    private static boolean isCookedFood(Item item) {
        return item == Items.COOKED_BEEF || item == Items.COOKED_PORKCHOP || item == Items.COOKED_CHICKEN
                || item == Items.COOKED_MUTTON || item == Items.COOKED_RABBIT || item == Items.COOKED_COD
                || item == Items.COOKED_SALMON || item == Items.BAKED_POTATO || item == Items.DRIED_KELP;
    }

    private static AccentStyle detectAccent(ItemStack stack, boolean inWater) {
        Item item = stack.getItem();
        if (item == Items.WATER_BUCKET || item == Items.AXOLOTL_BUCKET || item == Items.COD_BUCKET
                || item == Items.SALMON_BUCKET || item == Items.TROPICAL_FISH_BUCKET
                || item == Items.PUFFERFISH_BUCKET || item == Items.TADPOLE_BUCKET) {
            return new AccentStyle("W_TOP", 0xFFFF9E3B, FillRegion.TOP_OVAL);
        }
        if (item == Items.LAVA_BUCKET) {
            return new AccentStyle("L_TOP", 0xFF2255FF, FillRegion.TOP_OVAL);
        }
        if (item == Items.MILK_BUCKET || item == Items.POWDER_SNOW_BUCKET) {
            return new AccentStyle("M_TOP", 0xFFFFF4E6, FillRegion.TOP_OVAL);
        }
        // Potions: use REAL effect color from PotionContentsComponent!
        if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            PotionContentsComponent pc = stack.get(DataComponentTypes.POTION_CONTENTS);
            int rgb = pc != null ? pc.getColor() : 0x385DC6;
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            int abgr = (0xFF << 24) | (b << 16) | (g << 8) | r;
            return new AccentStyle("POT_" + Integer.toHexString(rgb & 0xFFFFFF), abgr, FillRegion.LOWER_BODY);
        }
        if (item == Items.HONEY_BOTTLE) {
            return new AccentStyle("HON", 0xFF28B8FF, FillRegion.LOWER_BODY);
        }
        // Torches & Campfires extinguish in water (go back to B&W!)
        if (!inWater) {
            if (item == Items.TORCH || item == Items.CAMPFIRE) {
                return new AccentStyle("FLM", 0xFF289EFF, FillRegion.TOP_FLAME);
            }
            if (item == Items.SOUL_TORCH || item == Items.SOUL_CAMPFIRE) {
                return new AccentStyle("SOL", 0xFFFFEA45, FillRegion.TOP_FLAME);
            }
        }
        return null;
    }

    public static Identifier getPlainSketchTexture(String b64) {
        if (b64 == null || b64.isEmpty()) return null;
        return getOrCreateTexture(b64, null, 0, 0, 0, false);
    }

    public static Identifier getFurnaceSketchTexture(String b64, boolean lit) {
        if (b64 == null || b64.isEmpty()) return null;
        AccentStyle fire = lit ? new AccentStyle("FURN_LIT", 0xFF2277FF, FillRegion.FURNACE_FIRE) : null;
        return getOrCreateTexture(b64, fire, 0, 0, 0, false);
    }

    private static Identifier getOrCreateTexture(String b64, AccentStyle accent, int wearStage,
                                                 int biteStage, int shieldScratchStage, boolean toasted) {
        String accentTag = accent != null ? accent.tag() : "P";
        String key = accentTag + ":W" + wearStage + ":B" + biteStage + ":S" + shieldScratchStage + ":T" + (toasted ? 1 : 0) + ":" + b64.hashCode();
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

                int[][] regionId = new int[h][w];
                int bestTopRegion = -1;
                int bestTopMinY = Integer.MAX_VALUE;
                int nextRegion = 1;

                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (!outside[y][x] && !isBlack[y][x] && regionId[y][x] == 0) {
                            int id = nextRegion++;
                            int rMinY = y;
                            int count = 0;
                            ArrayDeque<int[]> rq = new ArrayDeque<>();
                            regionId[y][x] = id;
                            rq.add(new int[]{x, y});
                            while (!rq.isEmpty()) {
                                int[] cur = rq.poll();
                                count++;
                                if (cur[1] < rMinY) rMinY = cur[1];
                                for (int i = 0; i < 4; i++) {
                                    int nx = cur[0] + dx[i], ny = cur[1] + dy[i];
                                    if (nx >= 0 && ny >= 0 && nx < w && ny < h
                                            && !outside[ny][nx] && !isBlack[ny][nx] && regionId[ny][nx] == 0) {
                                        regionId[ny][nx] = id;
                                        rq.add(new int[]{nx, ny});
                                    }
                                }
                            }
                            if (count >= 12 && rMinY < bestTopMinY) {
                                bestTopMinY = rMinY;
                                bestTopRegion = id;
                            }
                        }
                    }
                }

                int spanY = Math.max(1, maxY - minY);
                int topBandMaxY = minY + (int) (spanY * 0.34f);
                int lowerStartY = minY + (int) (spanY * 0.35f);
                int flameEndY = minY + (int) (spanY * 0.38f);
                int furnaceFireY = minY + (int) (spanY * 0.58f);

                NativeImage nativeImg = new NativeImage(w, h, true);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (biteStage > 0 && isBitten(x, y, w, h, biteStage)) {
                            nativeImg.setColor(x, y, 0x00000000);
                            continue;
                        }
                        if (wearStage > 0 && ((x * 73 + y * 37) % 12) < wearStage) {
                            nativeImg.setColor(x, y, 0x00000000);
                            continue;
                        }

                        if (isBlack[y][x]) {
                            nativeImg.setColor(x, y, 0xFF0A0A0A);
                        } else if (!outside[y][x]) {
                            // Shield battle scratches!
                            if (shieldScratchStage > 0 && isScratch(x, y, w, h, shieldScratchStage)) {
                                nativeImg.setColor(x, y, 0xFF282828);
                                continue;
                            }
                            // Toasted paper beige edges on cooked drawn food!
                            int fill = 0xFFE8ECEB;
                            if (toasted) {
                                boolean nearBorder = hasNeighborBlack(isBlack, x, y, w, h, 3);
                                fill = nearBorder ? 0xFF8AB5DC : 0xFFCFE2F0; // Warm toasted beige paper
                            }
                            if (accent != null) {
                                if (accent.region() == FillRegion.TOP_OVAL) {
                                    if ((nextRegion > 2 && regionId[y][x] == bestTopRegion)
                                            || (nextRegion <= 2 && y <= topBandMaxY)) {
                                        fill = accent.abgrColor();
                                    }
                                } else if (accent.region() == FillRegion.LOWER_BODY && y >= lowerStartY) {
                                    fill = accent.abgrColor();
                                } else if (accent.region() == FillRegion.TOP_FLAME && y <= flameEndY) {
                                    fill = accent.abgrColor();
                                } else if (accent.region() == FillRegion.FURNACE_FIRE && y >= furnaceFireY
                                        && x > w * 0.25 && x < w * 0.75) {
                                    fill = ((x + y) % 5 == 0) ? 0xFF33DDFF : accent.abgrColor(); // Flickering orange-yellow flame
                                }
                            }
                            nativeImg.setColor(x, y, fill);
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

    private static boolean hasNeighborBlack(boolean[][] b, int x, int y, int w, int h, int rad) {
        for (int dy = -rad; dy <= rad; dy++) {
            for (int dx = -rad; dx <= rad; dx++) {
                int nx = x + dx, ny = y + dy;
                if (nx >= 0 && ny >= 0 && nx < w && ny < h && b[ny][nx]) return true;
            }
        }
        return false;
    }

    private static boolean isScratch(int x, int y, int w, int h, int stage) {
        if (stage >= 1 && Math.abs((x - w * 0.35) - (y - h * 0.35)) < 1.2 && x > w * 0.22 && x < w * 0.65) return true;
        if (stage >= 2 && Math.abs((x - w * 0.65) + (y - h * 0.45)) < 1.2 && x > w * 0.35 && x < w * 0.78) return true;
        if (stage >= 3 && Math.abs((x - w * 0.45) - (y - h * 0.65) * 0.7) < 1.2 && x > w * 0.25 && x < w * 0.75) return true;
        if (stage >= 4 && Math.abs(y - h * 0.55) < 1.1 && x > w * 0.2 && x < w * 0.8) return true;
        return false;
    }

    private static boolean isBitten(int x, int y, int w, int h, int stage) {
        double r = w * 0.24;
        if (stage >= 1 && Math.hypot(x - w * 0.78, y - h * 0.25) < r) return true;
        if (stage >= 2 && Math.hypot(x - w * 0.65, y - h * 0.52) < r * 1.1) return true;
        if (stage >= 3 && Math.hypot(x - w * 0.38, y - h * 0.35) < r * 1.2) return true;
        return false;
    }
}
