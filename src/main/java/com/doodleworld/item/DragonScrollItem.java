package com.doodleworld.item;

import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.registry.ModEntities;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

public class DragonScrollItem extends Item {
    public DragonScrollItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!world.isClient) {
            DoodleDragonEntity dragon = new DoodleDragonEntity(ModEntities.DOODLE_DRAGON, world);
            dragon.refreshPositionAndAngles(user.getX(), user.getY() + 12, user.getZ() + 8, 0, 0);
            world.spawnEntity(dragon);
            world.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.HOSTILE, 1.2f, 1.3f);
            user.sendMessage(Text.literal("НАРИСОВАННЫЙ ДРАКОН ПРИЗВАН! Сотри его Ластиком!").formatted(Formatting.DARK_RED, Formatting.BOLD), false);
            if (!user.getAbilities().creativeMode) {
                stack.decrement(1);
            }
        }
        return TypedActionResult.success(stack, world.isClient);
    }
}
