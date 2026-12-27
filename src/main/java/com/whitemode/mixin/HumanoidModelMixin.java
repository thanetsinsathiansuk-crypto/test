package com.whitemode.mixin;

import com.whitemode.Net;
import com.whitemode.client.ClientState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Third person arm poses for the glass sword. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void whitemode$pose(LivingEntity entity, float a, float b, float c, float d, float e, CallbackInfo ci) {
        if (!(entity instanceof Player)) return;
        ClientState.Info i = ClientState.get(entity.getUUID());
        if (!i.white) return;
        float pi = (float) Math.PI, half = pi / 2;
        boolean low = i.shield < 1500;
        if (i.dashing) { // diving pose: both hands above the head holding the sword, legs straight
            whitemode$set(rightArm, -pi, 0, .28f);
            whitemode$set(leftArm, -pi, 0, -.28f);
            whitemode$set(rightLeg, 0, 0, .02f);
            whitemode$set(leftLeg, 0, 0, -.02f);
            head.xRot = -1.25f;
            hat.xRot = head.xRot;
            return;
        }
        if (i.action == Net.R_CHARGE) {
            whitemode$set(rightArm, -1.35f, -.3f, 0);
            whitemode$set(leftArm, -1.35f, .65f, 0);
        } else if (i.action == Net.R_LOCK || i.action == Net.AIM) {
            whitemode$set(rightArm, -half + head.xRot, head.yRot, 0);
            if (i.action == Net.R_LOCK) whitemode$set(leftArm, -half + head.xRot, head.yRot + .55f, 0);
        } else if (i.swingAge < 6) {
            float p = Math.min(1, i.swingAge / 4f);
            float side = i.swingSide * (1 - 2 * p);
            float tilt = (float) Math.toRadians(i.swingTilt);
            whitemode$set(rightArm, -half - side * tilt, -side * 1.1f, 0);
        } else if (i.guardAnim > 0) {
            float t = (8 - i.guardAnim) / 8f;
            float wave = (float) Math.sin(t * pi * 2);
            float push = (float) Math.sin(t * pi);
            if (i.guardBack) {
                if (i.variant % 2 == 0) whitemode$set(rightArm, .55f + push * .45f, .2f, .15f); // low sweep behind the back
                else whitemode$set(rightArm, -3.35f - push * .25f, 0, .35f); // over the shoulder
                if (low) whitemode$set(leftArm, .6f + push * .3f, 0, .1f);
            } else {
                whitemode$set(rightArm, -1.3f + (i.variant % 3 == 2 ? wave * .8f : .2f), wave * (i.variant % 3 == 1 ? -.9f : .9f), 0);
                if (low) whitemode$set(leftArm, -1.4f, .7f, 0);
            }
        }
        if (i.punchAge < 7) whitemode$set(leftArm, -half + head.xRot, head.yRot + .1f, 0);
        else if (i.action == Net.GRAB) whitemode$set(leftArm, -half - .2f + head.xRot, head.yRot, 0);
    }

    private static void whitemode$set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
