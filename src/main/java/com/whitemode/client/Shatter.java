package com.whitemode.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import org.joml.Matrix4f;

import java.util.Random;

/** Cracks on the black screen, then the black screen breaks into flying pieces. */
final class Shatter {
    private static final int COLS = 8, ROWS = 6, FLY = 30;
    private static int waiting = -1, flying = -1;

    static void begin() { waiting = 0; flying = -1; }
    static void reset() { waiting = flying = -1; }
    static boolean active() { return waiting >= 0 || flying >= 0; }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (waiting >= 0) {
            waiting++;
            boolean alive = mc.player != null && mc.player.isAlive() && ClientState.local().white;
            if (alive && mc.screen instanceof ChoiceScreen) mc.setScreen(null);
            if (alive && mc.screen == null) {
                waiting = -1;
                flying = 0;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, 0.8f, 2f));
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, 1.1f, 2f));
            } else if (waiting > 300) reset();
        } else if (flying >= 0 && ++flying > FLY) reset();
    }

    private static void line(GuiGraphics g, float x1, float y1, float x2, float y2, float thick, int color) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < .01f) return;
        float nx = -dy / len * thick / 2, ny = dx / len * thick / 2;
        quad(g, x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny, color);
    }

    private static void quad(GuiGraphics g, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int color) {
        VertexConsumer v = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f m = g.pose().last().pose();
        float[] p = {ax, ay, bx, by, cx, cy, dx, dy};
        // both windings, so back face culling never hides it
        for (int i = 0; i < 4; i++) v.addVertex(m, p[i * 2], p[i * 2 + 1], 0).setColor(color);
        for (int i = 3; i >= 0; i--) v.addVertex(m, p[i * 2], p[i * 2 + 1], 0).setColor(color);
    }

    static void drawCracks(GuiGraphics g, int w, int h, float progress) {
        Random r = new Random(7);
        float reach = progress * (float) Math.hypot(w, h) / 2;
        float[] px = new float[14], py = new float[14];
        for (int ray = 0; ray < 14; ray++) {
            double angle = ray * Math.PI * 2 / 14 + r.nextDouble() * .3;
            float x = w / 2f, y = h / 2f, travelled = 0;
            while (travelled < reach) {
                float step = Math.min(14 + r.nextInt(22), reach - travelled);
                double a = angle + (r.nextDouble() - .5) * 1.1;
                float nx = x + (float) Math.cos(a) * step, ny = y + (float) Math.sin(a) * step;
                line(g, x, y, nx, ny, 1.2f, 0xFFFFFFFF);
                if (r.nextInt(3) == 0)
                    line(g, nx, ny, nx + (float) Math.cos(a + 1) * step * .7f, ny + (float) Math.sin(a + 1) * step * .7f, .7f, 0xCCFFFFFF);
                x = nx; y = ny; travelled += step;
            }
            px[ray] = x; py[ray] = y;
        }
        g.flush();
    }

    /** Called every frame on top of whatever is shown. */
    static void draw(GuiGraphics g, float partial) {
        if (!active()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        g.pose().pushPose();
        g.pose().translate(0, 0, 900);
        if (waiting >= 0) {
            g.fill(0, 0, w, h, 0xFF000000);
            drawCracks(g, w, h, 1);
        } else {
            float t = (flying + partial) / FLY;
            Random r = new Random(11);
            float[][][] grid = new float[COLS + 1][ROWS + 1][2];
            for (int i = 0; i <= COLS; i++)
                for (int j = 0; j <= ROWS; j++) {
                    boolean edgeX = i == 0 || i == COLS, edgeY = j == 0 || j == ROWS;
                    grid[i][j][0] = i * w / (float) COLS + (edgeX ? 0 : (r.nextFloat() - .5f) * w / COLS * .7f);
                    grid[i][j][1] = j * h / (float) ROWS + (edgeY ? 0 : (r.nextFloat() - .5f) * h / ROWS * .7f);
                }
            for (int i = 0; i < COLS; i++)
                for (int j = 0; j < ROWS; j++) {
                    piece(g, r, grid[i][j], grid[i][j + 1], grid[i + 1][j + 1], w, h, t);
                    piece(g, r, grid[i][j], grid[i + 1][j + 1], grid[i + 1][j], w, h, t);
                }
            g.flush();
        }
        g.pose().popPose();
    }

    private static void piece(GuiGraphics g, Random r, float[] a, float[] b, float[] c, int w, int h, float t) {
        float cx = (a[0] + b[0] + c[0]) / 3, cy = (a[1] + b[1] + c[1]) / 3;
        float ox = (cx - w / 2f) * t * (1.5f + r.nextFloat()), oy = (cy - h / 2f) * t * (1.5f + r.nextFloat()) + h * t * t * .4f;
        float size = 1 - t * .6f, spin = (r.nextFloat() - .5f) * 5 * t;
        float[][] src = {a, b, c};
        float[] p = new float[6];
        for (int k = 0; k < 3; k++) {
            float x = (src[k][0] - cx) * size, y = (src[k][1] - cy) * size;
            p[k * 2] = cx + ox + x * (float) Math.cos(spin) - y * (float) Math.sin(spin);
            p[k * 2 + 1] = cy + oy + x * (float) Math.sin(spin) + y * (float) Math.cos(spin);
        }
        int alpha = (int) (255 * Math.max(0, 1 - t * t));
        quad(g, p[0], p[1], p[2], p[3], p[4], p[5], p[4], p[5], alpha << 24);
        for (int k = 0; k < 3; k++) {
            int n = (k + 1) % 3;
            line(g, p[k * 2], p[k * 2 + 1], p[n * 2], p[n * 2 + 1], 1f, (alpha << 24) | 0xFFFFFF);
        }
    }
}
