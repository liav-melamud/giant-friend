package com.liav.giant.mixin;

import com.liav.giant.Huge;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.AABB;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
public class HugeServerMoveMixin {
	@Inject(method = "isEntityCollidingWithAnythingNew", at = @At("HEAD"), cancellable = true)
	private void giantfriend$trustHugeMoves(LevelReader level, Entity e, AABB old, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player(e)) cir.setReturnValue(false);
	}
}
