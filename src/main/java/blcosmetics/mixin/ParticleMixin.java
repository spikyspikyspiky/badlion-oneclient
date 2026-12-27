package blcosmetics.mixin;

import blcosmetics.render.particle.Emitters;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion draws its cosmetic particles on the WORLD_RENDER event, which its patched {@code EntityRenderer.renderWorldPass}
 * fires after the translucent pass and the clouds and before the hand (research/src/bfk.java:1193-1196).
 */
@Mixin(GameRenderer.class)
abstract class ParticleMixin {
  @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE_STRING",
      target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
  private void blcosmetics$particles(int pass, float partial, long nanos, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.GlGuard.pass(); // stage 20: the world's last pass reads the inherited GL state once (GlGuard)
    blcosmetics.spray.Sprays.render(); // the same event: aFM.bwB (ym_0.java:827-829)
    Emitters.renderWorld();
    blcosmetics.render.BeamGlow.compositeWorld(); // hooks/m.KX: then the beam glow of held items in the world
  }

  /** {@code fz_1} after {@code renderWorld} (bfk.java:860-861): {@code hooks/m.KY}, the first-person beam glow. */
  @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER))
  private void blcosmetics$hand(float partial, long nanos, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.GlGuard.pass(); // stage 20: after the world, the GUI's pass (GlGuard)
    blcosmetics.render.BeamGlow.compositeFirstPerson();
  }
}
