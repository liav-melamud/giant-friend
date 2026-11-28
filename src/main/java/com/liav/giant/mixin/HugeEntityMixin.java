package com.liav.giant.mixin;

import com.liav.giant.Huge;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No lag when you are huge. */
@Mixin(Entity.class)
public abstract class HugeEntityMixin {
	@Shadow protected abstract void clearMovementThisTick();

	// blocks "inside" you (fire, water, cactus...) - far too many to look at
	@Inject(method = "applyEffectsFromBlocks()V", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noBlockEffects(CallbackInfo ci) {
		if (!Huge.player((Entity) (Object) this)) return;
		clearMovementThisTick(); // or the old steps pile up and are all checked at once later (a long freeze)
		ci.cancel();
	}

	@Inject(method = "applyEffectsFromBlocks(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noBlockEffectsMoving(Vec3 from, Vec3 to, CallbackInfo ci) {
		if (Huge.player((Entity) (Object) this)) ci.cancel();
	}

	// you bump into things only with a small box around your middle, near your feet
	@Redirect(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
	private AABB giantfriend$smallFeet(Entity self) {
		AABB b = self.getBoundingBox();
		if (!Huge.player(self)) return b;
		double x = (b.minX + b.maxX) / 2, z = (b.minZ + b.maxZ) / 2;
		return new AABB(x - 3, b.minY, z - 3, x + 3, b.minY + 2, z + 3);
	}

	@Inject(method = "updateFluidInteraction", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noFluids(CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player((Entity) (Object) this)) cir.setReturnValue(false);
	}

	@Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noSuffocating(CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player((Entity) (Object) this)) cir.setReturnValue(false);
	}

	@Inject(method = "fudgePositionAfterSizeChange", at = @At("HEAD"), cancellable = true)
	private void giantfriend$noFreeSpaceSearch(EntityDimensions old, CallbackInfoReturnable<Boolean> cir) {
		if (Huge.player((Entity) (Object) this)) cir.setReturnValue(false);
	}
}
