package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cosmetics for a player whose cape layer wasn't called: Argentum Extras wraps each layer call and skips the cape
 * layer's when its "Capes" setting is off, which would hide every Badlion cosmetic, since they all draw from that layer
 * ({@link CapeLayerMixin}). After the layers, if the cape layer's callback didn't run, the non-cape cosmetics draw here
 * (audit 6 B3).
 */
@Mixin(LivingEntityRenderer.class)
abstract class CapeLayerFallbackMixin {
  @Inject(method = "renderLayers", at = @At("HEAD"))
  private void blcosmetics$layersStart(LivingEntity entity, float limb, float amount, float partial, float age, float yaw,
      float pitch, float scale, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.CapeLayerState.ran = false;
  }

  @Inject(method = "renderLayers", at = @At("RETURN"))
  private void blcosmetics$layersEnd(LivingEntity entity, float limb, float amount, float partial, float age, float yaw,
      float pitch, float scale, CallbackInfo ci) {
    if (blcosmetics.ModSwitch.on) BadlionCosmetics.layersEnd(this, entity, partial);
  }
}
