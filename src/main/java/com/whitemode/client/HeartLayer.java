package com.whitemode.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.whitemode.WhiteMode;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Solid glowing red orb set into the chest, where the heart is. */
final class HeartLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "textures/misc/white.png");

    HeartLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                       float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
        if (!ClientState.get(player.getUUID()).white || player.isInvisible()) return;
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        pose.translate(.07f, .23f, -.135f); // model space: +x is the player's left, -z is the front
        VertexConsumer v = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        ball(v, pose.last(), .08f, 235, 10, 25, 255);
        float pulse = .11f + .012f * (float) Math.sin(age * .25f);
        ball(v, pose.last(), pulse, 255, 50, 50, 70);
        pose.popPose();
    }

    private static void ball(VertexConsumer v, PoseStack.Pose pose, float r, int red, int g, int b, int a) {
        int lat = 8, lon = 12;
        for (int i = 0; i < lat; i++) {
            double p0 = Math.PI * i / lat - Math.PI / 2, p1 = Math.PI * (i + 1) / lat - Math.PI / 2;
            for (int j = 0; j < lon; j++) {
                double y0 = 2 * Math.PI * j / lon, y1 = 2 * Math.PI * (j + 1) / lon;
                double[][] c = {{p0, y0}, {p0, y1}, {p1, y1}, {p1, y0}};
                for (double[] q : c)
                    v.addVertex(pose, (float) (Math.cos(q[0]) * Math.cos(q[1]) * r), (float) (Math.sin(q[0]) * r),
                                    (float) (Math.cos(q[0]) * Math.sin(q[1]) * r))
                            .setColor(red, g, b, a).setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(15728880).setNormal(pose, 0, 1, 0);
            }
        }
    }
}
