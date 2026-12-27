package blcosmetics.mixin;

import blcosmetics.ui.Toasts;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion's notification menu draws over the finished frame (yq_1 after the game's render); the camera matrices Badlion's
 * own matrix mirror holds are captured where the camera is set up ({@link blcosmetics.render.CameraMatrices}). Both
 * places also start a new pass of the GL state guard ({@link blcosmetics.render.GlGuard#pass}: the world's, and the next
 * frame's).
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
  @Inject(method = "setupCamera(FI)V", at = @At("RETURN"))
  private void blcosmetics$camera(float partial, int pass, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.GlGuard.pass();
    blcosmetics.render.CameraMatrices.capture();
  }

  @Inject(method = "render(FJ)V", at = @At("TAIL"))
  private void blcosmetics$notifications(float partial, long nanos, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    Toasts.drawOverlay();
    blcosmetics.render.GlGuard.pass();
  }
}
