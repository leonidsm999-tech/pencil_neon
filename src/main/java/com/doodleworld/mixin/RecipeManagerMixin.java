package com.doodleworld.mixin;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.config.DoodleConfig;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeManager;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.RecipeInput;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(RecipeManager.class)
public class RecipeManagerMixin {
    @Inject(
            method = "getFirstMatch(Lnet/minecraft/recipe/RecipeType;Lnet/minecraft/recipe/input/RecipeInput;Lnet/minecraft/world/World;)Ljava/util/Optional;",
            at = @At("RETURN"),
            cancellable = true
    )
    private <I extends RecipeInput, T extends Recipe<I>> void doodleworld$restrictVanillaCrafting(
            RecipeType<T> type, I input, World world, CallbackInfoReturnable<Optional<RecipeEntry<T>>> cir) {
        if (!DoodleConfig.get().disableVanillaCrafting || type != RecipeType.CRAFTING) return;

        Optional<RecipeEntry<T>> resultOpt = cir.getReturnValue();
        if (resultOpt != null && resultOpt.isPresent()) {
            ItemStack out = resultOpt.get().value().getResult(world.getRegistryManager());
            Identifier id = Registries.ITEM.getId(out.getItem());
            boolean allowed = id.getNamespace().equals(DoodleWorldMod.MOD_ID)
                    || id.getPath().equals("paper")
                    || id.getPath().equals("stick")
                    || id.getPath().equals("crafting_table");
            if (!allowed) {
                cir.setReturnValue(Optional.empty());
            }
        }
    }
}
