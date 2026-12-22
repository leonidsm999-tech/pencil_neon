package com.doodleworld.client.renderer;

import com.doodleworld.component.CustomDoodleData;
import com.doodleworld.registry.ModComponents;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

public class DoodleArmorFeatureRenderer
        extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    public DoodleArmorFeatureRenderer(
            FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       AbstractClientPlayerEntity player, float limbAngle, float limbDistance,
                       float tickDelta, float animationProgress, float headYaw, float headPitch) {
        // Cardboard sticker helmet on front & back of head
        ItemStack headStack = player.getEquippedStack(EquipmentSlot.HEAD);
        if (headStack.contains(ModComponents.DOODLE_DATA)) {
            CustomDoodleData data = headStack.get(ModComponents.DOODLE_DATA);
            Identifier tex = data != null ? DoodleItemRenderer.getPlainSketchTexture(data.pixelsBase64()) : null;
            if (tex != null) {
                matrices.push();
                this.getContextModel().head.rotate(matrices);
                renderStickerPair(matrices, vertexConsumers, tex, 0.34f, -0.26f, 0.28f);
                matrices.pop();
            }
        }

        // Cardboard sticker chestplate on front & back of torso
        ItemStack chestStack = player.getEquippedStack(EquipmentSlot.CHEST);
        if (chestStack.contains(ModComponents.DOODLE_DATA)) {
            CustomDoodleData data = chestStack.get(ModComponents.DOODLE_DATA);
            Identifier tex = data != null ? DoodleItemRenderer.getPlainSketchTexture(data.pixelsBase64()) : null;
            if (tex != null) {
                matrices.push();
                this.getContextModel().body.rotate(matrices);
                renderStickerPair(matrices, vertexConsumers, tex, 0.38f, 0.38f, 0.16f);
                matrices.pop();
            }
        }
    }

    private static void renderStickerPair(MatrixStack matrices, VertexConsumerProvider consumers,
                                          Identifier tex, float halfSize, float centerY, float zOffset) {
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        // Front cardboard cutout
        matrices.push();
        matrices.translate(0.0f, centerY, -zOffset);
        MatrixStack.Entry front = matrices.peek();
        vc.vertex(front, -halfSize, halfSize, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(front, 0, 0, -1);
        vc.vertex(front, halfSize, halfSize, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(front, 0, 0, -1);
        vc.vertex(front, halfSize, -halfSize, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(front, 0, 0, -1);
        vc.vertex(front, -halfSize, -halfSize, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(front, 0, 0, -1);
        matrices.pop();

        // Back cardboard cutout
        matrices.push();
        matrices.translate(0.0f, centerY, zOffset);
        MatrixStack.Entry back = matrices.peek();
        vc.vertex(back, -halfSize, halfSize, 0.0f).color(255, 255, 255, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(back, 0, 0, 1);
        vc.vertex(back, halfSize, halfSize, 0.0f).color(255, 255, 255, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(back, 0, 0, 1);
        vc.vertex(back, halfSize, -halfSize, 0.0f).color(255, 255, 255, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(back, 0, 0, 1);
        vc.vertex(back, -halfSize, -halfSize, 0.0f).color(255, 255, 255, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(back, 0, 0, 1);
        matrices.pop();
    }
}
