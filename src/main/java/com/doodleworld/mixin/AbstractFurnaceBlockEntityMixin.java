package com.doodleworld.mixin;

import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.registry.ModComponents;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractFurnaceBlockEntity.class)
public class AbstractFurnaceBlockEntityMixin {
    @Unique
    private static final ThreadLocal<CustomDoodleData> DOODLE_INPUT_DATA = new ThreadLocal<>();
    @Unique
    private static final ThreadLocal<Integer> DOODLE_PREV_OUT_COUNT = new ThreadLocal<>();

    @Inject(method = "tick", at = @At("HEAD"))
    private static void doodleworld$beforeFurnaceTick(World world, BlockPos pos, BlockState state,
                                                      AbstractFurnaceBlockEntity blockEntity, CallbackInfo ci) {
        ItemStack in = blockEntity.getStack(0);
        if (!in.isEmpty() && in.contains(ModComponents.DOODLE_DATA)) {
            DOODLE_INPUT_DATA.set(in.get(ModComponents.DOODLE_DATA));
            DOODLE_PREV_OUT_COUNT.set(blockEntity.getStack(2).getCount());
        } else {
            DOODLE_INPUT_DATA.remove();
            DOODLE_PREV_OUT_COUNT.remove();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private static void doodleworld$afterFurnaceTick(World world, BlockPos pos, BlockState state,
                                                     AbstractFurnaceBlockEntity blockEntity, CallbackInfo ci) {
        CustomDoodleData data = DOODLE_INPUT_DATA.get();
        Integer prevCount = DOODLE_PREV_OUT_COUNT.get();
        DOODLE_INPUT_DATA.remove();
        DOODLE_PREV_OUT_COUNT.remove();

        if (data != null && prevCount != null) {
            ItemStack out = blockEntity.getStack(2);
            if (!out.isEmpty() && out.getCount() > prevCount && !out.contains(ModComponents.DOODLE_DATA)) {
                out.set(ModComponents.DOODLE_DATA, data);
            }
        }
    }
}
