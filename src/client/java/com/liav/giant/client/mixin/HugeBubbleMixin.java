package com.liav.giant.client.mixin;

import com.liav.giant.Huge;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.BubbleColumnAmbientSoundHandler;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BubbleColumnAmbientSoundHandler.class)
public class HugeBubbleMixin {
	@Shadow @Final private LocalPlayer player;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noBubbles(CallbackInfo ci) {
		if (Huge.player(player)) ci.cancel();
	}
}
