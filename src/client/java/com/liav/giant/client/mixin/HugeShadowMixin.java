package com.liav.giant.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A giant's shadow covers thousands of blocks and is rebuilt every frame - keep it small. */
@Mixin(LivingEntityRenderer.class)
public class HugeShadowMixin {
	@Inject(method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F", at = @At("RETURN"), cancellable = true)
	private void giantfriend$smallerShadow(LivingEntityRenderState state, CallbackInfoReturnable<Float> cir) {
		if (cir.getReturnValueF() > 8f) cir.setReturnValue(8f);
	}
}
