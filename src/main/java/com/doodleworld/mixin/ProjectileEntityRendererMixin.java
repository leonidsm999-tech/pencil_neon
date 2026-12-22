package com.doodleworld.mixin;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.registry.ModComponents;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.ProjectileEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ProjectileEntityRenderer.class)
public class ProjectileEntityRendererMixin {
    @Unique
    private static final Identifier PAPER_ARROW_TEX =
            Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_arrow.png");

    @Inject(
            method = "render(Lnet/minecraft/entity/projectile/PersistentProjectileEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void doodleworld$renderPaperArrow(PersistentProjectileEntity entity, float yaw, float tickDelta,
                                              MatrixStack matrices, VertexConsumerProvider consumers,
                                              int light, CallbackInfo ci) {
        boolean isDoodleArrow = entity.getCommandTags().contains("doodle_arrow");
        if (!isDoodleArrow && entity.getOwner() instanceof PlayerEntity p) {
            if (p.getMainHandStack().contains(ModComponents.DOODLE_DATA)
                    || p.getOffHandStack().contains(ModComponents.DOODLE_DATA)) {
                isDoodleArrow = true;
            }
        }
        if (!isDoodleArrow) return;

        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(MathHelper.lerp(tickDelta, entity.prevYaw, entity.getYaw()) - 90.0F));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(MathHelper.lerp(tickDelta, entity.prevPitch, entity.getPitch())));
        float shake = (float) entity.shake - tickDelta;
        if (shake > 0.0F) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-MathHelper.sin(shake * 3.0F) * shake));
        }

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(PAPER_ARROW_TEX));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        // Flat paper cutout arrow (crossed horizontal & vertical planes so visible from all angles)
        for (int pass = 0; pass < 2; pass++) {
            matrices.push();
            if (pass == 1) matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0F));
            MatrixStack.Entry e = matrices.peek();
            vc.vertex(e, -0.5f, -0.18f, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 0, 1);
            vc.vertex(e, 0.5f, -0.18f, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 0, 1);
            vc.vertex(e, 0.5f, 0.18f, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 0, 1);
            vc.vertex(e, -0.5f, 0.18f, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(e, 0, 0, 1);
            matrices.pop();
        }

        matrices.pop();
        ci.cancel();
    }
}
