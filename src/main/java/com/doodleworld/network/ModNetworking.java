package com.doodleworld.network;

import com.doodleworld.api.GeminiSketchClient;
import com.doodleworld.api.SketchResult;
import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.registry.ModComponents;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.world.DoodleRaidManager;
import com.doodleworld.world.DoodleStructureBuilder;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.Base64;

public class ModNetworking {
    public static void registerPayloads() {
        PayloadTypeRegistry.playC2S().register(SubmitSketchPayload.ID, SubmitSketchPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SketchFeedbackPayload.ID, SketchFeedbackPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(SubmitSketchPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            var server = context.server();

            GeminiSketchClient.analyzeSketchAsync(payload.pngBytes(), payload.worldMode()).thenAccept(result ->
                    server.execute(() -> handleSketchResult(player, payload, result))
            );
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
                player.sendMessage(Text.literal("Недостаточно грифеля! Нужно: " + cost).formatted(Formatting.RED), true);
                return;
            }
            held.set(ModComponents.PENCIL_INK, ink - cost);
        }

        DoodleRaidManager.recordSketchResult(player, res.quality());

        if (res.quality() <= 0) {
            ServerPlayNetworking.send(player, new SketchFeedbackPayload("Провал! " + res.comment(), 0));
            return;
        }

        // Boss summon if player draws a dragon with Tier 3 Rainbow Pencil
        if (payload.pencilTier() >= 3 && res.id().contains("dragon")) {
            DoodleDragonEntity dragon = new DoodleDragonEntity(ModEntities.DOODLE_DRAGON, player.getServerWorld());
            dragon.refreshPositionAndAngles(player.getX(), player.getY() + 12, player.getZ() + 8, 0, 0);
            player.getServerWorld().spawnEntity(dragon);
            ServerPlayNetworking.send(player, new SketchFeedbackPayload("ТЫ НАРИСОВАЛ БОССА-ДРАКОНА!", 10));
            return;
        }

        if (payload.worldMode() || "s".equals(res.type())) {
            DoodleStructureBuilder.build(player.getServerWorld(), player, res, payload.pngBytes());
            player.getServerWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.PLAYERS, 1.0f, 1.2f);
        } else {
            giveDrawnItem(player, payload, res);
        }

        ServerPlayNetworking.send(player, new SketchFeedbackPayload(res.comment() + " [" + res.quality() + "/10]", res.quality()));
    }

    private static void giveDrawnItem(ServerPlayerEntity player, SubmitSketchPayload payload, SketchResult res) {
        String idStr = tierGateItemId(res.id(), payload.pencilTier());
        Item item = Registries.ITEM.get(Identifier.of("minecraft", idStr));
        if (item == Items.AIR) item = Items.IRON_SWORD;

        ItemStack stack = new ItemStack(item);
        try {
            byte[] compact = GeminiSketchClient.downscaleTo64Grayscale(payload.pngBytes());
            String b64 = Base64.getEncoder().encodeToString(compact);
            stack.set(ModComponents.DOODLE_DATA, new CustomDoodleData(b64, res.quality(), res.comment(), idStr));
        } catch (Exception ignored) {
        }

        if (res.quality() <= 3) {
            stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Кривая каракуля").formatted(Formatting.GRAY));
            if (stack.isDamageable()) {
                stack.set(DataComponentTypes.MAX_DAMAGE, 8);
            }
        } else if (res.quality() >= 8) {
            stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Шедевр!").formatted(Formatting.GOLD, Formatting.BOLD));
            var enchReg = player.getServerWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT);
            enchReg.getEntry(Enchantments.UNBREAKING).ifPresent(e -> stack.addEnchantment(e, 2));
            if (idStr.contains("sword") || idStr.contains("axe")) {
                enchReg.getEntry(Enchantments.SHARPNESS).ifPresent(e -> stack.addEnchantment(e, 2));
            } else if (idStr.contains("pickaxe")) {
                enchReg.getEntry(Enchantments.EFFICIENCY).ifPresent(e -> stack.addEnchantment(e, 3));
            }
        }

        player.giveItemStack(stack);
        player.getServerWorld().playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.8f, 1.3f);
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
                    var player = context.client().player;
                    if (player != null) {
                        Formatting color = payload.quality() >= 8 ? Formatting.GOLD : (payload.quality() <= 0 ? Formatting.RED : Formatting.WHITE);
                        player.sendMessage(Text.literal("[Карандаш] " + payload.message()).formatted(color), true);
                    }
                })
        );
    }
}
