package com.liav.giant.mixin;

import com.liav.giant.Huge;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class HugeLivingMixin {
	@Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noSuffocating(CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player((Entity) (Object) this)) cir.setReturnValue(false);
	}
}
