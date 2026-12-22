package com.doodleworld.mixin;

import com.doodleworld.registry.ModComponents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemUsage.class)
public class ItemUsageMixin {
    @Inject(
            method = "exchangeStack(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/item/ItemStack;Z)Lnet/minecraft/item/ItemStack;",
            at = @At("HEAD")
    )
    private static void doodleworld$preserveDoodleOnExchange(ItemStack inputStack, PlayerEntity player,
                                                             ItemStack outputStack, boolean creativeOverride,
                                                             CallbackInfoReturnable<ItemStack> cir) {
        if (inputStack != null && outputStack != null
                && inputStack.contains(ModComponents.DOODLE_DATA)
                && !outputStack.contains(ModComponents.DOODLE_DATA)) {
            outputStack.set(ModComponents.DOODLE_DATA, inputStack.get(ModComponents.DOODLE_DATA));
        }
    }
}
