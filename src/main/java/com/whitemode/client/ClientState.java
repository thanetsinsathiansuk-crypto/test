package com.whitemode.client;

import com.whitemode.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class ClientState {
    public static final class Info {
        public boolean white, offer, dashing, guardBack, frozen, locked;
        public int ticksLeft, shield, action, specialCd, guardAnim, variant;
        public int swingAge = 100, swingSide = 1, punchAge = 100;
        public float swingTilt;
        public Vec3 lockPos = Vec3.ZERO;
        public final Deque<Vec3> trail = new ArrayDeque<>();
    }

    private static final Map<UUID, Info> PLAYERS = new HashMap<>();
    static List<Net.Dot> dots = List.of();
    /** entity whose held item is being rendered right now (null = first person / GUI) */
    static LivingEntity rendering;

    public static Info get(UUID id) { return PLAYERS.computeIfAbsent(id, k -> new Info()); }

    public static Info local() {
        var p = Minecraft.getInstance().player;
        return p == null ? new Info() : get(p.getUUID());
    }

    private static boolean isLocal(UUID id) {
        var p = Minecraft.getInstance().player;
        return p != null && p.getUUID().equals(id);
    }

    static Set<Map.Entry<UUID, Info>> all() { return PLAYERS.entrySet(); }

    static void clear() { PLAYERS.clear(); dots = List.of(); }

    public static void onState(Net.State s) {
        Info i = get(s.id());
        i.white = s.white();
        i.offer = s.offer();
        i.ticksLeft = s.ticksLeft();
        i.shield = s.shield();
        i.action = s.action();
        if (!isLocal(s.id())) i.dashing = s.dashing(); // our own comes straight from the keyboard
        i.specialCd = s.specialCooldown();
        i.frozen = s.frozen();
        i.locked = s.locked();
        i.lockPos = s.lockPos();
        if (!i.white && isLocal(s.id())) dots = List.of();
    }

    public static void onRadar(Net.Radar radar) { dots = radar.dots(); }

    public static void onGuard(Net.Guard g) {
        Info i = get(g.id());
        i.guardAnim = 8;
        i.guardBack = g.back();
        i.variant++;
    }

    public static void onFx(Net.Fx fx) {
        Info i = get(fx.who());
        if (fx.kind() == Net.FX_FLURRY) {
            i.swingAge = 0;
            i.swingSide = fx.size() > 0 ? 1 : -1;
            i.swingTilt = fx.size() - i.swingSide * 1000;
        } else if (fx.kind() == Net.FX_PUNCH) i.punchAge = 0;
        WorldEffects.add(fx, isLocal(fx.who()));
    }
}
