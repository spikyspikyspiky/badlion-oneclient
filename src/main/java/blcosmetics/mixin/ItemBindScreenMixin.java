package blcosmetics.mixin;

import blcosmetics.ui.ItemBinds;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.BookEditScreen;
import net.minecraft.client.gui.screen.game.SignEditScreen;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The per-item binds while a screen is open: Badlion's {@code GuiScreen.handleInput} ({@code axu.p}, axu.java:474-483)
 * offers each key event to its keybind manager first, except in the book and sign editors ({@code ayo}, {@code aze}),
 * and the screen doesn't see a key a bind used. Chat, anvils and the menus' search fields are covered by the text-field
 * flag instead ({@link ItemBinds#textFocused}, {@code yq_1.Ai()} in gj_2.java:226): a bound letter typed there is typed.
 */
@Mixin(Screen.class)
abstract class ItemBindScreenMixin {
  @Inject(method = "handleKeyboard", at = @At("HEAD"), cancellable = true)
  private void blcosmetics$itemBinds(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    Object self = this;
    if (self instanceof BookEditScreen || self instanceof SignEditScreen) return;
    if (ItemBinds.key(Keyboard.getEventKey(), Keyboard.getEventKeyState())) ci.cancel();
  }
}
