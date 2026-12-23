package com.doodleworld.item;

import com.doodleworld.registry.ModComponents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.StackReference;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ClickType;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.world.World;

import java.util.List;

public class MagicPencilItem extends Item {
    public static final int MODE_ITEM = 0;
    public static final int MODE_WORLD = 1;
    public static final int MODE_COMBAT = 2;

    private final int tier;

    public MagicPencilItem(Settings settings, int tier) {
        super(settings);
        this.tier = tier;
    }

    public int getTier() {
        return tier;
    }

    public int getMaxInk() {
        return switch (tier) {
            case 1 -> 100;
            case 2 -> 250;
            default -> 500;
        };
    }

    public static int getInk(ItemStack stack) {
        return stack.getOrDefault(ModComponents.PENCIL_INK, 0);
    }

    public static int getMode(ItemStack stack) {
        if (stack.contains(ModComponents.PENCIL_MODE)) {
            return Math.floorMod(stack.getOrDefault(ModComponents.PENCIL_MODE, MODE_ITEM), 3);
        }
        return stack.getOrDefault(ModComponents.WORLD_MODE, false) ? MODE_WORLD : MODE_ITEM;
    }

    public static void setMode(ItemStack stack, int mode) {
        int m = Math.floorMod(mode, 3);
        stack.set(ModComponents.PENCIL_MODE, m);
        stack.set(ModComponents.WORLD_MODE, m == MODE_WORLD);
    }

    public static boolean isWorldMode(ItemStack stack) {
        return getMode(stack) == MODE_WORLD;
    }

    public static boolean isCombatMode(ItemStack stack) {
        return getMode(stack) == MODE_COMBAT;
    }

    public static int getFuelValue(ItemStack fuel, int tier) {
        if (fuel.isOf(Items.COAL) || fuel.isOf(Items.CHARCOAL)) return 10;
        if (fuel.isOf(Items.INK_SAC) || fuel.isOf(Items.BLACK_DYE)) return 15;
        if (tier >= 2 && (fuel.isOf(Items.LAPIS_LAZULI) || fuel.isOf(Items.REDSTONE))) return 25;
        if (tier >= 3 && fuel.isOf(Items.GLOW_INK_SAC)) return 40;
        return 0;
    }

    @Override
    public int getMaxUseTime(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public UseAction getUseAction(ItemStack stack) {
        return UseAction.NONE;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);

        Hand otherHand = hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
        ItemStack offhand = user.getStackInHand(otherHand);
        int fuelVal = getFuelValue(offhand, tier);
        if (fuelVal > 0 && getInk(stack) < getMaxInk()) {
            if (!world.isClient) {
                int newInk = Math.min(getMaxInk(), getInk(stack) + fuelVal);
                stack.set(ModComponents.PENCIL_INK, newInk);
                if (!user.getAbilities().creativeMode) {
                    offhand.decrement(1);
                }
                user.sendMessage(Text.literal("Грифель пополнен: " + newInk + "/" + getMaxInk()).formatted(Formatting.GRAY), true);
            }
            user.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.8f, 1.2f);
            return TypedActionResult.success(stack, world.isClient);
        }

        if (getInk(stack) <= 0 && !user.getAbilities().creativeMode) {
            if (!world.isClient) {
                user.sendMessage(Text.literal("Грифель кончился! Заправь углём/чернилами.")
                        .formatted(Formatting.RED), true);
            }
            return TypedActionResult.fail(stack);
        }

        user.setCurrentHand(hand);
        return TypedActionResult.consume(stack);
    }

    @Override
    public boolean onClicked(ItemStack stack, ItemStack otherStack, Slot slot, ClickType clickType, PlayerEntity player, StackReference cursorStackReference) {
        if (clickType == ClickType.RIGHT && !otherStack.isEmpty()) {
            int fuelVal = getFuelValue(otherStack, tier);
            int cur = getInk(stack);
            if (fuelVal > 0 && cur < getMaxInk()) {
                stack.set(ModComponents.PENCIL_INK, Math.min(getMaxInk(), cur + fuelVal));
                otherStack.decrement(1);
                player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.7f, 1.2f);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isItemBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getItemBarStep(ItemStack stack) {
        return Math.round(13.0f * getInk(stack) / Math.max(1, getMaxInk()));
    }

    @Override
    public int getItemBarColor(ItemStack stack) {
        return switch (tier) {
            case 1 -> 0x222222;
            case 2 -> 0x4488FF;
            default -> 0xFF44CC;
        };
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        int m = getMode(stack);
        String modeName = switch (m) {
            case MODE_WORLD -> "Мир / Постройки / Друзья";
            case MODE_COMBAT -> "БОЁВКА (быстрые жесты)";
            default -> "Предметы";
        };
        Formatting modeColor = switch (m) {
            case MODE_WORLD -> Formatting.AQUA;
            case MODE_COMBAT -> Formatting.RED;
            default -> Formatting.YELLOW;
        };
        tooltip.add(Text.literal("Грифель: " + getInk(stack) + " / " + getMaxInk()).formatted(Formatting.GRAY));
        tooltip.add(Text.literal("Режим: " + modeName).formatted(modeColor));
        tooltip.add(Text.literal("ПКМ — рисовать | [R] — сменить режим | [K] — API").formatted(Formatting.DARK_GRAY));
        if (m == MODE_COMBAT) {
            tooltip.add(Text.literal("Жесты: X (удар), O (клетка), Зигзаг (молния), Черта (щит), V (батут)").formatted(Formatting.GRAY));
        } else {
            tooltip.add(Text.literal("[G] — создать | [X] — стереть | Shift+Колёсико — дистанция").formatted(Formatting.DARK_GRAY));
        }
    }
}
