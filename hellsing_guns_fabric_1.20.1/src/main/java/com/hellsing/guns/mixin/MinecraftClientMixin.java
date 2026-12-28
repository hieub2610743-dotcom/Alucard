package com.hellsing.guns.mixin;

import com.hellsing.guns.HellsingGunsClient;
import com.hellsing.guns.HellsingGunsMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Shadow
    @Nullable
    public ClientPlayerEntity player;

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void hellsingGuns$leftClickShoot(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null && HellsingGunsMod.isHoldingGunInMainHand(this.player)) {
            HellsingGunsClient.triggerShot(this.player);
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void hellsingGuns$disableBlockBreaking(boolean breaking, CallbackInfo ci) {
        if (this.player != null && HellsingGunsMod.isHoldingGunInMainHand(this.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void hellsingGuns$disableRightClickUse(CallbackInfo ci) {
        if (this.player != null && HellsingGunsMod.isHoldingAnyGun(this.player)) {
            ci.cancel();
        }
    }
}
