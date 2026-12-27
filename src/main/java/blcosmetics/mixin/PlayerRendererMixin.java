package blcosmetics.mixin;

import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion's RenderPlayer draws the whole player with blending on ({@code bln.a}, research/src/bln.java:77-87):
 * {@code enableBlend; blendFuncSeparate(770, 771, 1, 0)} before the living-entity render, {@code disableBlend} after.
 * So skin pixels that are partly transparent blend instead of being cut at the 0.1 alpha test.
 */
@Mixin(PlayerRenderer.class)
abstract class PlayerRendererMixin {
  /**
   * {@code bln.a} first asks the player's emote controller to draw (research/src/bln.java:55-59): while an emote shows,
   * the whole vanilla draw (model, layers, arrows, cape layer) is skipped and the emote draws the body, items, cosmetics
   * and the name tag (unless "Hide name tags in emotes").
   */
  @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDFF)V", at = @At("HEAD"), cancellable = true)
  private void blcosmetics$emote(ClientPlayerEntity player, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
    // The body lives in Emotes.renderPlayer: a handler this small always inlines, so its CallbackInfo is never allocated (stage 16).
    if (blcosmetics.ModSwitch.on && blcosmetics.emote.Emotes.renderPlayer(player, (PlayerRenderer) (Object) this, x, y, z, partial)) ci.cancel();
  }

  @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDFF)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V"))
  private void blcosmetics$blendOn(ClientPlayerEntity player, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
  }

  @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDFF)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V", shift = At.Shift.AFTER))
  private void blcosmetics$blendOff(ClientPlayerEntity player, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlStateManager.disableBlend();
  }

  /** First person: your arm band on the arm just drawn ({@code bln.java:187-226} → {@code hooks/a}; audit 18 N7). */
  @Inject(method = "renderRightArm(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;)V", at = @At("TAIL"))
  private void blcosmetics$rightArmBand(ClientPlayerEntity player, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.BadlionCosmetics.renderFirstPersonArm(player, (PlayerRenderer) (Object) this, false);
  }

  @Inject(method = "renderLeftArm(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;)V", at = @At("TAIL"))
  private void blcosmetics$leftArmBand(ClientPlayerEntity player, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.BadlionCosmetics.renderFirstPersonArm(player, (PlayerRenderer) (Object) this, true);
  }
}
