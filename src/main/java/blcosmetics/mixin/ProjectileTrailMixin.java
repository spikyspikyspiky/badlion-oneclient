package blcosmetics.mixin;

import blcosmetics.render.particle.Emitters;
import net.minecraft.client.render.entity.ArrowRenderer;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Projectile trails: Badlion's {@code RenderArrow.doRender} ends with {@code hooks/l.a(shooter, eyes)} when a player shot
 * the arrow (bih.java:83-86); the shooter's projectile cosmetic spawns its particles there, every frame.
 */
@Mixin(ArrowRenderer.class)
abstract class ProjectileTrailMixin {
  @Inject(method = "render(Lnet/minecraft/entity/projectile/ArrowEntity;DDDFF)V", at = @At("TAIL"))
  private void blcosmetics$trail(ArrowEntity arrow, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (arrow.shooter instanceof PlayerEntity shooter) {
      Vec3d eyes = arrow.getEyePosition(partial);
      Emitters.projectile(shooter, (float) eyes.x, (float) eyes.y, (float) eyes.z, arrow.isOnFire() ? 0xF000F0 : arrow.getLightLevel(partial));
    }
  }
}
