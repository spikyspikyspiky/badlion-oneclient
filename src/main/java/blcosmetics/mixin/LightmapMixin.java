package blcosmetics.mixin;

import blcosmetics.render.ItemCosmetics;
import net.minecraft.client.render.platform.GLX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** {@code aF.cGe}: the lightmap coordinate last set on unit 1 (Badlion records it where the hand and entities set it). */
@Mixin(GLX.class)
abstract class LightmapMixin {
  @Inject(method = "multiTexCoord2f", at = @At("HEAD"))
  private static void blcosmetics$light(int target, float x, float y, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (target == GLX.GL_TEXTURE1) {
      ItemCosmetics.lightX = (int) x;
      ItemCosmetics.lightY = (int) y;
    }
  }
}
