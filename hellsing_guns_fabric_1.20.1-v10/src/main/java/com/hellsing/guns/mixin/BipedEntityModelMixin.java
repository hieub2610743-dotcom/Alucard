package com.hellsing.guns.mixin;

import com.hellsing.guns.HellsingGunsMod;
import com.hellsing.guns.client.HellsingAnimationUtil;
import com.hellsing.guns.item.HellsingGunItem;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Third-person arm pose for Hellsing guns (v9):
 * - Smooth per-entity, per-arm staggered reload choreography matching HellsingGunRenderer.
 * - Curved elbow swing arc during entry/exit so shoulders glide organically instead of sliding stiffly.
 * - Subtle idle breathing sway that fades smoothly to 0 during the Inverted Cross lock.
 */
@Mixin(BipedEntityModel.class)
public abstract class BipedEntityModelMixin<T extends LivingEntity> {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void hellsingGuns$poseArmsThirdPerson(
        T entity, float limbAngle, float limbDistance,
        float animationProgress, float headYaw, float headPitch, CallbackInfo ci
    ) {
        ItemStack mainStack = entity.getMainHandStack();
        ItemStack offStack = entity.getOffHandStack();
        boolean mainIsGun = HellsingGunsMod.isHellsingGun(mainStack);
        boolean offIsGun = HellsingGunsMod.isHellsingGun(offStack);
        if (!mainIsGun && !offIsGun) {
            return;
        }

        boolean rightMain = entity.getMainArm() == Arm.RIGHT;
        ItemStack rightStack = rightMain ? mainStack : offStack;
        ItemStack leftStack = rightMain ? offStack : mainStack;
        boolean raiseRight = !rightStack.isEmpty() && HellsingGunsMod.isHellsingGun(rightStack);
        boolean raiseLeft = !leftStack.isEmpty() && HellsingGunsMod.isHellsingGun(leftStack);

        boolean dualReload = (raiseRight && HellsingGunItem.isDualReloading(rightStack))
            || (raiseLeft && HellsingGunItem.isDualReloading(leftStack));

        float pitchRad = MathHelper.clamp(this.head.pitch, -1.22f, 1.22f);
        float yawRad = MathHelper.clamp(this.head.yaw, -0.78f, 0.78f);
        float idleBreath = MathHelper.sin(animationProgress * 0.067f) * 0.022f;

        if (raiseRight) {
            boolean rightJackal = ((HellsingGunItem) rightStack.getItem()).getGunType().isJackal;
            float pR = HellsingAnimationUtil.getSmoothThirdPersonProgress(entity, Arm.RIGHT, rightStack);
            float blendR = HellsingAnimationUtil.computeCrossBlend(pR, rightJackal, dualReload);
            float arcR = MathHelper.sin(blendR * MathHelper.PI);
            float tgtPitch = rightJackal ? -1.697f : -1.508f;
            float tgtYaw   = rightJackal ? -0.801f : -0.359f;

            this.rightArm.pitch = MathHelper.lerp(blendR, -1.52f + pitchRad + idleBreath, tgtPitch + pitchRad * 0.15f);
            this.rightArm.yaw   = MathHelper.lerp(blendR, -0.06f + yawRad, tgtYaw + yawRad * 0.15f);
            this.rightArm.roll  = -0.12f * arcR;
        }
        if (raiseLeft) {
            boolean leftJackal = ((HellsingGunItem) leftStack.getItem()).getGunType().isJackal;
            float pL = HellsingAnimationUtil.getSmoothThirdPersonProgress(entity, Arm.LEFT, leftStack);
            float blendL = HellsingAnimationUtil.computeCrossBlend(pL, leftJackal, dualReload);
            float arcL = MathHelper.sin(blendL * MathHelper.PI);
            float tgtPitch = leftJackal ? -1.697f : -1.508f;
            float tgtYaw   = leftJackal ?  0.801f :  0.359f;

            this.leftArm.pitch = MathHelper.lerp(blendL, -1.52f + pitchRad + idleBreath * 0.9f, tgtPitch + pitchRad * 0.15f);
            this.leftArm.yaw   = MathHelper.lerp(blendL,  0.06f + yawRad, tgtYaw + yawRad * 0.15f);
            this.leftArm.roll  =  0.12f * arcL;
        }
    }
}
