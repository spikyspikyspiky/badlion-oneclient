package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.CapeLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion draws every cosmetic from the cape layer's slot ({@code bkp} calls {@code ap_2.renderCosmetic}) and draws the
 * vanilla cape only when no Badlion cape was drawn. This does the same: the cosmetics draw first, and the rest of the
 * layer (vanilla's cape, or LegacyWaveyCapes', Poly+'s and OptiFine-style capes that hook it) is skipped when a Badlion
 * cape replaced it. LegacyWaveyCapes replaces this method from its own HEAD inject at priority 1000; HEAD callbacks run
 * lowest priority first. The Lunar mod's CapeLayer mixin is also HEAD, priority 500, and cancels for a player wearing a
 * Lunar cape — so at an equal priority the order is undefined and a Lunar cape could suppress every Badlion cosmetic
 * (hats, wings, shields too, since they all draw from this one callback). Priority 400 makes this run before both
 * Lunar's and WaveyCapes' callbacks, so Badlion cosmetics always draw (M10).
 */
@Mixin(value = CapeLayer.class, priority = 400)
abstract class CapeLayerMixin {
  @Shadow @Final private PlayerRenderer parent;

  @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;FFFFFFF)V", at = @At("HEAD"), cancellable = true)
  private void blcosmetics$cosmetics(ClientPlayerEntity player, float limb, float amount, float partial, float age,
      float yaw, float pitch, float scale, CallbackInfo ci) {
    if (blcosmetics.ModSwitch.on && BadlionCosmetics.capeLayer(player, parent, partial)) ci.cancel();
  }
}
