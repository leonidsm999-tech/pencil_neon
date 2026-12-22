package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.entity.DoodleFriendEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public class DoodleFriendRenderer extends EntityRenderer<DoodleFriendEntity> {
    private static final Identifier FALLBACK = Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_double_0.png");

    public DoodleFriendRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Identifier getTexture(DoodleFriendEntity entity) {
        Identifier custom = DoodleItemRenderer.getPlainSketchTexture(entity.getPixelsBase64());
        return custom != null ? custom : FALLBACK;
    }

    @Override
    public void render(DoodleFriendEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        boolean angry = entity.isAngry();
        boolean staying = entity.getCommandMode() == DoodleFriendEntity.MODE_STAY && !angry;

        matrices.push();
        float hop = staying ? 0.0f : (float) Math.abs(Math.sin((entity.age + tickDelta) * (angry ? 0.55f : 0.25f))) * (angry ? 0.18f : 0.11f);
        matrices.translate(0.0, 1.0 + hop, 0.0);
        matrices.multiply(this.dispatcher.getRotation());

        float wobble = staying ? 0.0f : (float) Math.sin((entity.age + tickDelta) * (angry ? 0.95f : 0.35f)) * (angry ? 10.0f : 4.5f);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(wobble));

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(getTexture(entity)));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int gb = (entity.hurtTime > 0 || angry) ? 145 : 255;

        vc.vertex(entry, -0.85f, -1.0f, 0.0f).color(255, gb, gb, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.85f, -1.0f, 0.0f).color(255, gb, gb, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.85f, 1.0f, 0.0f).color(255, gb, gb, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.85f, 1.0f, 0.0f).color(255, gb, gb, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
