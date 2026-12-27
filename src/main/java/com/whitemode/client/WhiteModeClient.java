package com.whitemode.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.whitemode.Net;
import com.whitemode.WhiteMode;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

@Mod(value = WhiteMode.ID, dist = Dist.CLIENT)
public class WhiteModeClient {
    private static final KeyMapping DIMENSION = key("dimension", GLFW.GLFW_KEY_J);
    private static final KeyMapping SPECIAL = key("special", GLFW.GLFW_KEY_R);
    private static boolean left, right, dash, special, punch;
    private static int dashCooldown, leftTicks, specialTicks;
    private static float lockedYaw, lockedPitch;
    private static boolean wasFrozen;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.whitemode." + name, InputConstants.Type.KEYSYM, code, "key.categories.whitemode");
    }

    public WhiteModeClient(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> { e.register(DIMENSION); e.register(SPECIAL); });
        modBus.addListener((RegisterClientExtensionsEvent e) -> e.registerItem(new Extensions(), WhiteMode.SWORD.get()));
        modBus.addListener((EntityRenderersEvent.AddLayers e) -> {
            for (var skin : e.getSkins()) {
                Object renderer = e.getSkin(skin);
                if (renderer instanceof PlayerRenderer player) player.addLayer(new HeartLayer(player));
            }
        });

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(WhiteModeClient::beforeTick);
        bus.addListener(WhiteModeClient::tick);
        bus.addListener((ScreenEvent.Opening e) -> {
            if (e.getNewScreen() instanceof DeathScreen && shouldAsk()) e.setNewScreen(new ChoiceScreen());
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            ClientState.clear(); WorldEffects.clear(); Shatter.reset();
            left = right = dash = special = punch = false;
        });
        // the sword replaces vanilla attacking / using
        bus.addListener((InputEvent.InteractionKeyMappingTriggered e) -> {
            if (holding()) { e.setCanceled(true); e.setSwingHand(false); }
        });
        // time stop: frozen players cannot move, look or scroll
        bus.addListener((InputEvent.MouseScrollingEvent e) -> { if (ClientState.local().frozen) e.setCanceled(true); });
        bus.addListener((MovementInputUpdateEvent e) -> {
            if (!ClientState.local().frozen) return;
            var in = e.getInput();
            in.leftImpulse = in.forwardImpulse = 0;
            in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
        });
        bus.addListener(WhiteModeClient::camera);
        bus.addListener(WorldEffects::render);
        bus.addListener((RenderGuiEvent.Post e) -> {
            float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
            hud(e.getGuiGraphics());
            if (Minecraft.getInstance().screen == null) Shatter.draw(e.getGuiGraphics(), partial);
        });
        bus.addListener((ScreenEvent.Render.Post e) -> Shatter.draw(e.getGuiGraphics(), e.getPartialTick()));
        bus.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (ClientState.local().white && e.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) e.setCanceled(true);
        });
        bus.addListener(WhiteModeClient::beforePlayer);
        bus.addListener((RenderPlayerEvent.Post e) -> {
            ClientState.rendering = null;
            if (pushed) { e.getPoseStack().popPose(); pushed = false; }
        });
        bus.addListener(WhiteModeClient::leftArm);
    }

    private static boolean pushed;

    private static boolean shouldAsk() {
        return ClientState.local().offer;
    }

    static boolean holding() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && ClientState.local().white && p.getMainHandItem().is(WhiteMode.SWORD.get());
    }

    private static void send(int code) { PacketDistributor.sendToServer(new Net.Input(code)); }

    private static void beforeTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean frozen = ClientState.local().frozen;
        if (frozen) {
            if (!wasFrozen) { lockedYaw = mc.player.getYRot(); lockedPitch = mc.player.getXRot(); }
            KeyMapping.releaseAll();
            if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) mc.setScreen(null);
        }
        wasFrozen = frozen;
        // Q is a skill here, so vanilla must not try to drop or swap the sword
        if (holding()) {
            while (mc.options.keyDrop.consumeClick()) { }
            while (mc.options.keySwapOffhand.consumeClick()) { }
        }
    }

    private static void camera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (wasFrozen && ClientState.local().frozen) {
            mc.player.setYRot(lockedYaw);
            mc.player.setXRot(lockedPitch);
            e.setYaw(lockedYaw);
            e.setPitch(lockedPitch);
        }
        if (WorldEffects.shake > 0 && !mc.isPaused()) {
            double time = System.currentTimeMillis() / 1000.0;
            e.setYaw(e.getYaw() + (float) Math.sin(time * 71) * WorldEffects.shake * .7f);
            e.setPitch(e.getPitch() + (float) Math.sin(time * 89 + 1) * WorldEffects.shake * .7f);
            e.setRoll(e.getRoll() + (float) Math.sin(time * 53 + 2) * WorldEffects.shake * .6f);
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        WorldEffects.tick();
        Shatter.tick();
        if (mc.screen instanceof DeathScreen && shouldAsk()) mc.setScreen(new ChoiceScreen());

        ClientState.Info me = ClientState.local();
        while (DIMENSION.consumeClick()) if (me.white && mc.screen == null && !me.frozen) mc.setScreen(new DimensionScreen());

        boolean active = holding() && mc.screen == null && mc.player.isAlive() && !me.frozen;
        boolean r = active && SPECIAL.isDown();
        boolean q = active && mc.options.keyDrop.isDown();
        boolean l = active && mc.options.keyAttack.isDown();
        boolean u = active && !r && mc.options.keyUse.isDown();
        boolean d = active && mc.options.keySprint.isDown() && (dash || dashCooldown == 0);
        // R goes first so that a click on the same tick counts as target locking
        if (r != special) { special = r; specialTicks = 0; send(r ? Net.SPECIAL_DOWN : Net.SPECIAL_UP); }
        if (q != punch) { punch = q; send(q ? Net.Q_DOWN : Net.Q_UP); }
        if (l != left) { left = l; leftTicks = 0; send(l ? Net.LEFT_DOWN : Net.LEFT_UP); }
        if (u != right) { right = u; send(u ? Net.RIGHT_DOWN : Net.RIGHT_UP); }
        if (left) leftTicks++;
        if (special) specialTicks++;
        if (d != dash) {
            dash = d;
            send(d ? Net.DASH_DOWN : Net.DASH_UP);
            if (!d) {
                dashCooldown = 6;
                mc.player.setForcedPose(null);
                mc.player.setDeltaMovement(mc.player.getDeltaMovement().scale(.12));
            }
        }
        if (dashCooldown > 0) dashCooldown--;
        me.dashing = dash;
        if (dash) dashMove(mc);

        for (Player p : mc.level.players()) {
            ClientState.Info info = ClientState.get(p.getUUID());
            if (info.guardAnim > 0) info.guardAnim--;
            info.swingAge++;
            info.punchAge++;
            if (info.action == Net.AIM) {
                info.trail.addLast(p.getLookAngle());
                while (info.trail.size() > 8) info.trail.removeFirst();
            } else info.trail.clear();
            // glass beads stay where they were born; hidden from your own first person view
            if (!info.white || !p.isAlive() || (p == mc.player && mc.options.getCameraType().isFirstPerson())) continue;
            for (int i = 0; i < 3; i++) WorldEffects.aura(p.position());
        }
    }

    private static void dashMove(Minecraft mc) {
        Vec3 look = mc.player.getLookAngle();
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, mc.player.getYRot() + 90) : side.normalize();
        int forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        int strafe = (mc.options.keyRight.isDown() ? 1 : 0) - (mc.options.keyLeft.isDown() ? 1 : 0);
        Vec3 dir = forward == 0 && strafe == 0 ? look : look.scale(forward).add(side.scale(strafe)).normalize();
        PacketDistributor.sendToServer(new Net.Input(Net.DASH_DIR, dir));
        mc.player.setForcedPose(Pose.FALL_FLYING);
        // 2.5 x the fastest elytra dive (about 3.35 blocks per tick)
        mc.player.setDeltaMovement(dir.scale(8.4));
        // clear the path on this side too, so the server's block removal never lags behind us
        Vec3 from = mc.player.position().add(0, dir.y > -.25 ? 2 : .9, 0);
        for (int s = 0; s <= 18; s++) {
            Vec3 c = from.add(dir.scale(s));
            for (var pos : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(c.x - 1.5, c.y - 1.5, c.z - 1.5),
                    net.minecraft.core.BlockPos.containing(c.x + 1.5, c.y + 1.5, c.z + 1.5))) {
                if (Vec3.atCenterOf(pos).distanceTo(c) <= 2.3 && !mc.level.getBlockState(pos).isAir())
                    mc.level.setBlock(pos.immutable(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
            }
        }
    }

    /** First person view of the left hand punching or gripping a face. */
    private static void leftArm(RenderHandEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getHand() != InteractionHand.MAIN_HAND) return;
        ClientState.Info i = ClientState.local();
        boolean punching = i.punchAge < 7, grabbing = i.action == Net.GRAB;
        if (!i.white || (!punching && !grabbing)) return;
        if (mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof PlayerRenderer renderer) {
            float thrust = punching ? (float) Math.sin(Math.PI * Math.min(1, (i.punchAge + e.getPartialTick()) / 7f)) : 0;
            PoseStack pose = e.getPoseStack();
            pose.pushPose();
            pose.translate(-.3f + thrust * .25f, grabbing && !punching ? .12f : -.28f + thrust * .25f, -.35f - thrust * .6f);
            pose.mulPose(Axis.XP.rotationDegrees(-90)); // arm points forward
            pose.translate(-.37f, -.62f, 0);
            renderer.renderLeftHand(pose, e.getMultiBufferSource(), e.getPackedLight(), mc.player);
            pose.popPose();
        }
    }

    private static void beforePlayer(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        ClientState.rendering = p;
        pushed = false;
        if (!ClientState.get(p.getUUID()).dashing) return;
        float yaw = p.getViewYRot(e.getPartialTick()), pitch = p.getViewXRot(e.getPartialTick());
        PoseStack pose = e.getPoseStack(); // head first, lying flat when flying level
        pose.pushPose();
        pushed = true;
        pose.translate(0, .6, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch + 90));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(0, -.9, 0);
    }

    private static void dot(GuiGraphics g, int x, int y, int size, int color) {
        g.fill(x - size, y - size + 1, x + size + 1, y + size, color);
        g.fill(x - size + 1, y - size, x + size, y + size + 1, color);
    }

    private static void markers(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight();
        for (Net.Dot d : ClientState.dots) {
            var entity = mc.level.getEntity(d.entity());
            Vec3 at = entity != null ? entity.getBoundingBox().getCenter() : d.pos();
            float[] s = WorldEffects.project(at, w, h);
            if (s == null || s[0] < 0 || s[0] > w || s[1] < 0 || s[1] > h) continue;
            int x = (int) s[0], y = (int) s[1];
            if (d.type() == 3) { dot(g, x, y, 3, 0xFFFF2020); dot(g, x, y, 1, 0xFF000000); }
            else dot(g, x, y, 1, d.type() == 2 ? 0xFFFF3030 : d.type() == 1 ? 0xFFFF9A20 : 0xFF30E050);
        }
        for (Vec3 core : WorldEffects.novaCores()) { // the user's light shines through the white blast
            float[] s = WorldEffects.project(core, w, h);
            if (s == null) continue;
            dot(g, (int) s[0], (int) s[1], 5, 0x60FF0000);
            dot(g, (int) s[0], (int) s[1], 2, 0xFFFF0018);
        }
    }

    private static void hud(GuiGraphics g) {
        ClientState.Info i = ClientState.local();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (i.white && !mc.options.hideGui) markers(g);
        else if (!mc.options.hideGui && !WorldEffects.novaCores().isEmpty()) markers(g);
        if (WorldEffects.crackTicks > 0)
            Shatter.drawCracks(g, g.guiWidth(), g.guiHeight(), Math.min(1, (30 - WorldEffects.crackTicks) / 4f));
        if (!i.white || mc.options.hideGui) return;
        int x = g.guiWidth() / 2 - 91, y = g.guiHeight() - 39;
        float ratio = Math.min(1, mc.player.getHealth() / 10000f);
        g.fill(x, y, x + 81, y + 9, 0xA0000000);
        g.fill(x + 1, y + 1, x + 1 + (int) (79 * ratio), y + 8, 0xFFE8F4FF);
        g.drawString(mc.font, (int) Math.ceil(mc.player.getHealth()) + " HP", x, y - 10, 0xFFFFFF);
        int seconds = Math.max(0, i.ticksLeft / 20);
        g.drawCenteredString(mc.font, String.format("%02d:%02d", seconds / 60, seconds % 60), g.guiWidth() / 2, 8, 0xFFFFFF);
        g.drawString(mc.font, "Shield " + i.shield + " / 3000", 8, 8, i.shield > 0 ? 0xBFE8FF : 0xFF5555);
        g.drawString(mc.font, i.specialCd > 0 ? "R: " + (i.specialCd + 19) / 20 + "s" : "R: ready", 8, 20, 0xFF7777);
        // charge bar under the crosshair
        float charge = special ? specialTicks / 100f : left && leftTicks > 4 ? leftTicks / 60f : 0;
        if (charge > 0) {
            int cx = g.guiWidth() / 2 - 20, cy = g.guiHeight() / 2 + 12;
            g.fill(cx, cy, cx + 40, cy + 3, 0x80000000);
            g.fill(cx, cy, cx + (int) (40 * Math.min(1, charge)), cy + 3, charge >= 1 ? 0xFFFF2030 : 0xFFFFFFFF);
        }
    }

    private static final class Extensions implements IClientItemExtensions {
        private SwordRenderer renderer;

        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) renderer = new SwordRenderer();
            return renderer;
        }

        /** Puts the grip at one point in front of the camera and the tip exactly on another. */
        private static boolean place(PoseStack pose, Vector3f grip, Vector3f tip) {
            Vector3f toTip = new Vector3f(tip).sub(grip);
            float scale = toTip.length() / SwordRenderer.TIP;
            pose.translate(grip.x, grip.y, grip.z);
            pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), toTip.normalize()));
            pose.scale(scale, scale, scale);
            SwordRenderer.handPosed = true;
            return true;
        }

        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                               float partial, float equip, float swing) {
            ClientState.Info i = ClientState.get(player.getUUID());
            float side = arm == HumanoidArm.RIGHT ? 1 : -1;
            SwordRenderer.handPosed = false;
            Vector3f centre = new Vector3f(0, 0, -2.1f);
            if (i.dashing) return place(pose, new Vector3f(0, -.42f, -.6f), centre);
            if (i.action == Net.R_CHARGE) // upright in front of the left eye, orb low on the left
                return place(pose, new Vector3f(-.3f, -.42f, -.8f), new Vector3f(-.24f, .75f, -1.1f));
            if (i.action == Net.R_LOCK) // hilt up on the left, tip on the target
                return place(pose, new Vector3f(-.42f, .2f, -.65f), centre);
            if (i.action == Net.AIM) return place(pose, new Vector3f(.3f * side, -.35f, -.6f), centre);
            if (i.swingAge < 20) { // rapid slashes: alternate sides, tip passes through the crosshair
                float p = Math.min(1, (i.swingAge + partial) / 4f);
                float from = i.swingSide * (1 - 2 * p);
                float tilt = (float) Math.toRadians(i.swingTilt);
                float cos = (float) Math.cos(tilt), sin = (float) Math.sin(tilt);
                return place(pose, new Vector3f(from * .45f * cos, -.35f + from * .3f * sin, -.6f),
                        new Vector3f(from * 1.1f * cos, from * .75f * sin, -2.1f));
            }
            if (i.guardAnim > 0) {
                float t = (8 - i.guardAnim + partial) / 8f;
                float push = (float) Math.sin(Math.PI * Math.min(1, t));
                boolean low = i.shield < 1500;
                if (i.guardBack) {
                    if (i.variant % 2 == 0) // whips past the right side towards the back
                        return place(pose, new Vector3f(side * .65f, -.4f, -.5f),
                                new Vector3f(side * (.9f - push * .5f), -.2f + push * .2f, .3f - (1 - push) * 1.5f));
                    return place(pose, new Vector3f(side * .5f, .45f, -.6f),
                            new Vector3f(side * (.2f - push * .5f), .55f, .2f - (1 - push) * 1.5f));
                }
                float wave = (float) Math.sin(t * Math.PI * 2);
                pose.translate(side * (low ? .1f : .4f) + wave * (i.variant % 3 == 1 ? -.3f : .3f),
                        -.3f + (i.variant % 3 == 2 ? wave * .2f : 0), -.8f);
                pose.mulPose(Axis.ZP.rotationDegrees(side * (wave * 70 + (low ? 80 : 45))));
                pose.scale(.6f, .6f, .6f);
                SwordRenderer.handPosed = true;
                return true;
            }
            return false;
        }
    }
}
