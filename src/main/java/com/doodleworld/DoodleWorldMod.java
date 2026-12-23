package com.doodleworld;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.block.DoodleChestBlock;
import com.doodleworld.block.DoodleChestBlockEntity;
import com.doodleworld.block.DoodleFurnaceBlockEntity;
import com.doodleworld.block.DoodleStickerBlock;
import com.doodleworld.block.DoodleStickerBlockEntity;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.network.ModNetworking;
import com.doodleworld.registry.*;
import com.doodleworld.world.DoodleEventManager;
import com.doodleworld.world.DoodleRaidManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.projectile.thrown.PotionEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.*;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DoodleWorldMod implements ModInitializer {
    public static final String MOD_ID = "doodleworld";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final Map<UUID, Long> RECENT_DOODLE_BOAT_USE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RECENT_DOODLE_POTION_USE = new ConcurrentHashMap<>();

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
        ServerTickEvents.END_SERVER_TICK.register(DoodleEventManager::onServerTick);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> DoodleEventManager.registerCommands(dispatcher));

        // Track when a player places a drawn Boat or throws a drawn Splash Potion
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!world.isClient && stack.contains(ModComponents.DOODLE_DATA)) {
                if (stack.getItem() instanceof BoatItem) {
                    RECENT_DOODLE_BOAT_USE.put(player.getUuid(), world.getTime());
                } else if (stack.getItem() instanceof ThrowablePotionItem) {
                    RECENT_DOODLE_POTION_USE.put(player.getUuid(), world.getTime());
                }
            }
            return TypedActionResult.pass(stack);
        });

        // Tag spawned drawn boats & splash potions
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof BoatEntity boat && !boat.getCommandTags().contains("doodle_boat")) {
                var p = world.getClosestPlayer(boat, 6.0);
                if (p != null) {
                    Long t = RECENT_DOODLE_BOAT_USE.get(p.getUuid());
                    if (t != null && world.getTime() - t <= 3) {
                        boat.addCommandTag("doodle_boat");
                    }
                }
            } else if (entity instanceof PotionEntity potion && !potion.getCommandTags().contains("doodle_potion")) {
                if (potion.getOwner() != null) {
                    Long t = RECENT_DOODLE_POTION_USE.get(potion.getOwner().getUuid());
                    if (t != null && world.getTime() - t <= 3) {
                        potion.addCommandTag("doodle_potion");
                    }
                }
            }
        });

        // Colored paint splat on the ground when a drawn splash potion lands!
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof PotionEntity potion && potion.getCommandTags().contains("doodle_potion")) {
                PotionContentsComponent pc = potion.getStack().get(DataComponentTypes.POTION_CONTENTS);
                int rgb = pc != null ? pc.getColor() : 0xFF55AA;
                float r = ((rgb >> 16) & 0xFF) / 255.0f;
                float g = ((rgb >> 8) & 0xFF) / 255.0f;
                float b = (rgb & 0xFF) / 255.0f;
                var splat = new DustParticleEffect(new Vector3f(r, g, b), 2.2f);
                world.spawnParticles(splat, potion.getX(), potion.getY() + 0.15, potion.getZ(), 45, 1.4, 0.08, 1.4, 0.0);
            }
        });

        // Placing a drawn Chest or Furnace item places our custom drawn block with the player's sketch!
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!stack.contains(ModComponents.DOODLE_DATA)) return ActionResult.PASS;

            BlockPos placePos = hitResult.getBlockPos().offset(hitResult.getSide());
            if (!world.getBlockState(placePos).isReplaceable()) return ActionResult.PASS;

            String stickerFunc = null;
            if (stack.isOf(Items.CHEST)) stickerFunc = "chest";
            else if (stack.isOf(Items.BARREL)) stickerFunc = "barrel";
            else if (stack.isOf(Items.CRAFTING_TABLE)) stickerFunc = "crafting_table";
            else if (stack.isOf(Items.ANVIL)) stickerFunc = "anvil";
            else if (stack.isOf(Items.ENCHANTING_TABLE)) stickerFunc = "enchanting_table";

            if (stickerFunc != null) {
                if (!world.isClient) {
                    world.setBlockState(placePos, ModBlocks.DOODLE_STICKER.getDefaultState()
                            .with(DoodleStickerBlock.FACING, hitResult.getSide()));
                    if (world.getBlockEntity(placePos) instanceof DoodleStickerBlockEntity sticker) {
                        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
                        sticker.configure(data != null ? data.pixelsBase64() : "", stickerFunc);
                    }
                    if (!player.getAbilities().creativeMode) stack.decrement(1);
                    world.playSound(null, placePos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.BLOCKS, 0.9f, 1.2f);
                }
                return ActionResult.SUCCESS;
            }

            if (stack.isOf(Items.FURNACE)) {
                if (!world.isClient) {
                    var face = hitResult.getSide().getAxis().isHorizontal()
                            ? hitResult.getSide()
                            : player.getHorizontalFacing().getOpposite();
                    world.setBlockState(placePos, ModBlocks.DOODLE_FURNACE.getDefaultState()
                            .with(AbstractFurnaceBlock.FACING, face));
                    if (world.getBlockEntity(placePos) instanceof DoodleFurnaceBlockEntity furnace) {
                        CustomDoodleData data = stack.get(ModComponents.DOODLE_DATA);
                        if (data != null) furnace.setPixelsBase64(data.pixelsBase64());
                    }
                    if (!player.getAbilities().creativeMode) stack.decrement(1);
                    world.playSound(null, placePos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.BLOCKS, 0.9f, 1.2f);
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
                player.sendMessage(Text.literal("[Мир-каракуля] ПКМ — рисовать | Shift+Колёсико — дистанция | [G] — создать | [X] — стереть | [R] — режим | [K] — API.")
                        .formatted(Formatting.YELLOW), false);
            }
        });

        LOGGER.info("DoodleWorld v3.2 initialized!");
    }
}
