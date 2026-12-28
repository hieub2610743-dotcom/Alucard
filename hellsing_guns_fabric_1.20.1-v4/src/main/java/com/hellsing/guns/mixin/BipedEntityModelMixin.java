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
        boolean raiseRight = rightMain ? mainIsGun : offIsGun;
        boolean raiseLeft = rightMain ? offIsGun : mainIsGun;
        boolean reloading = HellsingGunItem.isReloading(mainStack) || HellsingGunItem.isReloading(offStack);

        float pitchRad = MathHelper.clamp(this.head.pitch, -1.22f, 1.22f);
        float yawRad = MathHelper.clamp(this.head.yaw, -0.78f, 0.78f);

        if (reloading) {
            // Symmetrical crossed chest pose matching HellsingGunRenderer 3P Inverted Cross override
            if (raiseRight) {
                this.rightArm.pitch = -1.30f + pitchRad * 0.25f;
                this.rightArm.yaw = -0.42f + yawRad * 0.25f;
                this.rightArm.roll = 0.0f;
            }
            if (raiseLeft) {
                this.leftArm.pitch = -1.30f + pitchRad * 0.25f;
                this.leftArm.yaw = 0.42f + yawRad * 0.25f;
                this.leftArm.roll = 0.0f;
            }
            return;
        }

        if (raiseRight) {
            this.rightArm.pitch = -1.52f + pitchRad;
            this.rightArm.yaw = -0.06f + yawRad;
            this.rightArm.roll = 0.0f;
        }
        if (raiseLeft) {
            this.leftArm.pitch = -1.52f + pitchRad;
            this.leftArm.yaw = 0.06f + yawRad;
            this.leftArm.roll = 0.0f;
        }
    }
}
