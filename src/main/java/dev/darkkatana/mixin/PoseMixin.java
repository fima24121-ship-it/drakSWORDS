package dev.darkkatana.mixin;

import dev.darkkatana.Fx;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hip fire with recoil and chambering, the katana combo, a ready stance and a sideways run with swinging arms. */
@Mixin(BipedEntityModel.class)
public abstract class PoseMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void dk$pose(LivingEntity entity, float limbAngle, float limbDistance, float age, float headYaw, float headPitch, CallbackInfo ci) {
        if (!(entity instanceof PlayerEntity p) || !Fx.holding(p)) return;
        int flags = Fx.flags(p);
        float[] po = Fx.pose(p);
        int type = po == null ? 0 : (int) po[0];
        float pr = po == null ? 0 : po[1];
        float pi = (float) Math.PI;
        if (!Fx.katanaMode(p)) { // shooting from the hip
            body.pitch = 0;
            body.yaw = 0;
            body.roll = 0;
            rightArm.pitch = -1.25f;
            rightArm.yaw = -0.12f;
            rightArm.roll = 0;
            leftArm.pitch = -0.55f;
            leftArm.yaw = 0.5f;
            if (type == 1) { // recoil: the arm kicks up and settles
                float k = 1 - pr;
                rightArm.pitch -= 0.6f * k;
                leftArm.pitch -= 0.3f * k;
            } else if (type == 2) { // chambering: the other hand works the weapon
                leftArm.pitch = -1.05f + MathHelper.sin(pr * pi * 2) * 0.4f;
                leftArm.yaw = 0.95f;
                rightArm.roll = 0.12f * MathHelper.sin(pr * pi);
            } else if (type == 6) { // a coin thrown up with the free hand
                leftArm.pitch = -2.7f * MathHelper.sin(pr * pi);
                leftArm.yaw = 0.15f;
            }
            return;
        }
        if (type == 7 || (flags & 4) != 0) { // dedicated F-skill wind-up: crouched, katana pulled back
            body.pitch = 0.24f;
            rightLeg.pitch = -0.35f;
            leftLeg.pitch = -0.35f;
            rightArm.pitch = 1.35f;
            rightArm.yaw = 0.45f;
            leftArm.pitch = -0.2f;
            leftArm.yaw = -0.2f;
            leftArm.roll = -0.08f;
            head.pitch = 0.3f;
            return;
        }
        if (type == 8 || (flags & 8) != 0) { // finishing pose: blade held forward after the dash
            body.pitch = -0.18f;
            rightLeg.pitch = 0.15f;
            leftLeg.pitch = -0.1f;
            rightArm.pitch = -1.45f;
            rightArm.yaw = 0.05f;
            leftArm.pitch = 0.25f;
            leftArm.yaw = -0.3f;
            leftArm.roll = -0.12f;
            return;
        }
        if (type >= 3 && type <= 5) { // combo: left cut, right cut, then a thrust
            int step = type - 3;
            if (step < 2) {
                float dir = step == 0 ? 1 : -1;
                float yaw = dir * (1.1f - 2.2f * pr);
                body.yaw = yaw * 0.18f;
                body.pitch = 0.12f;
                rightLeg.pitch = MathHelper.sin(pr * pi) * 0.12f;
                leftLeg.pitch = -MathHelper.sin(pr * pi) * 0.12f;
                rightArm.pitch = -1.35f;
                rightArm.yaw = yaw;
                leftArm.pitch = 0.2f - 0.25f * MathHelper.sin(pr * pi);
                leftArm.yaw = -0.2f - 0.15f * dir;
                leftArm.roll = -0.15f * dir;
            } else {
                float s = MathHelper.sin(pr * pi);
                body.pitch = -0.16f;
                rightLeg.pitch = 0.2f;
                leftLeg.pitch = -0.1f;
                rightArm.pitch = -1.5f - 0.25f * s;
                rightArm.yaw = 0;
                leftArm.pitch = -0.15f;
                leftArm.yaw = -0.2f;
                leftArm.roll = -0.1f;
            }
            return;
        }
        boolean run = (flags & 2) != 0 || p.isSprinting() || limbDistance > 0.75f;
        if (run) { // turned sideways (see the renderer), arms swinging in turn, knees high
            body.pitch = 0.12f;
            body.roll = 0.08f;
            float swing = MathHelper.sin(limbAngle * 0.66f);
            rightArm.pitch = 0.75f + swing * 0.85f;
            leftArm.pitch = 0.75f - swing * 0.85f;
            rightArm.roll = 0.14f;
            leftArm.roll = -0.14f;
            rightArm.yaw = 0;
            leftArm.yaw = 0;
            float legs = 1.9f * Math.min(1, limbDistance + 0.3f);
            rightLeg.pitch = MathHelper.cos(limbAngle * 0.8f) * legs;
            leftLeg.pitch = -MathHelper.cos(limbAngle * 0.8f) * legs;
            head.yaw = -0.61f;
            head.pitch = 0.15f;
            return;
        }
        boolean shadowIdle = (flags & 1) != 0 && limbDistance < 0.05f;
        if (shadowIdle) { // shadow mode, standing: head and katana low, trembling
            body.pitch = 0.1f;
            float shake = MathHelper.sin(age * 2.3f) * 0.035f;
            rightArm.pitch = 0.12f + shake;
            rightArm.roll = 0.08f;
            leftArm.pitch = 0.05f - shake;
            leftArm.roll = -0.08f;
            head.pitch = 0.6f;
            return;
        }
        // one-handed ready stance: right hand presents the katana, left arm stays relaxed for balance
        body.pitch = -0.04f;
        rightArm.pitch = -1.05f;
        rightArm.yaw = -0.15f;
        rightArm.roll = 0;
        leftArm.pitch = 0.15f;
        leftArm.yaw = -0.25f;
        leftArm.roll = -0.12f;
        if (limbDistance > 0.05f) { // slow, proud walk
            rightLeg.pitch = MathHelper.cos(limbAngle * 0.45f) * 1.1f * limbDistance;
            leftLeg.pitch = -MathHelper.cos(limbAngle * 0.45f) * 1.1f * limbDistance;
        }
    }
}
