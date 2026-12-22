package com.doodleworld;

import com.doodleworld.client.ApiSettingsScreen;
import com.doodleworld.client.InWorldDrawingManager;
import com.doodleworld.client.renderer.DoodleChestBlockEntityRenderer;
import com.doodleworld.client.renderer.DoodleDragonRenderer;
import com.doodleworld.client.renderer.DoodleFriendRenderer;
import com.doodleworld.client.renderer.DoodleMobRenderer;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.entity.DoodleFriendEntity;
import com.doodleworld.entity.DoodleMobEntity;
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
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileUtil;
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

            handleEraserRubbing(client);
        });

        // Artist signature tooltip on every drawn item!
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

        EntityRendererRegistry.register(ModEntities.DOODLE_MOB, DoodleMobRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_DRAGON, DoodleDragonRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_FRIEND, DoodleFriendRenderer::new);
        BlockEntityRendererFactories.register(ModBlocks.DOODLE_CHEST_BE, DoodleChestBlockEntityRenderer::new);

        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_DOOR, RenderLayer.getCutout());
        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_GLASS, RenderLayer.getCutout());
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
                e -> e instanceof DoodleMobEntity || e instanceof DoodleDragonEntity || e instanceof DoodleFriendEntity,
                range * range);

        if (hit != null) {
            Entity target = hit.getEntity();
            ClientPlayNetworking.send(new EraseMobPayload(target.getId()));
            client.player.playSound(SoundEvents.BLOCK_WOOL_STEP, 0.55f, 1.7f);
            Vec3d p = hit.getPos();
            for (int i = 0; i < 4; i++) {
                client.world.addParticle(ParticleTypes.CLOUD,
                        p.x + (Math.random() - 0.5) * 0.4,
                        p.y + (Math.random() - 0.5) * 0.4,
                        p.z + (Math.random() - 0.5) * 0.4,
                        0, 0.03, 0);
            }
        }
    }
}
