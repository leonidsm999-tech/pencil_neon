package com.doodleworld;

import com.doodleworld.client.ApiSettingsScreen;
import com.doodleworld.client.InWorldDrawingManager;
import com.doodleworld.client.renderer.DoodleDragonRenderer;
import com.doodleworld.client.renderer.DoodleMobRenderer;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.network.ToggleModePayload;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class DoodleWorldClient implements ClientModInitializer {
    public static KeyBinding KEY_MATERIALIZE;
    public static KeyBinding KEY_CLEAR_SKETCH;
    public static KeyBinding KEY_TOGGLE_MODE;
    public static KeyBinding KEY_API_MENU;

    private static boolean prevRawXDown = false;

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

            // Direct GLFW fallback for default X key so keybind conflicts with other mods never block erasing!
            if (client.currentScreen == null && KEY_CLEAR_SKETCH.isDefault()) {
                boolean rawXDown = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_X);
                if (rawXDown && !prevRawXDown && !clearedByBinding && InWorldDrawingManager.isActive()) {
                    InWorldDrawingManager.clear(client);
                }
                prevRawXDown = rawXDown;
            } else {
                prevRawXDown = false;
            }
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(InWorldDrawingManager::onWorldRender);

        EntityRendererRegistry.register(ModEntities.DOODLE_MOB, DoodleMobRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_DRAGON, DoodleDragonRenderer::new);

        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_DOOR, RenderLayer.getCutout());
        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_GLASS, RenderLayer.getCutout());
    }
}
