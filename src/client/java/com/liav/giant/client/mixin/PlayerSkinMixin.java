package com.liav.giant.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.liav.giant.client.SkinSwap;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;

/** When you and the giant swap roles (with skins), YOU are drawn with her skin. */
@Mixin(AbstractClientPlayer.class)
public abstract class PlayerSkinMixin {
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void giantfriend$swapSkin(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin swapped = SkinSwap.skinFor((AbstractClientPlayer) (Object) this, cir.getReturnValue());
		if (swapped != null) cir.setReturnValue(swapped);
	}
}
