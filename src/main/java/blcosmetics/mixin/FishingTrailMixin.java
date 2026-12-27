package blcosmetics.mixin;

import blcosmetics.render.particle.Emitters;
import net.minecraft.client.render.entity.FishingBobberRenderer;
import net.minecraft.entity.FishingBobberEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Projectile trails on fishing hooks: Badlion's {@code RenderFish.doRender} calls {@code hooks/l.a(angler, eyes)} (biz.java:97-98). */
@Mixin(FishingBobberRenderer.class)
abstract class FishingTrailMixin {
  @Inject(method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V", at = @At("TAIL"))
  private void blcosmetics$trail(FishingBobberEntity hook, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (hook.thrower != null) {
      Vec3d eyes = hook.getEyePosition(partial);
      Emitters.projectile(hook.thrower, (float) eyes.x, (float) eyes.y, (float) eyes.z, hook.isOnFire() ? 0xF000F0 : hook.getLightLevel(partial));
    }
  }
}
