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
              Identifier.of(DoodleWorldMod.MOD_ID, "textures/entity/doodle_zombie_1.png") }
    };

    public DoodleMobRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public Identifier getTexture(DoodleMobEntity entity) {
        int v = Math.abs(entity.getVariant()) % 3;
        int frame = (entity.age / 5) % 2;
        return TEXTURES[v][frame];
    }

    @Override
    public void render(DoodleMobEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        matrices.push();
        matrices.translate(0.0, 1.0, 0.0);
        matrices.multiply(this.dispatcher.getRotation());
        float wobble = (float) Math.sin((entity.age + tickDelta) * 0.6f) * 5.0f;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(wobble));

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(getTexture(entity)));
        MatrixStack.Entry entry = matrices.peek();
        int fullbright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int r = entity.hurtTime > 0 ? 255 : 255;
        int gb = entity.hurtTime > 0 ? 120 : 255;

        vc.vertex(entry, -0.75f, -1.0f, 0.0f).color(r, gb, gb, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.75f, -1.0f, 0.0f).color(r, gb, gb, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, 0.75f, 1.0f, 0.0f).color(r, gb, gb, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);
        vc.vertex(entry, -0.75f, 1.0f, 0.0f).color(r, gb, gb, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(fullbright).normal(entry, 0, 0, 1);

        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
