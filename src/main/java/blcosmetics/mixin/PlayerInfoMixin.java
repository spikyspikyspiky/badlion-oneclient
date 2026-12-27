package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion queues a player's cosmetic lookup when their skin is first loaded ({@code bdc.j}, research/src/bdc.java:112-118).
 * The HD skin is a value hook, not a cancellable {@code @Inject}: it allocates nothing, so it costs the same whether or
 * not C2 inlines it (stage 16: a callback object per skin read showed up in the switched-off crowd's allocation).
 */
@Mixin(PlayerInfo.class)
abstract class PlayerInfoMixin {
  @Shadow @Final private GameProfile profile;

  @Shadow private boolean waitingForTextures;

  /** Runs only until the player's skin is requested (after that {@code getSkinTexture} no longer calls it). */
  @Inject(method = "registerTextures", at = @At("HEAD"))
  private void blcosmetics$lookup(CallbackInfo ci) {
    if (blcosmetics.ModSwitch.on && !waitingForTextures) BadlionCosmetics.playerSeen(profile);
  }

  /**
   * {@code bdc.g()} (bdc.java:86-92): after registering the textures, {@code R.getPlayerSkin} answers the HD skin, so
   * the tab list and spectator heads use it too, not only the in-world model (audit 6 C3).
   */
  @ModifyReturnValue(method = "getSkinTexture", at = @At("RETURN"))
  private Identifier blcosmetics$hdSkin(Identifier skin) {
    if (!blcosmetics.ModSwitch.on) return skin;
    Identifier hd = blcosmetics.render.HdSkins.skin(profile.getId());
    return hd != null ? hd : skin;
  }
}
