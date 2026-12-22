package com.doodleworld;

import com.doodleworld.client.DrawingCanvasScreen;
import com.doodleworld.client.renderer.DoodleDragonRenderer;
import com.doodleworld.client.renderer.DoodleMobRenderer;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;

public class DoodleWorldClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ModNetworking.registerClientReceivers();

        MagicPencilItem.openCanvasHook = (tier, worldMode) ->
                MinecraftClient.getInstance().setScreen(new DrawingCanvasScreen(tier, worldMode));

        EntityRendererRegistry.register(ModEntities.DOODLE_MOB, DoodleMobRenderer::new);
        EntityRendererRegistry.register(ModEntities.DOODLE_DRAGON, DoodleDragonRenderer::new);

        BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.DOODLE_DOOR, RenderLayer.getCutout());
    }
}
