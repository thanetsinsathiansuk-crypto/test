package com.whitemode.server;

import com.whitemode.Config;
import com.whitemode.Net;
import com.whitemode.WhiteMode;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

final class Skills {
    private static final ResourceKey<DamageType> BLADE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "blade"));

    static void fx(ServerPlayer p, int kind, Vec3 origin, List<Vec3> dirs, float size) {
        PacketDistributor.sendToPlayersInDimension(p.serverLevel(), new Net.Fx(kind, p.getUUID(), origin, dirs, size));
    }

    static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** Blade damage ignores armour, shields, enchantments and hit cooldown. */
    static void hit(ServerPlayer owner, LivingEntity target, float amount) {
        ServerLevel level = (ServerLevel) target.level();
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLADE);
        target.invulnerableTime = 0;
        target.hurt(new DamageSource(type, owner), amount);
        target.invulnerableTime = 0;
    }

    private static void clearAround(ServerPlayer p) {
        if (Config.DESTROY_BLOCKS.get()) BlockBreaker.sphere(p.serverLevel(), p.getEyePosition(), 3);
    }

    // ---- buttons ----
    static void leftDown(ServerPlayer p, Session s) {
        if (s.rHeld) { // lock / unlock a target for the R skill
            if (s.rTicks >= 100) s.lock = s.lock == null ? pick(p, 500, 2.5) : null;
            return;
        }
        if (s.leftCd == 0 && !s.rightHeld) { s.leftHeld = true; s.leftTicks = 0; }
    }

    static void leftUp(ServerPlayer p, Session s) {
        if (!s.leftHeld) return;
        s.leftHeld = false;
        if (s.leftTicks >= 60) { charged(p); s.leftCd = 60; }
        else { thrust(p); s.leftCd = 14; }
    }

    static void rightDown(ServerPlayer p, Session s) {
        if (s.rHeld || s.leftHeld) return;
        s.rightHeld = true;
        s.rightTicks = 0;
        s.samples.clear();
        s.samples.add(p.getLookAngle());
    }

    static void rightUp(ServerPlayer p, Session s) {
        if (!s.rightHeld) return;
        s.rightHeld = false;
        if (s.rightTicks >= 5 && s.grabbed == null) {
            if (s.sweepCd == 0) { s.samples.add(p.getLookAngle()); sweep(p, s.samples); s.sweepCd = 20; }
        } else if (s.flurryCd == 0) {
            flurry(p, s);
            s.flurryCd = 4;
        }
    }

    static void qUp(ServerPlayer p, Session s) {
        if (!s.qHeld) return;
        s.qHeld = false;
        if (s.grabbed != null) s.grabbed = null;
        else if (s.qTicks < 5) punch(p);
        s.qCd = 20;
    }

    static void tick(ServerPlayer p, Session s) {
        if (s.leftHeld && ++s.leftTicks == 60) {
            fx(p, Net.FX_FLASH, p.getEyePosition().add(p.getLookAngle().scale(1.5)), List.of(p.getLookAngle()), 1);
            sound(p.serverLevel(), p.position(), SoundEvents.WITHER_SPAWN, 1.5f, 1.6f);
        }
        if (s.rightHeld) {
            s.rightTicks++;
            Vec3 look = p.getLookAngle();
            if (s.samples.size() < 80 && s.samples.get(s.samples.size() - 1).distanceTo(look) > 0.05) s.samples.add(look);
        }
        if (s.rHeld && ++s.rTicks == 100) {
            fx(p, Net.FX_FLASH, p.getEyePosition().add(p.getLookAngle().scale(1.5)), List.of(p.getLookAngle()), 1.2f);
            sound(p.serverLevel(), p.position(), SoundEvents.WITHER_SPAWN, 3f, 1f);
        }
        if (s.lock != null && (!s.lock.isAlive() || s.lock.level() != p.level())) s.lock = null;

        if (s.qHeld && ++s.qTicks == 5) {
            s.grabbed = pick(p, 6, 20);
            s.grabDamage = 0;
        }
        if (s.grabbed != null) {
            LivingEntity g = s.grabbed;
            if (!g.isAlive() || g.level() != p.level()) s.grabbed = null;
            else {
                Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(2.6 + g.getBbWidth() / 2));
                g.setDeltaMovement(Vec3.ZERO);
                g.fallDistance = 0;
                g.teleportTo(at.x, at.y - g.getBbHeight() / 2, at.z);
            }
        }
        if (s.dashing) dashTick(p, s);
    }

    /** Living entity closest to the crosshair. */
    static LivingEntity pick(ServerPlayer p, double range, double degrees) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity best = null;
        double bestDot = -1;
        for (var e : p.serverLevel().getAllEntities()) {
            if (!(e instanceof LivingEntity living) || e == p || !living.isAlive() || e.isSpectator()) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > range) continue;
            double dot = to.normalize().dot(look);
            double limit = Math.cos(Math.max(Math.toRadians(degrees), Math.atan(Math.max(e.getBbWidth(), 1) / dist)));
            if (dot >= limit && dot > bestDot) { best = living; bestDot = dot; }
        }
        return best;
    }

    /** Turns the recorded look directions into a dense, smooth arc. */
    private static List<Vec3> arc(List<Vec3> samples) {
        List<Vec3> in = new ArrayList<>(samples);
        Vec3 first = in.get(0), last = in.get(in.size() - 1);
        if (first.distanceTo(last) < 0.2) {
            Vec3 side = right(last);
            in = List.of(last.subtract(side.scale(.12)).normalize(), last, last.add(side.scale(.12)).normalize());
        }
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i + 1 < in.size(); i++) {
            int steps = Math.max(1, (int) Math.ceil(in.get(i).distanceTo(in.get(i + 1)) / 0.05));
            for (int k = 0; k < steps && out.size() < 150; k++)
                out.add(in.get(i).lerp(in.get(i + 1), k / (double) steps).normalize());
        }
        out.add(in.get(in.size() - 1));
        return out;
    }

    private static Vec3 right(Vec3 look) {
        Vec3 r = look.cross(new Vec3(0, 1, 0));
        return r.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : r.normalize();
    }

    // ---- attacks ----
    private static void sweep(ServerPlayer p, List<Vec3> samples) {
        Vec3 o = p.getEyePosition();
        List<Vec3> dirs = arc(samples);
        int radius = Config.SLASH_RADIUS.get();
        clearAround(p);
        fx(p, Net.FX_SLASH, o, dirs, radius);
        sound(p.serverLevel(), o, SoundEvents.PLAYER_ATTACK_SWEEP, 3f, .5f);
        sound(p.serverLevel(), o, SoundEvents.LIGHTNING_BOLT_THUNDER, 2f, 1.6f);
        Waves.add(new Waves.Wave(p, o, dirs, 200, 8, radius, 1000, true));
        if (Config.DESTROY_BLOCKS.get()) BlockBreaker.sweep(p.serverLevel(), o, dirs, 200, radius, 8, true);
    }

    private static void flurry(ServerPlayer p, Session s) {
        long now = p.serverLevel().getGameTime();
        s.flurrySide = now - s.lastFlurry > 20 ? 1 : -s.flurrySide;
        s.lastFlurry = now;
        int degrees = 15 * (1 + p.getRandom().nextInt(4));
        double tilt = Math.toRadians(p.getRandom().nextBoolean() ? degrees : -degrees);
        Vec3 look = p.getLookAngle(), r = right(look), up = r.cross(look).normalize();
        Vec3 axis = r.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt)));
        List<Vec3> dirs = new ArrayList<>();
        for (int i = 0; i <= 24; i++) {
            double angle = Math.toRadians(40 - i * 80 / 24.0) * s.flurrySide;
            dirs.add(look.scale(Math.cos(angle)).add(axis.scale(Math.sin(angle))).normalize());
        }
        Vec3 o = p.getEyePosition();
        clearAround(p);
        fx(p, Net.FX_FLURRY, o, dirs, (float) Math.toDegrees(tilt) + (s.flurrySide > 0 ? 1000 : -1000));
        sound(p.serverLevel(), o, SoundEvents.PLAYER_ATTACK_SWEEP, 1.5f, 1.3f);
        Waves.add(new Waves.Wave(p, o, dirs, 30, 6, 1.5, 300, false));
        if (Config.DESTROY_BLOCKS.get()) BlockBreaker.sweep(p.serverLevel(), o, dirs, 30, 1.5, 6, false);
    }

    private static void thrust(ServerPlayer p) {
        Vec3 o = p.getEyePosition(), dir = p.getLookAngle();
        int radius = Config.THRUST_RADIUS.get();
        clearAround(p);
        fx(p, Net.FX_THRUST, o, List.of(dir), 1);
        sound(p.serverLevel(), o, SoundEvents.LIGHTNING_BOLT_IMPACT, 3f, .6f);
        sound(p.serverLevel(), o, SoundEvents.ENDER_DRAGON_FLAP, 3f, 1.2f);
        Waves.add(new Waves.Wave(p, o, List.of(dir), 300, 10, radius, 1000, true));
        if (Config.DESTROY_BLOCKS.get()) BlockBreaker.tunnel(p.serverLevel(), o, dir, 300, radius, 10);
    }

    private static void charged(ServerPlayer p) {
        Vec3 o = p.getEyePosition(), dir = p.getLookAngle();
        int radius = Config.CHARGED_RADIUS.get();
        clearAround(p);
        fx(p, Net.FX_THRUST, o, List.of(dir), 2);
        fx(p, Net.FX_LASER, o, List.of(dir), 600);
        sound(p.serverLevel(), o, SoundEvents.LIGHTNING_BOLT_THUNDER, 6f, .7f);
        sound(p.serverLevel(), o, SoundEvents.WITHER_SPAWN, 3f, 1.3f);
        Waves.add(new Waves.Wave(p, o, List.of(dir), 600, 16, radius, 3000, true));
        if (Config.DESTROY_BLOCKS.get()) BlockBreaker.tunnel(p.serverLevel(), o, dir, 600, radius, 16);
    }

    private static void punch(ServerPlayer p) {
        Vec3 o = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity target = pick(p, 6, 20);
        Vec3 at = target != null ? target.getBoundingBox().getCenter() : o.add(look.scale(4));
        clearAround(p);
        fx(p, Net.FX_PUNCH, at, List.of(look), 1);
        sound(p.serverLevel(), at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 3f, .6f);
        p.serverLevel().explode(p, at.x, at.y, at.z, 6f, Level.ExplosionInteraction.NONE);
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(at, at).inflate(10))) {
            if (e != p && e.getBoundingBox().getCenter().distanceTo(at) <= 10) hit(p, e, 500);
        }
        if (target != null && target.isAlive()) Waves.knock(p, target, look, 150);
    }

    static void dashStart(ServerPlayer p) {
        Vec3 at = p.position().add(0, 1, 0);
        fx(p, Net.FX_DASH, at, List.of(p.getLookAngle()), p.onGround() ? 2 : 1);
        sound(p.serverLevel(), at, SoundEvents.ENDER_DRAGON_FLAP, 4f, .5f);
        sound(p.serverLevel(), at, SoundEvents.TOTEM_USE, .5f, 1.8f);
        clearAround(p);
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(10))) {
            if (e == p || e.distanceTo(p) > 10) continue;
            hit(p, e, 30);
            Vec3 away = e.position().subtract(p.position()).normalize();
            e.push(away.x, .5, away.z);
        }
        p.setForcedPose(net.minecraft.world.entity.Pose.FALL_FLYING);
    }

    private static void dashTick(ServerPlayer p, Session s) {
        p.fallDistance = 0;
        p.setForcedPose(net.minecraft.world.entity.Pose.FALL_FLYING);
        // open a 4 wide path ahead of the player before they get there
        if (Config.DESTROY_BLOCKS.get()) {
            // flying level keeps the ground below intact; diving digs straight in
            Vec3 from = p.position().add(0, s.dashDir.y > -.25 ? 2 : .9, 0);
            BlockBreaker.capsule(p.serverLevel(), from, from.add(s.dashDir.scale(30)), 1.5);
        }
    }
}
