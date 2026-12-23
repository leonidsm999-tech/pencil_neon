package com.doodleworld.item;

import com.doodleworld.entity.DoodlePlaneEntity;
import com.doodleworld.registry.ModEntities;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

public class PaperAirplaneItem extends Item {
    public PaperAirplaneItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!world.isClient) {
            Vec3d eye = user.getCameraPosVec(1.0f);
            Vec3d look = user.getRotationVec(1.0f).normalize();
            Vec3d spawnPos = eye.add(look.multiply(1.8));

            DoodlePlaneEntity plane = new DoodlePlaneEntity(ModEntities.DOODLE_PLANE, world);
            plane.setPlayerOwned(true, user.getUuid());
            plane.refreshPositionAndAngles(spawnPos.x, spawnPos.y - 0.3, spawnPos.z, user.getYaw(), user.getPitch());
            plane.launchInDirection(look);
            world.spawnEntity(plane);

            world.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_PHANTOM_FLAP, SoundCategory.PLAYERS, 0.9f, 1.6f);
            if (!user.getAbilities().creativeMode) {
                stack.decrement(1);
            }
        }
        user.getItemCooldownManager().set(this, 12);
        return TypedActionResult.success(stack, world.isClient);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.literal("ПКМ — запустить бумажный самолётик во врагов").formatted(Formatting.GRAY));
    }
}
