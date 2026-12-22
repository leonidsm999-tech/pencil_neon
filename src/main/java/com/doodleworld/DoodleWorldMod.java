package com.doodleworld;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.block.DoodleChestBlock;
import com.doodleworld.block.DoodleChestBlockEntity;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.registry.*;
import com.doodleworld.world.DoodleRaidManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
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

        // Placing a drawn Chest item places ModBlocks.DOODLE_CHEST with the player's actual sketch!
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (stack.isOf(Items.CHEST) && stack.contains(ModComponents.DOODLE_DATA)) {
                BlockPos placePos = hitResult.getBlockPos().offset(hitResult.getSide());
                if (world.getBlockState(placePos).isReplaceable()) {
                    if (!world.isClient) {
                        world.setBlockState(placePos, ModBlocks.DOODLE_CHEST.getDefaultState()
                                .with(DoodleChestBlock.FACING, player.getHorizontalFacing().getOpposite()));
                        if (world.getBlockEntity(placePos) instanceof DoodleChestBlockEntity chest) {
                            CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
                            if (data != null) chest.setPixelsBase64(data.pixelsBase64());
                        }
                        if (!player.getAbilities().creativeMode) {
                            stack.decrement(1);
                        }
                        world.playSound(null, placePos, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1.0f, 1.1f);
                    }
                    return ActionResult.SUCCESS;
                }
            }
            return ActionResult.PASS;
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var player = handler.player;
            if (!player.getCommandTags().contains("doodleworld_starter")) {
                player.addCommandTag("doodleworld_starter");
                ItemStack pencil = new ItemStack(ModItems.BASIC_PENCIL);
                pencil.set(ModComponents.PENCIL_INK, 50);
                player.giveItemStack(pencil);
                player.giveItemStack(new ItemStack(ModItems.ERASER));
                player.sendMessage(Text.literal("[Мир-каракуля] Зажми ПКМ карандашом, чтобы рисовать! [G] — материализовать, [X] — стереть, [R] — режим, [K] — API.")
                        .formatted(Formatting.YELLOW), false);
            }
        });

        LOGGER.info("DoodleWorld v3 initialized!");
    }
}
