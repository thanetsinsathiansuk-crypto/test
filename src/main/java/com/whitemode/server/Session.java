package com.whitemode.server;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Short-lived per-player combat state (not saved). */
final class Session {
    boolean leftHeld, rightHeld, rHeld, qHeld, dashing;
    int leftTicks, rightTicks, rTicks, qTicks, leftCd, sweepCd, flurryCd, dashCd, specialCd, qCd, dimCd, regenTicks;
    long lastFlurry;
    int flurrySide = 1;
    float grabDamage;
    LivingEntity lock, grabbed;
    Vec3 dashDir = Vec3.ZERO;
    final List<Vec3> samples = new ArrayList<>();

    /** While attacking with a held button or skill the automatic guard is off. */
    boolean busy() { return leftHeld || rightHeld || rHeld || qHeld; }

    void reset() {
        leftHeld = rightHeld = rHeld = qHeld = dashing = false;
        lock = grabbed = null;
    }

    void cooldowns() {
        if (leftCd > 0) leftCd--;
        if (sweepCd > 0) sweepCd--;
        if (flurryCd > 0) flurryCd--;
        if (dashCd > 0) dashCd--;
        if (specialCd > 0) specialCd--;
        if (qCd > 0) qCd--;
        if (dimCd > 0) dimCd--;
    }
}
