package blcosmetics.mixin;

import blcosmetics.spray.SpraySound;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.client.sound.system.SoundRegistry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Badlion's {@code badlion.spray} sound event, added after every sound reload ({@link SpraySound}). */
@Mixin(SoundManager.class)
abstract class SoundMixin {
  @Shadow @Final private SoundRegistry registry;

  /** Registers the spray sound; on every reload, switched off or not (see {@code MinecraftMixin.blcosmetics$sprayPack}). */
  @Inject(method = "reload", at = @At("TAIL"))
  private void blcosmetics$spraySound(ResourceManager manager, CallbackInfo ci) {
    SpraySound.register(registry);
  }
}
