package com.liav.giant.client.mixin;

import com.liav.giant.GiantEntity;

import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While she holds you, don't fill the screen with HER hearts (rows of orange ones) - only yours. */
@Mixin(Hud.class)
public class GiantHeartsMixin {
	@Inject(method = "getPlayerVehicleWithHealth", at = @At("RETURN"), cancellable = true)
	private void giantfriend$noGiantHearts(CallbackInfoReturnable<LivingEntity> cir) {
		if (cir.getReturnValue() instanceof GiantEntity) cir.setReturnValue(null);
	}
}
