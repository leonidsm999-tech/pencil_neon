package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.entity.DoodleDragonEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public class DoodleDragonRenderer extends EntityRenderer<DoodleDragonEntity> {
    private static final Identifier[] FRAMES = {
            Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_dragon_0.png"),
            Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_dragon_1.png")
    };

    public DoodleDragonRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Identifier getTexture(DoodleDragonEntity entity) {
        return FRAMES[(entity.age / 6) % 2];
    }

    @Override
    public void render(DoodleDragonEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        float erased = entity.getErasedFraction();
        // Phase 1 (0..0.5): wings clip inward! Phase 2 (0.5..1.0): body erases vertically!
        float wingClip = Math.min(1.0f, erased * 2.0f) * 0.34f;
        float bodyRemain = erased <= 0.5f ? 1.0f : Math.max(0.1f, 1.0f - (erased - 0.5f) * 1.8f);

        float halfW = 2.8f * (1.0f - wingClip * 2.0f);
        float uMin = wingClip;
        float uMax = 1.0f - wingClip;
        float bottomY = 1.6f - 3.2f * bodyRemain;
        float vBottom = bodyRemain;

        matrices.push();
        matrices.translate(0.0, 1.6, 0.0);
        matrices.multiply(this.dispatcher.getRotation());
        float wobble = (float) Math.sin((entity.age + tickDelta) * 0.45f) * 6.0f;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(wobble));

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(getTexture(entity)));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int gb = entity.hurtTime > 0 ? 150 : 255;

        vc.vertex(entry, -halfW, bottomY, 0.0f).color(255, gb, gb, 255).texture(uMin, vBottom).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, halfW, bottomY, 0.0f).color(255, gb, gb, 255).texture(uMax, vBottom).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, halfW, 1.6f, 0.0f).color(255, gb, gb, 255).texture(uMax, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -halfW, 1.6f, 0.0f).color(255, gb, gb, 255).texture(uMin, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
