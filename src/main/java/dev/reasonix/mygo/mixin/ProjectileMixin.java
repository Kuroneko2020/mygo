package dev.reasonix.mygo.mixin;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.aim.AimActionContext;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Rotates only the base direction supplied before vanilla uncertainty. */
@Mixin(Projectile.class)
abstract class ProjectileMixin {
	@ModifyArgs(
			method = "shoot(DDDFF)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/projectile/Projectile;"
							+ "getMovementToShoot(DDDFF)Lnet/minecraft/world/phys/Vec3;"
			),
			require = 1
	)
	private void mygo$rotateBaseDirection(Args args) {
		Projectile projectile = (Projectile) (Object) this;
		Direction3 rotated = ProjectileDirectionHook.rotate(
				projectile.getOwner(),
				new Direction3(args.get(0), args.get(1), args.get(2))
		);
		args.set(0, rotated.x());
		args.set(1, rotated.y());
		args.set(2, rotated.z());
	}
}

final class ProjectileDirectionHook {
	private ProjectileDirectionHook() {
	}

	static Direction3 rotate(Object projectileOwner, Direction3 originalDirection) {
		return AimActionContext.rotateProjectileDirection(
				projectileOwner,
				originalDirection
		);
	}
}
