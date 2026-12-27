package blcosmetics.mixin;

import blcosmetics.render.particle.Emitters;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Badlion's client tick runs {@code aCY.brY} (the particle spawn flag) and {@code db.jt.tick()} (research/src/net/badlion/a/db_2.java:729-733). */
@Mixin(Minecraft.class)
abstract class ParticleTickMixin {
  @Inject(method = "tick", at = @At("TAIL"))
  private void blcosmetics$particleTick(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    Emitters.clientTick();
  }
}
