package com.doodleworld;

import com.doodleworld.client.ApiSettingsScreen;
import com.doodleworld.client.InWorldDrawingManager;
import com.doodleworld.client.renderer.*;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.entity.DoodleFriendEntity;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.entity.DoodlePlaneEntity;
import com.doodleworld.item.EraserItem;
import com.doodleworld.network.EraseMobPayload;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.network.ToggleModePayload;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModComponents;
import com.doodleworld.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class DoodleWorldClient implements ClientModInitializer {
    public static KeyBinding KEY_MATERIALIZE;
    public static KeyBinding KEY_CLEAR_SKETCH;
    public static KeyBinding KEY_TOGGLE_MODE;
    public static KeyBinding KEY_API_MENU;

    private static boolean prevRawXDown = false;
    private static int eraseTickCounter = 0;
    private static int eatSoundCounter = 0;
    private static int inkSplatTicks = 0;
    private static int inkSplatMaxTicks = 80;

    public static void triggerInkSplat(int ticks) {
        inkSplatTicks = ticks;
        inkSplatMaxTicks = Math.max(1, ticks);
    }

    @Override
    public void onInitializeClient() {
        ModNetworking.registerClientReceivers();

        KEY_MATERIALIZE = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.doodleworld.materialize", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "category.doodleworld"));
        KEY_CLEAR_SKETCH = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.doodleworld.clear_sketch", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_X, "category.doodleworld"));
        KEY_TOGGLE_MODE = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.doodleworld.toggle_mode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "category.doodleworld"));
        KEY_API_MENU = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.doodleworld.api_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.doodleworld"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (inkSplatTicks > 0) inkSplatTicks--;
            if (client.player == null) return;

            while (KEY_API_MENU.wasPressed()) {
                client.setScreen(new ApiSettingsScreen());
            }
            while (KEY_TOGGLE_MODE.wasPressed()) {
                ClientPlayNetworking.send(new ToggleModePayload());
            }
            while (KEY_MATERIALIZE.wasPressed()) {
                InWorldDrawingManager.materialize(client);
            }

            boolean clearedByBinding = false;
            while (KEY_CLEAR_SKETCH.wasPressed()) {
                InWorldDrawingManager.clear(client);
                clearedByBinding = true;
            }

            if (client.currentScreen == null && KEY_CLEAR_SKETCH.isDefault()) {
                boolean rawXDown = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_X);
                if (rawXDown && !prevRawXDown && !clearedByBinding && InWorldDrawingManager.isActive()) {
                    InWorldDrawingManager.clear(client);
                }
                prevRawXDown = rawXDown;
            } else {
                prevRawXDown = false;
            }

            // Paper crunch sound while eating drawn food!
            if (client.player.isUsingItem()) {
                ItemStack activeItem = client.player.getActiveItem();
                if (activeItem.contains(ModComponents.DOODLE_DATA) && activeItem.contains(DataComponentTypes.FOOD)) {
                    if (++eatSoundCounter % 6 == 0) {
                        client.player.playSound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.7f, 1.35f);
                    }
                }
            } else {
                eatSoundCounter = 0;
            }

            handleEraserRubbing(client);
        });

        ItemTooltipCallback.EVENT.register((stack, tooltipContext, tooltipType, lines) -> {
            CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
            if (data != null) {
                String author = (data.author() != null && !data.author().isEmpty()) ? data.author() : "Художник";
                lines.add(Text.literal("Автор: " + author + " • Оценка: " + data.quality() + "/10").formatted(Formatting.GRAY));
                if (data.comment() != null && !data.comment().isEmpty()) {
                    lines.add(Text.literal("«" + data.comment() + "»").formatted(Formatting.DARK_GRAY, Formatting.ITALIC));
                }
            }
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(InWorldDrawingManager::onWorldRender);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(EventVisualRenderer::onWorldRender);
        HudRenderCallback.EVENT.register(DoodleWorldClient::renderInkSplatOverlay);

        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
            if (entityRenderer instanceof PlayerEntityRenderer playerRenderer) {
                registrationHelper.register(new DoodleArmorFeatureRenderer(playerRenderer));
            }
        });

        EntityRendererRegistry.register(ModEntities.DOODLE_MOB, DoodleMobRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_DRAGON, DoodleDragonRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_FRIEND, DoodleFriendRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_PLANE, DoodlePlaneRenderer::new);
        BlockEntityRendererFactories.register(ModBlocks.DOODLE_CHEST_BE, DoodleChestBlockEntityRenderer::new);
        BlockEntityRendererFactories.register(ModBlocks.DOODLE_FURNACE_BE, DoodleFurnaceBlockEntityRenderer::new);
        BlockEntityRendererFactories.register(ModBlocks.DOODLE_STICKER_BE, DoodleStickerBlockEntityRenderer::new);

        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_DOOR, RenderLayer.getCutout());
        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_GLASS, RenderLayer.getCutout());
    }

    private static void renderInkSplatOverlay(DrawContext ctx, RenderTickCounter tickCounter) {
        if (inkSplatTicks <= 0) return;
        float ratio = (float) inkSplatTicks / inkSplatMaxTicks;
        int alpha = Math.min(235, (int) (ratio * 255));
        int color = (alpha << 24) | 0x0A0A0A;

        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();
        int drip = (int) ((1.0f - ratio) * 28.0f);

        int[][] blotches = {
                { w / 2, h / 2, 72 },
                { w / 3, h / 3, 56 },
                { (w * 2) / 3, (h * 2) / 5, 62 },
                { w / 4, (h * 2) / 3, 48 },
                { (w * 3) / 4, (h * 3) / 4, 54 }
        };
        for (int[] b : blotches) {
            int cx = b[0], cy = b[1] + drip, r = b[2];
            ctx.fill(cx - r, cy - r / 2, cx + r, cy + r / 2, color);
            ctx.fill(cx - r / 2, cy - r, cx + r / 2, cy + r, color);
            ctx.fill(cx - r / 5, cy + r / 2, cx + r / 5, cy + r + drip, color);
        }
    }

    private static void handleEraserRubbing(MinecraftClient client) {
        if (client.player == null || client.world == null || client.currentScreen != null) return;
        boolean holdingEraser = client.player.getMainHandStack().getItem() instanceof EraserItem
                || client.player.getOffHandStack().getItem() instanceof EraserItem;
        if (!holdingEraser || !client.options.useKey.isPressed()) return;

        if (++eraseTickCounter % 3 != 0) return;

        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f);
        double range = 6.5;
        Vec3d end = start.add(look.multiply(range));
        Box searchBox = client.player.getBoundingBox().stretch(look.multiply(range)).expand(1.5);

        EntityHitResult hit = ProjectileUtil.raycast(client.player, start, end, searchBox,
                e -> e instanceof DoodleMobEntity || e instanceof DoodleDragonEntity || e instanceof DoodleFriendEntity || e instanceof DoodlePlaneEntity,
                range * range);

        if (hit != null) {
            Entity target = hit.getEntity();
            boolean upperHalf = hit.getPos().y >= (target.getY() + target.getHeight() * 0.5);
            ClientPlayNetworking.send(new EraseMobPayload(target.getId(), upperHalf));
            client.player.playSound(SoundEvents.BLOCK_WOOL_STEP, 0.55f, 1.7f);
            Vec3d p = hit.getPos();
            var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());
            for (int i = 0; i < 6; i++) {
                client.world.addParticle(crumbs,
                        p.x + (Math.random() - 0.5) * 0.4,
                        p.y + (Math.random() - 0.5) * 0.4,
                        p.z + (Math.random() - 0.5) * 0.4,
                        0, -0.04, 0);
            }
        }
    }
}
