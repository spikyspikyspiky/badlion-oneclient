package blcosmetics.mixin;

import blcosmetics.PlayerData;
import blcosmetics.emote.Emotes;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The per-player state field ({@link PlayerData}), the emote tick at the end of the player's update ({@code wn.java:250}:
 * {@code controller.d(this)}), and the integrated server's damage to your own player stopping your emote
 * ({@code wn.java:745}).
 */
@Mixin(PlayerEntity.class)
abstract class PlayerEntityMixin implements PlayerData.Holder {
  @Unique private PlayerData blcosmetics$data;

  @Override
  public PlayerData blcosmetics$data() {
    PlayerData d = blcosmetics$data;
    if (d == null) blcosmetics$data = d = new PlayerData();
    return d;
  }

  @Inject(method = "tick", at = @At("TAIL"))
  private void blcosmetics$emoteTick(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    PlayerEntity self = (PlayerEntity) (Object) this;
    if (self.world != null && self.world.isClient) Emotes.tick(self);
  }

  @Inject(method = "applyDamage", at = @At("TAIL"))
  private void blcosmetics$damaged(DamageSource source, float amount, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    PlayerEntity self = (PlayerEntity) (Object) this;
    if (self.world == null || self.world.isClient || self.isInvulnerable(source)) return;
    Minecraft mc = Minecraft.getInstance();
    if (mc.player != null && self.getUuid().equals(mc.player.getUuid())) mc.executeTask(Emotes::onLocalDamaged);
  }
}
