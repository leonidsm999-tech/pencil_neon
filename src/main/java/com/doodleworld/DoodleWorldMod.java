package com.doodleworld;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.registry.*;
import com.doodleworld.world.DoodleRaidManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DoodleWorldMod implements ModInitializer {
    public static final String MOD_ID = "doodleworld";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        DoodleConfig.load();
        ModComponents.register();
        ModBlocks.register();
        ModItems.register();
        ModEntities.register();
        ModNetworking.registerPayloads();
        ModNetworking.registerServerReceivers();
        GeminiSketchClient.init();

        ServerTickEvents.END_SERVER_TICK.register(DoodleRaidManager::onServerTick);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var player = handler.player;
            if (!player.getCommandTags().contains("doodleworld_starter")) {
                player.addCommandTag("doodleworld_starter");
                ItemStack pencil = new ItemStack(ModItems.BASIC_PENCIL);
                pencil.set(ModComponents.PENCIL_INK, 50);
                player.giveItemStack(pencil);
                player.giveItemStack(new ItemStack(ModItems.ERASER));
                player.sendMessage(Text.literal("[Мир-каракуля] Зажми ПКМ карандашом, чтобы рисовать прямо на земле или в воздухе! [G] — материализовать, [X] — стереть набросок, [K] — настройки API.")
                        .formatted(Formatting.YELLOW), false);
            }
        });

        LOGGER.info("DoodleWorld v2 initialized!");
    }
}
