package blcosmetics.mixin;

import blcosmetics.ui.ItemBinds;
import net.minecraft.client.options.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The per-item binds in the world's input loops: Badlion's {@code KeyBinding.setKeyBindState} ({@code avb.a(int,
 * boolean)}, avb.java:42-55) hands every key and mouse event (mouse as {@code button - 100}) that isn't a key repeat to
 * its keybind manager ({@code db_2.jI.e}) first.
 */
@Mixin(KeyBinding.class)
abstract class ItemBindKeyMixin {
  @Inject(method = "set", at = @At("HEAD"))
  private static void blcosmetics$itemBinds(int code, boolean down, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (!Keyboard.isRepeatEvent() || code < 0) ItemBinds.key(code, down);
  }
}
