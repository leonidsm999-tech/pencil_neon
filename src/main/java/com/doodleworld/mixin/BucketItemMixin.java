package com.doodleworld.mixin;

import com.doodleworld.registry.ModComponents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BucketItem;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
public class BucketItemMixin {
    @Inject(method = "getEmptiedStack", at = @At("RETURN"))
    private static void doodleworld$preserveDoodleOnEmpty(ItemStack stack, PlayerEntity player,
                                                          CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (stack != null && result != null
                && stack.contains(ModComponents.DOODLE_DATA)
                && !result.contains(ModComponents.DOODLE_DATA)) {
            result.set(ModComponents.DOODLE_DATA, stack.get(ModComponents.DOODLE_DATA));
        }
    }
}
