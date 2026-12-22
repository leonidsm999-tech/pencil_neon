package com.doodleworld;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.block.DoodleChestBlock;
import com.doodleworld.block.DoodleChestBlockEntity;
import com.doodleworld.block.DoodleFurnaceBlockEntity;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.registry.*;
import com.doodleworld.world.DoodleRaidManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.AbstractFurnaceBlock;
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

        // Paper blocks catch fire almost instantly!
        var flammables = FlammableBlockRegistry.getDefaultInstance();
        flammables.add(ModBlocks.DOODLE_BLOCK, 60, 100);
        flammables.add(ModBlocks.DOODLE_ROOF, 60, 100);
        flammables.add(ModBlocks.DOODLE_DOOR, 60, 100);
        flammables.add(ModBlocks.DOODLE_FENCE, 60, 100);
        flammables.add(ModBlocks.DOODLE_CHEST, 45, 80);

        ServerTickEvents.END_SERVER_TICK.register(DoodleRaidManager::onServerTick);

        // Placing a drawn Chest or Furnace item places our custom drawn block with the player's sketch!
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!stack.contains(ModComponents.DOODLE_DATA)) return ActionResult.PASS;

            BlockPos placePos = hitResult.getBlockPos().offset(hitResult.getSide());
            if (!world.getBlockState(placePos).isReplaceable()) return ActionResult.PASS;

            if (stack.isOf(Items.CHEST)) {
                if (!world.isClient) {
                    world.setBlockState(placePos, ModBlocks.DOODLE_CHEST.getDefaultState()
                            .with(DoodleChestBlock.FACING, player.getHorizontalFacing().getOpposite()));
                    if (world.getBlockEntity(placePos) instanceof DoodleChestBlockEntity chest) {
                        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
                        if (data != null) chest.setPixelsBase64(data.pixelsBase64());
                    }
                    if (!player.getAbilities().creativeMode) stack.decrement(1);
                    world.playSound(null, placePos, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1.0f, 1.1f);
                }
                return ActionResult.SUCCESS;
            }

            if (stack.isOf(Items.FURNACE)) {
                if (!world.isClient) {
                    world.setBlockState(placePos, ModBlocks.DOODLE_FURNACE.getDefaultState()
                            .with(AbstractFurnaceBlock.FACING, player.getHorizontalFacing().getOpposite()));
                    if (world.getBlockEntity(placePos) instanceof DoodleFurnaceBlockEntity furnace) {
                        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
                        if (data != null) furnace.setPixelsBase64(data.pixelsBase64());
                    }
                    if (!player.getAbilities().creativeMode) stack.decrement(1);
                    world.playSound(null, placePos, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.BLOCKS, 1.0f, 1.1f);
                }
                return ActionResult.SUCCESS;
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

        LOGGER.info("DoodleWorld v3.1 initialized!");
    }
}
