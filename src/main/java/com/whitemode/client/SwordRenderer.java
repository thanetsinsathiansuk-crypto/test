package com.whitemode.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.whitemode.Net;
import com.whitemode.WhiteMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** The sword is real 3D geometry built here: grip at (0,0,0), blade along +Y. */
public class SwordRenderer extends BlockEntityWithoutLevelRenderer {
    static final float TIP = 2.6f;
    private static final ResourceLocation WHITE =
            ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "textures/misc/white.png");

    public SwordRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    static boolean aiming(ClientState.Info i) { return i.action == Net.AIM || i.action == Net.R_LOCK || i.dashing; }

    /** set by the first person hand transform when it has already placed the sword */
    static boolean handPosed;

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(.5f, .5f, .5f);
        switch (ctx) {
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> {
                if (!handPosed) {
                    pose.translate(0, .1f, 0);
                    pose.mulPose(Axis.XP.rotationDegrees(-30));
                    pose.mulPose(Axis.ZP.rotationDegrees(8));
                    pose.scale(.45f, .45f, .45f);
                }
            }
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                var who = ClientState.rendering != null ? ClientState.rendering : Minecraft.getInstance().player;
                if (who != null) {
                    ClientState.Info i = ClientState.get(who.getUUID());
                    if (aiming(i) || i.swingAge < 6)
                        pose.mulPose(Axis.XP.rotationDegrees(-90)); // continue straight out of the raised arm
                    else if (i.guardAnim > 0 && i.guardBack)
                        // across the back, or hanging down behind from over the shoulder
                        pose.mulPose(i.variant % 2 == 0 ? Axis.ZP.rotationDegrees(90) : Axis.XP.rotationDegrees(80));
                }
                pose.scale(.75f, .75f, .75f);
            }
            case GUI -> {
                pose.mulPose(Axis.ZP.rotationDegrees(-45));
                pose.scale(.4f, .4f, .4f);
                pose.translate(0, -1.12f, 0);
            }
            default -> pose.scale(.35f, .35f, .35f);
        }
        draw(pose, buffers, light, overlay);
        pose.popPose();
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer glass = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        PoseStack.Pose p = pose.last();
        // blade: straight double edged, split into glass shards of slightly different clarity
        float[] ys = {.22f, .7f, 1.25f, 1.75f, 2.25f};
        float[] half = {.11f, .105f, .10f, .095f, .09f};
        float[] skew = {0f, .14f, -.12f, .10f, 0f};
        int[] alpha = {120, 85, 135, 75, 110, 95, 140, 80};
        for (int side = -1; side <= 1; side += 2) {
            float ridge = .035f * side;
            for (int i = 0; i + 1 < ys.length; i++) {
                for (int edge = -1; edge <= 1; edge += 2) {
                    int a = alpha[(i * 2 + (edge + 1) / 2 + (side + 1) / 2) % alpha.length];
                    float y0 = ys[i] + (edge > 0 ? skew[i] : 0), y1 = ys[i + 1] + (edge > 0 ? skew[i + 1] : 0);
                    quad(glass, p, light, overlay, 225, 245, 255, a,
                            0, ys[i] - skew[i] / 2, ridge, edge * half[i], y0, 0,
                            edge * half[i + 1], y1, 0, 0, ys[i + 1] - skew[i + 1] / 2, ridge);
                }
                // crack line between shards
                quad(glass, p, light, overlay, 255, 255, 255, 220,
                        -half[i + 1], ys[i + 1], .037f * side, 0, ys[i + 1] - skew[i + 1] / 2, .037f * side,
                        half[i + 1], ys[i + 1] + skew[i + 1], .037f * side, 0, ys[i + 1] - skew[i + 1] / 2 + .012f, .037f * side);
            }
            tri(glass, p, light, overlay, 110, -half[4], 2.25f, 0, 0, 2.25f, ridge, 0, TIP, 0);
            tri(glass, p, light, overlay, 150, half[4], 2.25f, 0, 0, 2.25f, ridge, 0, TIP, 0);
        }
        // bright thin cutting edges
        for (int s = -1; s <= 1; s += 2) {
            quad(glass, p, light, overlay, 255, 255, 255, 230,
                    s * .11f, .22f, 0, s * .09f, 2.25f, 0, s * .078f, 2.25f, .006f, s * .097f, .22f, .006f);
            quad(glass, p, light, overlay, 255, 255, 255, 230,
                    s * .09f, 2.25f, 0, 0, TIP, 0, 0, TIP - .03f, .006f, s * .075f, 2.25f, .006f);
        }
        // wing-like shards at the base (no cross guard)
        for (int s = -1; s <= 1; s += 2) {
            tri(glass, p, light, overlay, 150, s * .05f, .20f, 0, s * .42f, .56f, .01f, s * .10f, .40f, 0);
            tri(glass, p, light, overlay, 115, s * .06f, .17f, .01f, s * .36f, .30f, 0, s * .12f, .28f, .02f);
            tri(glass, p, light, overlay, 90, s * .04f, .15f, 0, s * .27f, .09f, -.01f, s * .13f, .21f, 0);
            tri(glass, p, light, overlay, 130, s * .09f, .34f, -.01f, s * .24f, .72f, 0, s * .11f, .55f, .01f);
        }
        // long plain grip
        box(glass, p, light, overlay, 215, 230, 240, 190, .032f, -.42f, .15f);
        // glowing red orb
        VertexConsumer glow = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
        octahedron(glow, p, overlay, .065f, .2f, 255, 20, 30, 255);
        float pulse = .095f + .012f * (float) Math.sin(System.currentTimeMillis() / 150.0);
        octahedron(glow, p, overlay, pulse, .2f, 255, 40, 40, 80);
    }

    private static void vertex(VertexConsumer v, PoseStack.Pose p, int light, int overlay, int r, int g, int b, int a, float x, float y, float z) {
        v.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(.5f, .5f).setOverlay(overlay).setLight(light).setNormal(p, 0, 1, 0);
    }

    private static void quad(VertexConsumer v, PoseStack.Pose p, int light, int overlay, int r, int g, int b, int a, float... c) {
        for (int i = 0; i < 4; i++) vertex(v, p, light, overlay, r, g, b, a, c[i * 3], c[i * 3 + 1], c[i * 3 + 2]);
    }

    private static void tri(VertexConsumer v, PoseStack.Pose p, int light, int overlay, int a,
                            float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3) {
        quad(v, p, light, overlay, 232, 248, 255, a, x1, y1, z1, x2, y2, z2, x3, y3, z3, x3, y3, z3);
    }

    private static void box(VertexConsumer v, PoseStack.Pose p, int light, int overlay, int r, int g, int b, int a, float h, float y0, float y1) {
        float[][] c = {{-h, -h}, {h, -h}, {h, h}, {-h, h}};
        for (int i = 0; i < 4; i++) {
            float[] m = c[i], n = c[(i + 1) % 4];
            quad(v, p, light, overlay, r, g, b, a, m[0], y0, m[1], n[0], y0, n[1], n[0], y1, n[1], m[0], y1, m[1]);
        }
    }

    private static void octahedron(VertexConsumer v, PoseStack.Pose p, int overlay, float s, float y, int r, int g, int b, int a) {
        float[][] c = {{s, 0}, {0, s}, {-s, 0}, {0, -s}};
        for (int i = 0; i < 4; i++) {
            float[] m = c[i], n = c[(i + 1) % 4];
            for (int d = -1; d <= 1; d += 2)
                quad(v, p, 15728880, overlay, r, g, b, a, m[0], y, m[1], n[0], y, n[1], 0, y + d * s, 0, 0, y + d * s, 0);
        }
    }
}
