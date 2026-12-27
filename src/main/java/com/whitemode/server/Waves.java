package com.whitemode.server;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Damage fronts and creatures that have been sent flying. */
final class Waves {
    static final class Wave {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 origin;
        final List<Vec3> dirs;
        final double range, radius;
        final int duration;
        final float damage;
        final boolean explodes;
        final Set<Integer> hit = new HashSet<>();
        int age, explosions;

        Wave(ServerPlayer owner, Vec3 origin, List<Vec3> dirs, double range, int duration, double radius, float damage,
             boolean explodes) {
            this.owner = owner; this.level = owner.serverLevel(); this.origin = origin; this.dirs = dirs;
            this.range = range; this.duration = duration; this.radius = radius; this.damage = damage; this.explodes = explodes;
        }

        boolean step() {
            double from = range * age / duration;
            double to = range * ++age / duration;
            AABB box = new AABB(origin, origin);
            for (Vec3 d : dirs) box = box.minmax(new AABB(origin.add(d.scale(from)), origin.add(d.scale(to))));
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box.inflate(radius + 2))) {
                if (e == owner || !e.isAlive() || hit.contains(e.getId())) continue;
                Vec3 rel = e.getBoundingBox().getCenter().subtract(origin);
                double reach = radius + e.getBbWidth() / 2;
                for (Vec3 d : dirs) {
                    double along = rel.dot(d);
                    if (along < 0 || along > to || rel.subtract(d.scale(along)).length() > reach) continue;
                    hit.add(e.getId());
                    Skills.hit(owner, e, damage);
                    if (explodes && explosions < 40) {
                        explosions++;
                        level.explode(owner, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 4f, Level.ExplosionInteraction.NONE);
                    }
                    break;
                }
            }
            if (explodes && explosions < 55) {
                for (int i = 0; i < dirs.size() && explosions < 55; i += Math.max(1, dirs.size() / 5)) {
                    Vec3 a = origin.add(dirs.get(i).scale(Math.max(3, from)));
                    Vec3 b = origin.add(dirs.get(i).scale(Math.max(3, to)));
                    if (!level.isLoaded(net.minecraft.core.BlockPos.containing(b))) continue;
                    HitResult h = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
                    if (h.getType() != HitResult.Type.MISS) {
                        explosions++;
                        Vec3 v = h.getLocation();
                        level.explode(owner, v.x, v.y, v.z, 5f, Level.ExplosionInteraction.NONE);
                    }
                }
            }
            return age >= duration;
        }
    }

    /** A creature flying backwards: it explodes each time it smashes into something. */
    private static final class Knock {
        final ServerPlayer owner;
        final LivingEntity target;
        final Vec3 dir;
        double left;
        int cooldown;

        Knock(ServerPlayer owner, LivingEntity target, Vec3 dir, double distance) {
            this.owner = owner; this.target = target; this.left = distance;
            this.dir = dir.add(0, .12, 0).normalize();
        }

        boolean step() {
            if (!target.isAlive() || !(target.level() instanceof ServerLevel level)) return true;
            double speed = Math.min(6, left);
            left -= speed;
            Vec3 half = new Vec3(0, target.getBbHeight() / 2, 0);
            Vec3 from = target.position().add(half), to = from.add(dir.scale(speed));
            if (!level.isLoaded(net.minecraft.core.BlockPos.containing(to))) return true;
            HitResult h = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
            boolean crashed = h.getType() != HitResult.Type.MISS
                    || !level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().move(dir.scale(speed)),
                    e -> e != target && e != owner).isEmpty();
            if (cooldown > 0) cooldown--;
            if (crashed && cooldown == 0) {
                cooldown = 2;
                Vec3 v = h.getType() != HitResult.Type.MISS ? h.getLocation() : to;
                BlockBreaker.sphere(level, v, 4);
                target.invulnerableTime = 0;
                level.explode(owner, v.x, v.y, v.z, 5f, Level.ExplosionInteraction.NONE);
                Skills.hit(owner, target, 100);
            }
            Vec3 next = to.subtract(half);
            target.teleportTo(next.x, next.y, next.z);
            target.fallDistance = 0;
            return left <= 0;
        }
    }

    private static final List<Wave> ACTIVE = new ArrayList<>();
    private static final List<Knock> KNOCKS = new ArrayList<>();

    static void add(Wave w) { ACTIVE.add(w); }

    static void knock(ServerPlayer owner, LivingEntity target, Vec3 dir, double distance) {
        if (KNOCKS.size() < 200) KNOCKS.add(new Knock(owner, target, dir, distance));
    }

    static void clear() { ACTIVE.clear(); KNOCKS.clear(); }

    static void tick() {
        for (Wave w : new ArrayList<>(ACTIVE)) if (w.step()) ACTIVE.remove(w);
        for (Knock k : new ArrayList<>(KNOCKS)) if (k.step()) KNOCKS.remove(k);
    }
}
