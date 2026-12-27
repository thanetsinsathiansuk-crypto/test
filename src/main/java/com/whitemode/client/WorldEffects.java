package com.whitemode.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.whitemode.Net;
import com.whitemode.WhiteMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.*;

/**
 * Every 3D effect. Drawn in two passes: "solid" (normal transparency, visible against a bright sky)
 * and "glow" (additive light).
 */
final class WorldEffects {
    private static final class Effect {
        final Net.Fx fx;
        int age;
        Effect(Net.Fx fx) { this.fx = fx; }

        int life() {
            return switch (fx.kind()) {
                case Net.FX_SLASH -> 40;
                case Net.FX_THRUST -> fx.size() > 1 ? 58 : 52;
                case Net.FX_LASER -> 6;
                case Net.FX_FLURRY -> 10;
                case Net.FX_FLASH -> 40;
                case Net.FX_DASH -> 18;
                case Net.FX_TURN -> 12;
                case Net.FX_DEATH -> 50;
                case Net.FX_PUNCH -> 20;
                case Net.FX_STAB -> 12;
                case Net.FX_NOVA -> 220;
                default -> 6;
            };
        }
    }

    /** A glass bead of light that stays where it was born. */
    private static final class Orb {
        Vec3 pos, velocity;
        final int life;
        final double size;
        int age;
        Orb(Vec3 pos, Vec3 velocity, int life, double size) { this.pos = pos; this.velocity = velocity; this.life = life; this.size = size; }
    }

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "textures/misc/white.png");
    private static final List<Effect> ACTIVE = new ArrayList<>();
    private static final List<Orb> ORBS = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static VertexConsumer out;
    private static Matrix4f matrix;
    private static boolean solid;

    // camera of the last frame, for drawing markers on the HUD
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    static float shake;
    static int crackTicks;

    static void clear() { ACTIVE.clear(); ORBS.clear(); shake = 0; crackTicks = 0; }

    static void aura(Vec3 around) {
        Vec3 pos = around.add((RANDOM.nextDouble() - .5) * 1.7, RANDOM.nextDouble() * 2.1, (RANDOM.nextDouble() - .5) * 1.7);
        ORBS.add(new Orb(pos, new Vec3(0, .006, 0), 30 + RANDOM.nextInt(20), .035 + RANDOM.nextDouble() * .065));
    }

    private static void burst(Vec3 at, int count, double speed) {
        for (int i = 0; i < count; i++) {
            Vec3 v = new Vec3(RANDOM.nextGaussian(), RANDOM.nextGaussian(), RANDOM.nextGaussian()).normalize()
                    .scale(speed * (.2 + RANDOM.nextDouble()));
            ORBS.add(new Orb(at, v, 50 + RANDOM.nextInt(60), .08 + RANDOM.nextDouble() * .2));
        }
    }

    static void add(Net.Fx fx, boolean mine) {
        ACTIVE.add(new Effect(fx));
        if (fx.kind() == Net.FX_DEATH) burst(fx.origin(), 700, .75);
        if (fx.kind() == Net.FX_STAB && mine) crackTicks = 30;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        float power = switch (fx.kind()) {
            case Net.FX_NOVA -> 9;
            case Net.FX_THRUST -> fx.size() > 1 ? 5 : 2.8f;
            case Net.FX_SLASH, Net.FX_STAB, Net.FX_DEATH -> 3;
            case Net.FX_PUNCH -> 2.5f;
            case Net.FX_DASH, Net.FX_TURN -> 1.4f;
            case Net.FX_FLURRY -> .8f;
            default -> 0;
        };
        double range = fx.kind() == Net.FX_NOVA ? 1000 : 96;
        if (mine || player.position().distanceTo(fx.origin()) < range) shake = Math.max(shake, power);
    }

    static void tick() {
        ACTIVE.removeIf(e -> ++e.age > e.life());
        ORBS.removeIf(o -> {
            o.pos = o.pos.add(o.velocity);
            o.velocity = o.velocity.scale(.93);
            return ++o.age > o.life;
        });
        shake *= .85f;
        if (shake < .05f) shake = 0;
        if (crackTicks > 0) crackTicks--;
    }

    /** Screen position (GUI pixels) of a world point, or null when behind the camera. */
    static float[] project(Vec3 p, int width, int height) {
        Vec3 r = p.subtract(camera);
        Vector4f v = new Vector4f((float) r.x, (float) r.y, (float) r.z, 1);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w <= .05f) return null;
        return new float[]{(v.x / v.w * .5f + .5f) * width, (.5f - v.y / v.w * .5f) * height};
    }

    /** Where the bright red point of the R skill user sits, while the explosion lasts. */
    static List<Vec3> novaCores() {
        List<Vec3> cores = new ArrayList<>();
        for (Effect e : ACTIVE)
            if (e.fx.kind() == Net.FX_NOVA && e.age < 170) cores.add(e.fx.origin().add(e.fx.dirs().get(0)));
        return cores;
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        camera = cam;
        VIEW.set(event.getModelViewMatrix());
        PROJECTION.set(event.getProjectionMatrix());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        matrix = pose.last().pose();
        var buffers = mc.renderBuffers().bufferSource();
        RenderType[] types = {RenderType.entityTranslucentEmissive(TEXTURE), RenderType.lightning()};
        for (int pass = 0; pass < 2; pass++) {
            solid = pass == 0;
            out = buffers.getBuffer(types[pass]);
            for (Effect e : ACTIVE) draw(e, e.age + partial);
            for (Orb o : ORBS) orb(o, partial);
            trails(partial);
            lockMarker(partial);
            buffers.endBatch(types[pass]);
        }
        pose.popPose();
    }

    private static void orb(Orb o, float partial) {
        Vec3 at = o.pos.add(o.velocity.scale(partial));
        double fade = Math.min(1, (o.life - o.age) / 12.0);
        if (solid) {
            sphere(at, o.size, 5, 8, 225, 242, 255, (int) (105 * fade));
            sphere(at, o.size * .4, 4, 6, 255, 255, 255, (int) (245 * fade));
        } else {
            sphere(at, o.size * 1.5, 5, 8, 200, 230, 255, (int) (60 * fade));
        }
    }

    private static double ease(double p) {
        p = Math.max(0, Math.min(1, p));
        return 1 - (1 - p) * (1 - p) * (1 - p);
    }

    /** A 3D shock ring: fast and dense at first, then slower and fainter. */
    private static void shock(Vec3 at, Vec3 axis, double maxRadius, double age, double life, int r, int g, int b) {
        if (age < 0 || age >= life) return;
        double p = age / life;
        double radius = .6 + maxRadius * ease(p);
        int alpha = (int) (255 * (1 - p) * (1 - p * .4));
        if (solid) torus(at, axis, radius, .25 + radius * .018, r, g, b, alpha);
        else {
            torus(at, axis, radius, .5 + radius * .04, r, g, b, alpha / 3);
            ring(at, axis, radius * .8, radius * .2, r, g, b, 0, alpha / 4);
        }
    }

    private static void draw(Effect e, float t) {
        Vec3 o = e.fx.origin();
        List<Vec3> dirs = e.fx.dirs();
        Vec3 d = dirs.isEmpty() ? new Vec3(0, 1, 0) : dirs.get(0);
        double fade = Math.max(0, 1 - t / e.life());
        float size = e.fx.size();
        switch (e.fx.kind()) {
            case Net.FX_SLASH -> {
                double front = 200 * Math.min(1, t / 8);
                double back = Math.max(1.5, front - 60);
                int a = (int) (230 * fade);
                for (int i = 0; i + 1 < dirs.size(); i++) {
                    Vec3 x = dirs.get(i), y = dirs.get(i + 1);
                    Vec3 p = o.add(x.scale(front)), q = o.add(y.scale(front));
                    Vec3 up = new Vec3(0, size + (t * .12), 0); // the rift keeps opening
                    quad(p.subtract(up), q.subtract(up), q, p, 255, 255, 255, 0, a);
                    quad(p, q, q.add(up), p.add(up), 255, 255, 255, a, 0);
                    if (!solid) quad(o.add(x.scale(back)), o.add(y.scale(back)), q, p, 200, 230, 255, 0, a / 2);
                }
            }
            case Net.FX_THRUST -> {
                double range = 300 * size, duration = size > 1 ? 16 : 10;
                if (t <= duration) { // the bullet: long pointed spindle
                    double tip = range * t / duration;
                    double tail = Math.max(1, tip - 50 * size);
                    Vec3 from = o.add(d.scale(tail));
                    double length = Math.max(2, tip - tail);
                    if (solid) spindle(from, d, length, 2.5 * size, .5 * size, 255, 255, 255, 255);
                    else {
                        spindle(from, d, length, 3.3 * size, .6 * size, 255, 255, 255, 255);
                        spindle(from, d, length, 5.5 * size, .8 * size, 225, 240, 255, 110);
                    }
                }
                double[] at = {4, 25, 60, 115, 180, 250, 300};
                for (int k = 0; k < at.length; k++) {
                    double passed = duration * at[k] / 300;
                    shock(o.add(d.scale(at[k] * size)), d, (28 + k * 4) * size, t - passed, 40, 240, 248, 255);
                }
            }
            case Net.FX_LASER -> {
                Vec3 from = o.add(d.scale(1.2)).subtract(0, .12, 0);
                if (solid) beam(from, d, size, .22, 255, 0, 20, 255);
                else beam(from, d, size, .45, 255, 20, 30, 200);
            }
            case Net.FX_FLURRY -> {
                double front = 30 * Math.min(1, t / 6);
                int n = dirs.size() - 1;
                for (int i = 0; i < n; i++) {
                    double w0 = 1.5 * Math.sin(Math.PI * i / n), w1 = 1.5 * Math.sin(Math.PI * (i + 1) / n);
                    Vec3 x = dirs.get(i), y = dirs.get(i + 1);
                    int a = (int) (255 * Math.min(1, fade * 1.8));
                    quad(o.add(x.scale(Math.max(1, front - w0 * 2))), o.add(y.scale(Math.max(1, front - w1 * 2))),
                            o.add(y.scale(front + w1 * .3)), o.add(x.scale(front + w0 * .3)), 255, 255, 255, solid ? 0 : a / 3, a);
                }
            }
            case Net.FX_FLASH -> {
                for (int k = 0; k < 3; k++) shock(o, d, 90 * size * (1 - k * .2), t - k * 3, 34, 255, 20, 35);
                if (t < 12) {
                    double r = .3 + t * .12;
                    sphere(o, r, 8, 12, 255, 30, 40, (int) (220 * (1 - t / 12)));
                }
            }
            case Net.FX_DASH -> {
                for (int k = 0; k < 3; k++) shock(o.add(d.scale(k * 2.5)), d, 12 - k * 2, t - k, 15, 235, 245, 255);
                if (size > 1) shock(o.subtract(0, .9, 0), new Vec3(0, 1, 0), 10, t, 16, 255, 255, 255);
            }
            case Net.FX_TURN -> {
                shock(o, d, 10, t, 12, 255, 255, 255);
                shock(o, d.add(0, 1, 0).normalize(), 7, t - 1, 10, 220, 240, 255);
            }
            case Net.FX_DEATH -> {
                for (int k = 0; k < 3; k++) shock(o, new Vec3(k == 1 ? 1 : 0, k == 0 ? 1 : 0, k == 2 ? 1 : 0), 22, t - k * 3, 34, 255, 255, 255);
                if (!solid && t < 30) cylinder(o.subtract(0, 1, 0), new Vec3(0, 1, 0), 80, .9 * (1 - t / 30), 255, 255, 255, 220);
                if (t < 20) sphere(o, .5 + 6 * ease(t / 20), 10, 16, 255, 255, 255, (int) (160 * (1 - t / 20)));
            }
            case Net.FX_PUNCH -> {
                sphere(o, 1 + 9 * ease(t / 10), 10, 18, 255, 255, 255, (int) (190 * fade * fade));
                shock(o, d, 22, t, 20, 240, 248, 255);
            }
            case Net.FX_STAB -> {
                shock(o, d, 14, t, 12, 255, 40, 50);
                sphere(o, .4 + t * .25, 8, 12, 255, 40, 40, (int) (200 * fade));
            }
            case Net.FX_NOVA -> {
                double p = Math.min(1, t / 160.0);
                double radius = 1 + size * ease(p);
                double out2 = Math.min(1, (e.life() - t) / 60.0);
                int a = (int) ((245 * Math.pow(1 - p, 1.6) + 45) * out2);
                if (solid) sphere(o, radius, 22, 44, 255, 255, 255, a);
                else sphere(o, radius * 1.03, 18, 36, 225, 240, 255, a / 3);
                shock(o, new Vec3(0, 1, 0), size * 1.5, t, 190, 255, 255, 255);
                shock(o, new Vec3(.45, 1, 0).normalize(), size * 1.2, t - 5, 180, 235, 245, 255);
                shock(o, new Vec3(0, 1, .45).normalize(), size * 1.2, t - 10, 180, 235, 245, 255);
            }
            default -> {
                shock(o, d, 2, t, 6, 220, 240, 255);
                if (!solid) ring(o, d, 0, .4 + t * .1, 220, 240, 255, (int) (90 * fade), 0);
            }
        }
    }

    private static void trails(float partial) {
        var level = Minecraft.getInstance().level;
        for (var entry : ClientState.all()) {
            var player = level.getPlayerByUUID(entry.getKey());
            if (player == null || entry.getValue().trail.size() < 2) continue;
            Vec3 eye = player.getEyePosition(partial);
            Vec3 prev = null;
            int i = 0, n = entry.getValue().trail.size();
            for (Vec3 dir : entry.getValue().trail) {
                if (prev != null) {
                    int a = 150 * i / n;
                    quad(eye.add(prev.scale(1.2)), eye.add(dir.scale(1.2)), eye.add(dir.scale(3.4)), eye.add(prev.scale(3.4)),
                            225, 240, 255, 0, a);
                }
                prev = dir;
                i++;
            }
        }
    }

    private static void lockMarker(float partial) {
        ClientState.Info i = ClientState.local();
        var level = Minecraft.getInstance().level;
        if (!i.locked || level == null) return;
        double spin = (level.getGameTime() + partial) * .15;
        torus(i.lockPos, new Vec3(Math.cos(spin), .4, Math.sin(spin)).normalize(), 1.5, .07, 255, 20, 30, 230);
        torus(i.lockPos, new Vec3(0, 1, 0), 1.9, .07, 255, 255, 255, 180);
    }

    // ---- shapes ----
    private static Vec3[] basis(Vec3 d) {
        Vec3 u = d.cross(new Vec3(0, 1, 0));
        u = u.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : u.normalize();
        return new Vec3[]{u, u.cross(d).normalize()};
    }

    private static Vec3 around(Vec3 c, Vec3[] b, double angle, double r) {
        return c.add(b[0].scale(Math.cos(angle) * r)).add(b[1].scale(Math.sin(angle) * r));
    }

    private static void sphere(Vec3 c, double r, int lat, int lon, int red, int g, int b, int a) {
        if (a <= 0) return;
        for (int i = 0; i < lat; i++) {
            double p0 = Math.PI * i / lat - Math.PI / 2, p1 = Math.PI * (i + 1) / lat - Math.PI / 2;
            for (int j = 0; j < lon; j++) {
                double y0 = 2 * Math.PI * j / lon, y1 = 2 * Math.PI * (j + 1) / lon;
                quad(point(c, r, p0, y0), point(c, r, p0, y1), point(c, r, p1, y1), point(c, r, p1, y0), red, g, b, a, a);
            }
        }
    }

    private static Vec3 point(Vec3 c, double r, double pitch, double yaw) {
        return c.add(Math.cos(pitch) * Math.cos(yaw) * r, Math.sin(pitch) * r, Math.cos(pitch) * Math.sin(yaw) * r);
    }

    private static void torus(Vec3 c, Vec3 axis, double radius, double tube, int r, int g, int b, int a) {
        if (a <= 0) return;
        Vec3[] base = basis(axis);
        int major = radius > 20 ? 48 : 28;
        for (int i = 0; i < major; i++) {
            double x = 2 * Math.PI * i / major, y = 2 * Math.PI * (i + 1) / major;
            Vec3 r0 = base[0].scale(Math.cos(x)).add(base[1].scale(Math.sin(x)));
            Vec3 r1 = base[0].scale(Math.cos(y)).add(base[1].scale(Math.sin(y)));
            for (int j = 0; j < 6; j++) {
                double u = Math.PI * j / 3, v = Math.PI * (j + 1) / 3;
                quad(c.add(r0.scale(radius + Math.cos(u) * tube)).add(axis.scale(Math.sin(u) * tube)),
                        c.add(r1.scale(radius + Math.cos(u) * tube)).add(axis.scale(Math.sin(u) * tube)),
                        c.add(r1.scale(radius + Math.cos(v) * tube)).add(axis.scale(Math.sin(v) * tube)),
                        c.add(r0.scale(radius + Math.cos(v) * tube)).add(axis.scale(Math.sin(v) * tube)), r, g, b, a, a);
            }
        }
    }

    private static void ring(Vec3 c, Vec3 axis, double radius, double width, int r, int g, int b, int inner, int outer) {
        Vec3[] base = basis(axis);
        for (int i = 0; i < 32; i++) {
            double x = i * Math.PI / 16, y = (i + 1) * Math.PI / 16;
            quad(around(c, base, x, radius), around(c, base, y, radius),
                    around(c, base, y, radius + width), around(c, base, x, radius + width), r, g, b, inner, outer);
        }
    }

    private static void segment(Vec3 a, Vec3 b, Vec3[] base, double r0, double r1, int r, int g, int bl, int alpha) {
        for (int i = 0; i < 12; i++) {
            double x = i * Math.PI / 6, y = (i + 1) * Math.PI / 6;
            quad(around(a, base, x, r0), around(a, base, y, r0), around(b, base, y, r1), around(b, base, x, r1), r, g, bl, alpha, alpha);
        }
    }

    /** Pointed at both ends, widest in the middle. */
    private static void spindle(Vec3 from, Vec3 d, double length, double max, double tip, int r, int g, int b, int a) {
        Vec3[] base = basis(d);
        int n = 14;
        for (int k = 0; k < n; k++) {
            double s0 = (double) k / n, s1 = (double) (k + 1) / n;
            segment(from.add(d.scale(length * s0)), from.add(d.scale(length * s1)), base,
                    tip + (max - tip) * Math.pow(Math.sin(Math.PI * s0), .7),
                    tip + (max - tip) * Math.pow(Math.sin(Math.PI * s1), .7), r, g, b, a);
        }
    }

    private static void cylinder(Vec3 from, Vec3 d, double length, double radius, int r, int g, int b, int a) {
        segment(from, from.add(d.scale(length)), basis(d), radius, radius, r, g, b, a);
    }

    private static void beam(Vec3 from, Vec3 d, double length, double radius, int r, int g, int b, int a) {
        // pieces, so clipping far away does not hide the whole beam
        for (double s = 0; s < length; s += 20) cylinder(from.add(d.scale(s)), d, Math.min(20, length - s), radius, r, g, b, a);
    }

    /** Vertices a,b get alpha1; c,d get alpha2. */
    private static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int r, int g, int bl, int alpha1, int alpha2) {
        vertex(a, r, g, bl, alpha1); vertex(b, r, g, bl, alpha1); vertex(c, r, g, bl, alpha2); vertex(d, r, g, bl, alpha2);
        if (!solid) { // the glow layer culls back faces
            vertex(d, r, g, bl, alpha2); vertex(c, r, g, bl, alpha2); vertex(b, r, g, bl, alpha1); vertex(a, r, g, bl, alpha1);
        }
    }

    private static void vertex(Vec3 p, int r, int g, int b, int a) {
        var v = out.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a);
        if (solid) v.setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(0, 1, 0);
    }
}
