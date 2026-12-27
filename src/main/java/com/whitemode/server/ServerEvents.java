package com.whitemode.server;

import com.whitemode.Config;
import com.whitemode.Net;
import com.whitemode.WhiteMode;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public final class ServerEvents {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final ResourceLocation HP = ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "hp");
    private static final ResourceLocation FLY = ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, "flight");
    private static final String STASH = "whitemode_stash";
    static final int SHIELD_MAX = 3000;

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, ServerEvents::onDeath);
        bus.addListener(ServerEvents::onDamage);
        bus.addListener(ServerEvents::onEffect);
        bus.addListener(ServerEvents::onPlayerTick);
        bus.addListener((ServerTickEvent.Post e) -> { Waves.tick(); Execution.tick(); BlockBreaker.tick(); });
        bus.addListener((ServerStoppingEvent e) -> {
            Execution.clear();
            SESSIONS.clear(); Waves.clear(); BlockBreaker.clear();
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> sync((ServerPlayer) e.getEntity()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            Session s = SESSIONS.remove(e.getEntity().getUUID());
            if (s != null) Execution.abort(e.getEntity().getUUID());
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> sync((ServerPlayer) e.getEntity()));
        bus.addListener(ServerEvents::onRespawn);
        // leaving the End through the exit portal recreates the player: keep white mode
        bus.addListener((PlayerEvent.Clone e) -> {
            if (!e.isWasDeath())
                e.getEntity().getPersistentData().put(WhiteMode.ID, data(e.getOriginal()).copy());
        });
        bus.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer target)
                PacketDistributor.sendToPlayer((ServerPlayer) e.getEntity(), state(target));
        });

        // white players may only ever use the sword
        bus.addListener((ItemEntityPickupEvent.Pre e) -> {
            if (isWhite(e.getPlayer()) || e.getItemEntity().getItem().is(WhiteMode.SWORD.get())) e.setCanPickup(TriState.FALSE);
        });
        bus.addListener((ItemTossEvent e) -> {
            if (e.getEntity().getItem().is(WhiteMode.SWORD.get())) e.setCanceled(true); // tick gives it back
        });
        bus.addListener((EntityJoinLevelEvent e) -> {
            if (e.getEntity() instanceof ItemEntity item && item.getItem().is(WhiteMode.SWORD.get())) e.setCanceled(true);
        });
        bus.addListener((PlayerContainerEvent.Open e) -> {
            if (e.getEntity() instanceof ServerPlayer p && isWhite(p)) p.closeContainer();
        });
        bus.addListener((AttackEntityEvent e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
        bus.addListener((BlockEvent.BreakEvent e) -> { if (isWhite(e.getPlayer())) e.setCanceled(true); });
        bus.addListener((PlayerInteractEvent.LeftClickBlock e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
        bus.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
        bus.addListener((PlayerInteractEvent.RightClickItem e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
        bus.addListener((PlayerInteractEvent.EntityInteract e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
        bus.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> { if (isWhite(e.getEntity())) e.setCanceled(true); });
    }

    // ---- saved data ----
    private static CompoundTag data(net.minecraft.world.entity.player.Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(WhiteMode.ID, Tag.TAG_COMPOUND)) root.put(WhiteMode.ID, new CompoundTag());
        return root.getCompound(WhiteMode.ID);
    }

    static boolean isWhite(net.minecraft.world.entity.player.Player p) {
        return !p.level().isClientSide && data(p).getBoolean("white");
    }

    private static Session session(ServerPlayer p) {
        return SESSIONS.computeIfAbsent(p.getUUID(), k -> new Session());
    }

    private static Net.State state(ServerPlayer p) {
        CompoundTag d = data(p);
        Session s = session(p);
        int action = s.grabbed != null ? Net.GRAB : s.rHeld ? (s.lock != null ? Net.R_LOCK : Net.R_CHARGE)
                : s.leftHeld || s.rightHeld ? Net.AIM : Net.IDLE;
        boolean locked = s.lock != null;
        return new Net.State(p.getUUID(), d.getBoolean("white"), d.getBoolean("offer"), d.getInt("time"),
                d.getInt("shield"), action, s.dashing, s.specialCd, Execution.isFrozen(p),
                locked, locked ? s.lock.getBoundingBox().getCenter() : Vec3.ZERO);
    }

    static void sync(ServerPlayer p) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, state(p));
    }

    // ---- death and entering white mode ----
    private static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = data(p);
        Session s = session(p);
        Execution.abort(p.getUUID());
        s.reset();
        if (d.getBoolean("white")) {
            p.getInventory().clearContent();
            d.putBoolean("white", false);
            d.putBoolean("offer", false);
            p.setInvisible(true);
            Skills.fx(p, Net.FX_DEATH, p.position().add(0, 1, 0), List.of(), 1);
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 400, .5, 1, .5, .35);
            p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 4f, .6f);
            p.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()),
                    p.getX(), p.getY() + 1, p.getZ(), 80, .4, .8, .4, .1);
        } else {
            d.putBoolean("offer", p.gameMode.isSurvival());
        }
        sync(p); // arrives before the vanilla death screen packet
    }

    private static void enterWhite(ServerPlayer old) {
        if (!old.isDeadOrDying() || !data(old).getBoolean("offer")) return;
        data(old).putBoolean("offer", false);
        ServerLevel level = old.serverLevel();
        Vec3 pos = old.position();
        if (pos.y < level.getMinBuildHeight()) pos = new Vec3(pos.x, 90, pos.z); // died in the void
        float yaw = old.getYRot(), pitch = old.getXRot();

        ServerPlayer p = old.server.getPlayerList().respawn(old, false, Entity.RemovalReason.KILLED);
        p.connection.player = p;
        p.connection.resetPosition();
        p.teleportTo(level, pos.x, pos.y, pos.z, yaw, pitch);

        // keep whatever survived (keepInventory) for later
        CompoundTag persisted = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        persisted.put(STASH, p.getInventory().save(new ListTag()));
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, persisted);
        p.getInventory().clearContent();

        CompoundTag d = data(p);
        d.putBoolean("white", true);
        d.putInt("time", Config.WHITE_SECONDS.get() * 20);
        d.putInt("shield", SHIELD_MAX);

        p.removeAllEffects();
        AttributeInstance hp = p.getAttribute(Attributes.MAX_HEALTH);
        hp.removeModifier(HP);
        hp.addPermanentModifier(new AttributeModifier(HP, 10000 - hp.getBaseValue(), AttributeModifier.Operation.ADD_VALUE));
        AttributeInstance flight = p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        flight.removeModifier(FLY);
        flight.addPermanentModifier(new AttributeModifier(FLY, 1, AttributeModifier.Operation.ADD_VALUE));
        p.setHealth(10000);
        p.getInventory().setItem(0, new ItemStack(WhiteMode.SWORD.get()));
        p.getInventory().selected = 0;
        sync(p);
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        ServerPlayer p = (ServerPlayer) e.getEntity();
        String key = net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG;
        CompoundTag persisted = p.getPersistentData().getCompound(key);
        if (persisted.contains(STASH) && !isWhite(p)) {
            net.minecraft.world.entity.player.Inventory temp = new net.minecraft.world.entity.player.Inventory(p);
            temp.load(persisted.getList(STASH, Tag.TAG_COMPOUND));
            for (int i = 0; i < temp.getContainerSize(); i++) {
                ItemStack stack = temp.getItem(i);
                if (!stack.isEmpty() && !p.getInventory().add(stack)) spawn(p, stack);
            }
            persisted.remove(STASH);
            p.getPersistentData().put(key, persisted);
        }
        sync(p);
    }

    private static void spawn(ServerPlayer p, ItemStack stack) {
        ItemEntity item = new ItemEntity(p.level(), p.getX(), p.getY() + .5, p.getZ(), stack);
        item.setPickUpDelay(40);
        p.level().addFreshEntity(item);
    }

    // ---- immunity, damage reduction, guard ----
    private static void onEffect(MobEffectEvent.Applicable e) {
        if (e.getEntity() instanceof ServerPlayer p && isWhite(p)) {
            MobEffectInstance i = e.getEffectInstance();
            boolean ours = i.getEffect().equals(MobEffects.NIGHT_VISION) && i.isAmbient() && !i.isVisible();
            if (!ours) e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private static void onDamage(LivingIncomingDamageEvent e) {
        Entity attacker = e.getSource().getEntity();
        if (e.getEntity() instanceof ServerPlayer v && Execution.isCaster(v)) { e.setCanceled(true); return; }
        if (!(e.getEntity() instanceof ServerPlayer p) || !isWhite(p)) return;
        if (e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return; // void, /kill, time limit
        if (attacker == p || e.getSource().is(DamageTypeTags.IS_FIRE) || e.getSource().is(DamageTypeTags.IS_DROWNING)) {
            e.setCanceled(true);
            return;
        }
        float amount = e.getAmount();
        CompoundTag d = data(p);
        Session s = session(p);
        // a grabbed creature breaks free once it has dealt 500 damage
        if (s.grabbed != null && attacker == s.grabbed) {
            s.grabDamage += amount;
            if (s.grabDamage >= 500) { s.grabbed = null; s.qHeld = false; }
        }
        int shield = d.getInt("shield");
        if (!s.busy() && shield > 0) { // automatic guard
            float absorbed = Math.min(shield, amount);
            d.putInt("shield", shield - (int) Math.ceil(absorbed));
            amount -= absorbed;
            guardFx(p, e.getSource().getSourcePosition());
            sync(p);
            if (amount <= 0) {
                e.setCanceled(true);
                return;
            }
        }
        e.setAmount(amount * 0.1f);
    }

    private static void guardFx(ServerPlayer p, Vec3 from) {
        Vec3 look = p.getLookAngle();
        Vec3 dir = from == null ? look : from.subtract(p.position()).multiply(1, 0, 1).normalize();
        boolean back = dir.dot(look.multiply(1, 0, 1).normalize()) < 0;
        Vec3 at = p.getEyePosition().add(dir.scale(1.1)).add(0, -.3, 0);
        ServerLevel level = p.serverLevel();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1f, 1.1f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()),
                at.x, at.y, at.z, 3 + p.getRandom().nextInt(3), .2, .2, .2, .05);
        Skills.fx(p, Net.FX_GUARD, at, List.of(dir), 1);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new Net.Guard(p.getUUID(), back));
    }

    // ---- tick ----
    private static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isDeadOrDying()) return;
        var inv = p.getInventory();
        if (!isWhite(p)) {
            for (int i = 0; i < inv.getContainerSize(); i++)
                if (inv.getItem(i).is(WhiteMode.SWORD.get())) inv.setItem(i, ItemStack.EMPTY);
            return;
        }
        CompoundTag d = data(p);
        Session s = session(p);

        // only the sword, always in slot 0
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty() || (i == 0 && stack.is(WhiteMode.SWORD.get()))) continue;
            inv.setItem(i, ItemStack.EMPTY);
            if (!stack.is(WhiteMode.SWORD.get())) spawn(p, stack);
        }
        if (p.containerMenu.getCarried().is(WhiteMode.SWORD.get())) p.containerMenu.setCarried(ItemStack.EMPTY);
        if (inv.getItem(0).isEmpty()) inv.setItem(0, new ItemStack(WhiteMode.SWORD.get()));
        if (inv.selected != 0) {
            inv.selected = 0;
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
        }

        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.setAirSupply(p.getMaxAirSupply());
        p.clearFire();
        p.setTicksFrozen(0);
        if (!p.hasEffect(MobEffects.NIGHT_VISION))
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, true, false, false));

        s.cooldowns();
        if (++s.regenTicks >= 200) {
            s.regenTicks = 0;
            d.putInt("shield", Math.min(SHIELD_MAX, d.getInt("shield") + 200));
        }
        Skills.tick(p, s);
        if (p.tickCount % 10 == 0) radar(p);

        int time = d.getInt("time") - 1;
        d.putInt("time", time);
        if (time <= 0) {
            p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
            return;
        }
        if (p.tickCount % 3 == 0) sync(p);
    }

    // ---- input ----
    public static void input(ServerPlayer p, int code, Vec3 vec) {
        if (code == Net.ACCEPT_WHITE) { enterWhite(p); return; }
        if (code == Net.DECLINE_WHITE) { data(p).putBoolean("offer", false); return; }
        if (!isWhite(p) || p.isDeadOrDying() || Execution.isFrozen(p) || Execution.isCaster(p)) return;
        Session s = session(p);
        if (code == Net.DASH_DIR) {
            if (s.dashing && vec.lengthSqr() > .5 && vec.lengthSqr() < 1.5) {
                Vec3 next = vec.normalize();
                if (next.distanceTo(s.dashDir) > .6) { // a sharp change of direction tears the air
                    Vec3 at = p.position().add(0, 1, 0);
                    Skills.fx(p, Net.FX_TURN, at, List.of(next), 1);
                    Skills.sound(p.serverLevel(), at, SoundEvents.ENDER_DRAGON_FLAP, 3f, 1.4f);
                }
                s.dashDir = next;
            }
            return;
        }
        switch (code) {
            case Net.LEFT_DOWN -> Skills.leftDown(p, s);
            case Net.LEFT_UP -> Skills.leftUp(p, s);
            case Net.RIGHT_DOWN -> Skills.rightDown(p, s);
            case Net.RIGHT_UP -> Skills.rightUp(p, s);
            case Net.DASH_DOWN -> {
                if (s.dashCd == 0) { s.dashing = true; s.dashDir = p.getLookAngle(); Skills.dashStart(p); }
            }
            case Net.DASH_UP -> { if (s.dashing) { s.dashing = false; s.dashCd = 6; p.setForcedPose(null); } }
            case Net.SPECIAL_DOWN -> {
                if (s.specialCd == 0 && s.grabbed == null) {
                    s.rHeld = true; s.rTicks = 0; s.lock = null;
                    s.leftHeld = s.rightHeld = false;
                }
            }
            case Net.SPECIAL_UP -> {
                if (s.rHeld) {
                    s.rHeld = false;
                    if (s.lock != null && s.lock.isAlive()) {
                        s.specialCd = 400;
                        Execution.start(p, s.lock);
                    }
                    s.lock = null;
                }
            }
            case Net.Q_DOWN -> { if (s.qCd == 0 && !s.rHeld) { s.qHeld = true; s.qTicks = 0; } }
            case Net.Q_UP -> Skills.qUp(p, s);
            case Net.DIM_OVERWORLD, Net.DIM_NETHER, Net.DIM_END -> {
                if (s.dimCd == 0) { s.dimCd = 60; s.reset(); travel(p, code); }
            }
            default -> { }
        }
        sync(p);
    }

    static void syncAll(ServerPlayer p) { sync(p); }

    private static void radar(ServerPlayer p) {
        List<Net.Dot> dots = new ArrayList<>();
        for (ServerPlayer other : p.serverLevel().players())
            if (other != p && !other.isSpectator() && other.isAlive() && other.distanceToSqr(p) <= 2000.0 * 2000.0)
                dots.add(new Net.Dot(other.getId(), other.getBoundingBox().getCenter(), 3));
        for (Entity e : p.serverLevel().getAllEntities()) {
            if (dots.size() >= 800) break;
            if (!(e instanceof LivingEntity living) || e instanceof net.minecraft.world.entity.player.Player
                    || e instanceof net.minecraft.world.entity.decoration.ArmorStand
                    || !living.isAlive() || e.distanceToSqr(p) > 500.0 * 500.0) continue;
            int type = e instanceof net.minecraft.world.entity.NeutralMob ? 1
                    : e instanceof net.minecraft.world.entity.monster.Enemy ? 2 : 0;
            dots.add(new Net.Dot(e.getId(), e.getBoundingBox().getCenter(), type));
        }
        PacketDistributor.sendToPlayer(p, new Net.Radar(dots));
    }

    private static void travel(ServerPlayer p, int code) {
        var key = code == Net.DIM_NETHER ? Level.NETHER : code == Net.DIM_END ? Level.END : Level.OVERWORLD;
        ServerLevel to = p.server.getLevel(key);
        if (to == null || to == p.serverLevel()) return;
        double scale = p.serverLevel().dimensionType().coordinateScale() / to.dimensionType().coordinateScale();
        int x = (int) Math.floor(p.getX() * scale), z = (int) Math.floor(p.getZ() * scale);
        int y;
        if (key == Level.END) {
            x = 100; z = 0; y = 70; // above the usual arrival point; you can fly
        } else if (key == Level.NETHER) {
            to.getChunk(x >> 4, z >> 4);
            y = -1;
            for (int i = 40; i < 110 && y < 0; i++) {
                var at = new net.minecraft.core.BlockPos(x, i, z);
                if (to.getBlockState(at).isAir() && to.getBlockState(at.above()).isAir()) y = i;
            }
            if (y < 0) {
                y = 70;
                to.setBlockAndUpdate(new net.minecraft.core.BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                to.setBlockAndUpdate(new net.minecraft.core.BlockPos(x, y + 1, z), Blocks.AIR.defaultBlockState());
            }
        } else {
            to.getChunk(x >> 4, z >> 4);
            y = to.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
        }
        // always arrive inside an open pocket so you can never be stuck in stone
        to.getChunk(x >> 4, z >> 4);
        BlockBreaker.sphere(to, new Vec3(x + .5, y + 1.5, z + .5), 3);
        p.teleportTo(to, x + .5, y, z + .5, p.getYRot(), p.getXRot());
    }
}
