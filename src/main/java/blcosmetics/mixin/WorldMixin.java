package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The player tracker's subscription follows the remote players in your world, as Badlion's {@code adm.a(pk)} /
 * {@code adm.b(pk)} do for {@code bex} (EntityOtherPlayerMP), research/src/adm.java:779-791.
 */
@Mixin(World.class)
abstract class WorldMixin {
  @Inject(method = "notifyEntityAdded", at = @At("HEAD"))
  private void blcosmetics$added(Entity e, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (e instanceof RemoteClientPlayerEntity p) BadlionCosmetics.TRACKER.addPlayer(p.getUuid());
    // fo_2 for your own player (a respawn or dimension change) drops a picked spray (ym_0.java:842-844)
    if (e instanceof net.minecraft.client.entity.living.player.LocalClientPlayerEntity) blcosmetics.spray.Sprays.dropPick();
  }

  @Inject(method = "notifyEntityRemoved", at = @At("HEAD"))
  private void blcosmetics$removed(Entity e, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (e instanceof RemoteClientPlayerEntity p) BadlionCosmetics.TRACKER.removePlayer(p.getUuid());
  }
}
