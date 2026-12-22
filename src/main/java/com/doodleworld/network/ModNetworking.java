package com.doodleworld.network;

import com.doodleworld.DoodleWorldClient;
import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.api.SketchResult;
import com.doodleworld.block.DoodleChestBlock;
import com.doodleworld.block.DoodleChestBlockEntity;
import com.doodleworld.block.DoodleFurnaceBlockEntity;
import com.doodleworld.client.InWorldDrawingManager;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.config.DoodleConfig;
import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.entity.DoodleFriendEntity;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.item.EraserItem;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModComponents;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.world.DoodleRaidManager;
import com.doodleworld.world.DoodleStructureBuilder;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.Base64;

public class ModNetworking {
    public static void registerPayloads() {
        PayloadTypeRegistry.playC2S().register(SubmitSketchPayload.ID, SubmitSketchPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(UpdateApiConfigPayload.ID, UpdateApiConfigPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ToggleModePayload.ID, ToggleModePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(EraseMobPayload.ID, EraseMobPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SketchFeedbackPayload.ID, SketchFeedbackPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(InkSplatPayload.ID, InkSplatPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(SubmitSketchPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            var server = context.server();

            GeminiSketchClient.analyzeSketchAsync(payload.pngBytes(), payload.worldMode()).thenAccept(result ->
                    server.execute(() -> handleSketchResult(player, payload, result))
            );
        });

        ServerPlayNetworking.registerGlobalReceiver(ToggleModePayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                ItemStack held = player.getMainHandStack();
                if (!(held.getItem() instanceof MagicPencilItem)) {
                    held = player.getOffHandStack();
                }
                if (held.getItem() instanceof MagicPencilItem) {
                    boolean newMode = !MagicPencilItem.isWorldMode(held);
                    held.set(ModComponents.WORLD_MODE, newMode);
                    player.sendMessage(Text.literal(newMode
                            ? "Режим карандаша: МИР / ПОСТРОЙКИ / ДРУЗЬЯ"
                            : "Режим карандаша: ПРЕДМЕТЫ")
                            .formatted(newMode ? Formatting.AQUA : Formatting.YELLOW), true);
                    player.getServerWorld().playSound(null, player.getBlockPos(),
                            SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.PLAYERS, 0.7f, newMode ? 1.3f : 0.9f);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(EraseMobPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                boolean hasEraser = player.getMainHandStack().getItem() instanceof EraserItem
                        || player.getOffHandStack().getItem() instanceof EraserItem;
                if (!hasEraser) return;

                ServerWorld sw = player.getServerWorld();
                Entity target = sw.getEntityById(payload.entityId());
                if (target == null || target.squaredDistanceTo(player) > 64.0) return;

                if (target instanceof DoodleMobEntity mob) {
                    mob.applyEraseTick(player, 4.0f, payload.upperHalf());
                } else if (target instanceof DoodleDragonEntity dragon) {
                    dragon.applyEraseTick(player, 7.5f);
                } else if (target instanceof DoodleFriendEntity friend) {
                    var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());
                    sw.spawnParticles(crumbs, friend.getX(), friend.getBodyY(0.5), friend.getZ(), 8, 0.3, 0.4, 0.3, 0.03);
                    friend.damage(sw.getDamageSources().magic(), 5.0f);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(UpdateApiConfigPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player.hasPermissionLevel(2) || context.server().isSingleplayer()) {
                    DoodleConfig.get().geminiApiKey = payload.apiKey().trim();
                    DoodleConfig.get().model = payload.model().trim();
                    DoodleConfig.save();
                    GeminiSketchClient.clearCache();
                    player.sendMessage(Text.literal("[Мир-каракуля] Настройки API обновлены (" + DoodleConfig.get().model + ")")
                            .formatted(Formatting.GREEN), true);
                }
            });
        });
    }

    private static void handleSketchResult(ServerPlayerEntity player, SubmitSketchPayload payload, SketchResult res) {
        ItemStack held = player.getMainHandStack();
        if (!(held.getItem() instanceof MagicPencilItem)) {
            held = player.getOffHandStack();
        }
        int cost = payload.worldMode() ? 8 : (res.quality() >= 8 ? 6 : 3);
        if (held.getItem() instanceof MagicPencilItem && !player.getAbilities().creativeMode) {
            int ink = MagicPencilItem.getInk(held);
            if (ink < cost) {
                ServerPlayNetworking.send(player, new SketchFeedbackPayload("Недостаточно грифеля! Нужно: " + cost, 0));
                return;
            }
            held.set(ModComponents.PENCIL_INK, ink - cost);
        }

        DoodleRaidManager.recordSketchResult(player, res.quality());
        ServerWorld sw = player.getServerWorld();
        sw.spawnParticles(ParticleTypes.CLOUD, payload.spawnX(), payload.spawnY() + 0.3, payload.spawnZ(), 18, 0.4, 0.4, 0.4, 0.04);

        if (res.quality() <= 0) {
            ServerPlayNetworking.send(player, new SketchFeedbackPayload("Провал! " + res.comment(), 0));
            return;
        }

        if (payload.pencilTier() >= 3 && res.id().contains("dragon")) {
            DoodleDragonEntity dragon = new DoodleDragonEntity(ModEntities.DOODLE_DRAGON, sw);
            dragon.refreshPositionAndAngles(payload.spawnX(), payload.spawnY() + 10, payload.spawnZ(), 0, 0);
            sw.spawnEntity(dragon);
            ServerPlayNetworking.send(player, new SketchFeedbackPayload("ТЫ НАРИСОВАЛ БОССА-ДРАКОНА!", 10));
            return;
        }

        String sketchB64 = "";
        try {
            byte[] compact = GeminiSketchClient.downscaleTo64Grayscale(payload.pngBytes());
            sketchB64 = Base64.getEncoder().encodeToString(compact);
        } catch (Exception ignored) {
        }

        if ("f".equals(res.type())) {
            DoodleFriendEntity friend = new DoodleFriendEntity(ModEntities.DOODLE_FRIEND, sw);
            friend.setPixelsBase64(sketchB64);
            friend.setOwner(player);
            friend.refreshPositionAndAngles(payload.spawnX(), payload.spawnY() + 0.2, payload.spawnZ(), player.getYaw(), 0);
            sw.spawnEntity(friend);
            sw.playSound(null, BlockPos.ofFloored(payload.spawnX(), payload.spawnY(), payload.spawnZ()),
                    SoundEvents.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, SoundCategory.PLAYERS, 0.9f, 1.3f);
            ServerPlayNetworking.send(player, new SketchFeedbackPayload("Ожил друг! " + res.comment() + " [" + res.quality() + "/10]", res.quality()));
            return;
        }

        if ("b".equals(res.type())) {
            BlockPos targetPos = BlockPos.ofFloored(payload.spawnX(), payload.spawnY(), payload.spawnZ());
            placeDrawnBlockInWorld(sw, player, targetPos, res.id(), sketchB64);
            ServerPlayNetworking.send(player, new SketchFeedbackPayload(res.comment() + " [" + res.quality() + "/10]", res.quality()));
            return;
        }

        if (payload.worldMode() || "s".equals(res.type())) {
            BlockPos targetPos = BlockPos.ofFloored(payload.spawnX(), payload.spawnY(), payload.spawnZ());
            DoodleStructureBuilder.buildAt(sw, player, targetPos, res, payload.pngBytes());
            sw.playSound(null, targetPos, SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.PLAYERS, 1.0f, 1.2f);
        } else {
            spawnDrawnItemInWorld(sw, player, payload, res, sketchB64);
        }

        ServerPlayNetworking.send(player, new SketchFeedbackPayload(res.comment() + " [" + res.quality() + "/10]", res.quality()));
    }

    private static void placeDrawnBlockInWorld(ServerWorld sw, ServerPlayerEntity player, BlockPos pos, String id, String sketchB64) {
        if ("chest".equals(id) || "doodle_chest".equals(id)) {
            sw.setBlockState(pos, ModBlocks.DOODLE_CHEST.getDefaultState()
                    .with(DoodleChestBlock.FACING, player.getHorizontalFacing().getOpposite()));
            if (sw.getBlockEntity(pos) instanceof DoodleChestBlockEntity chest) {
                chest.setPixelsBase64(sketchB64);
            }
            sw.playSound(null, pos, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1.0f, 1.1f);
            return;
        }
        if ("furnace".equals(id) || "doodle_furnace".equals(id)) {
            sw.setBlockState(pos, ModBlocks.DOODLE_FURNACE.getDefaultState()
                    .with(AbstractFurnaceBlock.FACING, player.getHorizontalFacing().getOpposite()));
            if (sw.getBlockEntity(pos) instanceof DoodleFurnaceBlockEntity furnace) {
                furnace.setPixelsBase64(sketchB64);
            }
            sw.playSound(null, pos, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.BLOCKS, 1.0f, 1.1f);
            return;
        }
        Identifier parsed = Identifier.tryParse("minecraft:" + id);
        Block block = parsed != null ? Registries.BLOCK.get(parsed) : Blocks.AIR;
        if (block == Blocks.AIR) block = ModBlocks.DOODLE_BLOCK;
        sw.setBlockState(pos, block.getDefaultState());
        sw.playSound(null, pos, SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.BLOCKS, 1.0f, 1.2f);
    }

    private static void spawnDrawnItemInWorld(ServerWorld sw, ServerPlayerEntity player, SubmitSketchPayload payload, SketchResult res, String sketchB64) {
        String idStr = tierGateItemId(res.id(), payload.pencilTier());
        Identifier parsedId = Identifier.tryParse("minecraft:" + idStr);
        Item item = parsedId != null ? Registries.ITEM.get(parsedId) : Items.AIR;
        if (item == Items.AIR) item = Items.IRON_SWORD;

        ItemStack stack = new ItemStack(item);
        String authorName = player.getName().getString();
        stack.set(ModComponents.DOODLE_DATA, new CustomDoodleData(sketchB64, res.quality(), res.comment(), idStr, authorName));

        Text baseName = item.getName();
        if (res.quality() <= 3) {
            stack.set(DataComponentTypes.CUSTOM_NAME,
                    Text.literal("Кривой ").append(baseName).formatted(Formatting.GRAY));
            if (stack.isDamageable()) {
                stack.set(DataComponentTypes.MAX_DAMAGE, 12);
            }
        } else if (res.quality() >= 8) {
            stack.set(DataComponentTypes.CUSTOM_NAME,
                    Text.literal("Шедевр: ").append(baseName).formatted(Formatting.GOLD, Formatting.BOLD));
            var enchReg = sw.getRegistryManager().get(RegistryKeys.ENCHANTMENT);
            enchReg.getEntry(Enchantments.UNBREAKING).ifPresent(e -> stack.addEnchantment(e, 2));
            if (idStr.contains("sword") || idStr.contains("axe")) {
                enchReg.getEntry(Enchantments.SHARPNESS).ifPresent(e -> stack.addEnchantment(e, 2));
            } else if (idStr.contains("pickaxe")) {
                enchReg.getEntry(Enchantments.EFFICIENCY).ifPresent(e -> stack.addEnchantment(e, 3));
            }
        }

        ItemEntity dropped = new ItemEntity(sw, payload.spawnX(), payload.spawnY() + 0.35, payload.spawnZ(), stack);
        dropped.setVelocity(0.0, 0.25, 0.0);
        dropped.setPickupDelay(10);
        sw.spawnEntity(dropped);
        sw.playSound(null, BlockPos.ofFloored(payload.spawnX(), payload.spawnY(), payload.spawnZ()),
                SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.9f, 1.35f);
    }

    private static String tierGateItemId(String id, int tier) {
        if (tier == 1) {
            if (id.contains("netherite_") || id.contains("diamond_") || id.contains("iron_")) {
                return id.replace("netherite_", "stone_").replace("diamond_", "stone_").replace("iron_", "wooden_");
            }
        } else if (tier == 2) {
            if (id.contains("netherite_")) {
                return id.replace("netherite_", "diamond_");
            }
        }
        return id;
    }

    public static void registerClientReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(SketchFeedbackPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    InWorldDrawingManager.onProcessingFinished();
                    var player = context.client().player;
                    if (player != null) {
                        Formatting color = payload.quality() >= 8 ? Formatting.GOLD : (payload.quality() <= 0 ? Formatting.RED : Formatting.WHITE);
                        player.sendMessage(Text.literal("[Карандаш] " + payload.message()).formatted(color), true);
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(InkSplatPayload.ID, (payload, context) ->
                context.client().execute(() -> DoodleWorldClient.triggerInkSplat(payload.durationTicks()))
        );
    }
}
