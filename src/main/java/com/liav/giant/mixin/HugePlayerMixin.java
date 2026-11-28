package com.liav.giant.mixin;

import com.liav.giant.Huge;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class HugePlayerMixin {
	@Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
	private void giantfriend$alwaysFits(Pose pose, CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player((Entity) (Object) this)) cir.setReturnValue(true);
	}
}
