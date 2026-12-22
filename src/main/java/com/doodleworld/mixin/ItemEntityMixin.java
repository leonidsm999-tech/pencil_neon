package com.doodleworld.mixin;

import com.doodleworld.registry.ModComponents;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Shadow
    public abstract ItemStack getStack();

    @Inject(method = "tick", at = @At("TAIL"))
    private void doodleworld$paperFloatPhysics(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        ItemStack stack = this.getStack();
        if (stack == null || !stack.contains(ModComponents.DOODLE_DATA)) return;

        if (!self.isOnGround() && !self.isTouchingWater()) {
            Vec3d vel = self.getVelocity();
            if (vel.y < -0.055) {
                double swayX = Math.sin(self.age * 0.18 + self.getId()) * 0.012;
                double swayZ = Math.cos(self.age * 0.15 + self.getId()) * 0.012;
                self.setVelocity(vel.x * 0.92 + swayX, -0.055, vel.z * 0.92 + swayZ);
            }
        }
    }
}
