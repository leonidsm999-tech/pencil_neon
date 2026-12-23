package com.doodleworld.client.renderer;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.entity.DoodleMobEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public class DoodleMobRenderer extends EntityRenderer<DoodleMobEntity> {
    private static final Identifier[][] TEXTURES = {
            { Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_double_0.png"),
              Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_double_1.png") },
            { Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_creeper_0.png"),
              Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_creeper_1.png") },
            { Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_zombie_0.png"),
              Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_zombie_1.png") },
            { Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_sketchboss_0.png"),
              Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_sketchboss_1.png") }
    };

    public DoodleMobRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Identifier getTexture(DoodleMobEntity entity) {
        int v = Math.floorMod(entity.getVariant(), 4);
        int frame = (entity.age / 5) % 2;
        return TEXTURES[v][frame];
    }

    @Override
    public void render(DoodleMobEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        boolean isBoss = entity.getVariant() == 3;
        float scale = isBoss ? 1.65f : 1.0f;

        float topClip = entity.getErasedTopFraction() * 0.45f;
        float bottomClip = entity.getErasedBottomFraction() * 0.45f;
        float vTop = topClip;
        float vBottom = Math.max(vTop + 0.08f, 1.0f - bottomClip);

        float topY = (1.0f - 2.0f * vTop) * scale;
        float bottomY = (1.0f - 2.0f * vBottom) * scale;
        float halfW = 0.75f * scale;

        matrices.push();
        matrices.translate(0.0, 1.0 * scale, 0.0);
        matrices.multiply(this.dispatcher.getRotation());
        float wobbleAmp = (topClip > 0.15f || bottomClip > 0.15f) ? 14.0f : (isBoss ? 7.5f : 5.0f);
        float wobble = (float) Math.sin((entity.age + tickDelta) * 0.65f) * wobbleAmp;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(wobble));

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(getTexture(entity)));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int gb = entity.hurtTime > 0 ? 150 : 255;

        vc.vertex(entry, -halfW, bottomY, 0.0f).color(255, gb, gb, 255).texture(0, vBottom).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, halfW, bottomY, 0.0f).color(255, gb, gb, 255).texture(1, vBottom).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, halfW, topY, 0.0f).color(255, gb, gb, 255).texture(1, vTop).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -halfW, topY, 0.0f).color(255, gb, gb, 255).texture(0, vTop).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
