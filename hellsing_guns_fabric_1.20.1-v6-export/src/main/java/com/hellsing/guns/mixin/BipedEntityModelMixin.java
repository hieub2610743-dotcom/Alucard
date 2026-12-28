package com.hellsing.guns.mixin;

import com.hellsing.guns.HellsingGunsMod;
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
 * Third-person arm pose for Hellsing guns:
 * - Idle/shooting: straight forward aiming matching head pitch/yaw.
 * - Reloading: exact shoulder angles solved against Steve/Alex fist center (±1, 8.5, 0 px)
 *   and synchronized to the guns using HellsingGunItem.computeCrossBlend().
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

        float progress = Math.max(
            HellsingGunItem.getReloadProgress(mainStack),
            HellsingGunItem.getReloadProgress(offStack)
        );
        float blend = HellsingGunItem.computeCrossBlend(progress);

        float pitchRad = MathHelper.clamp(this.head.pitch, -1.22f, 1.22f);
        float yawRad = MathHelper.clamp(this.head.yaw, -0.78f, 0.78f);

        if (raiseRight) {
            boolean rightJackal = ((HellsingGunItem) rightStack.getItem()).getGunType().isJackal;
            // Casull (horizontal, front z=0.540) | Jackal (vertical, rear z=0.415)
            float tgtPitch = rightJackal ? -1.697f : -1.508f;
            float tgtYaw   = rightJackal ? -0.801f : -0.359f;
            this.rightArm.pitch = MathHelper.lerp(blend, -1.52f + pitchRad, tgtPitch + pitchRad * 0.15f);
            this.rightArm.yaw   = MathHelper.lerp(blend, -0.06f + yawRad,   tgtYaw + yawRad * 0.15f);
            this.rightArm.roll  = 0.0f;
        }
        if (raiseLeft) {
            boolean leftJackal = ((HellsingGunItem) leftStack.getItem()).getGunType().isJackal;
            float tgtPitch = leftJackal ? -1.697f : -1.508f;
            float tgtYaw   = leftJackal ?  0.801f :  0.359f;
            this.leftArm.pitch = MathHelper.lerp(blend, -1.52f + pitchRad, tgtPitch + pitchRad * 0.15f);
            this.leftArm.yaw   = MathHelper.lerp(blend,  0.06f + yawRad,   tgtYaw + yawRad * 0.15f);
            this.leftArm.roll  = 0.0f;
        }
    }
}
