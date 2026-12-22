package com.doodleworld.mixin;

import com.doodleworld.client.renderer.DoodleItemRenderer;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.registry.ModComponents;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public class ItemRendererMixin {
    @Inject(
            method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IILnet/minecraft/client/render/model/BakedModel;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void doodleworld$renderDrawnItem(ItemStack stack, ModelTransformationMode renderMode, boolean leftHanded,
                                             MatrixStack matrices, VertexConsumerProvider vertexConsumers,
                                             int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (stack == null) return;

        if (stack.contains(ModComponents.DOODLE_DATA)) {
            DoodleItemRenderer.renderDoodleItem(stack, renderMode, leftHanded, matrices, vertexConsumers, overlay, model);
            ci.cancel();
            return;
        }

        // Visually shorten the 3D pencil as its ink wears down!
        if (stack.getItem() instanceof MagicPencilItem pencil
                && (renderMode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND
                || renderMode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
                || renderMode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND
                || renderMode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND)) {
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) MagicPencilItem.getInk(stack) / Math.max(1, pencil.getMaxInk())));
            float lengthScale = 0.45f + 0.55f * ratio;
            matrices.scale(1.0f, lengthScale, 1.0f);
        }
    }
}
