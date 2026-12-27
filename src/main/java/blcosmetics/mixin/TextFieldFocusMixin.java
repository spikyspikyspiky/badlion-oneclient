package blcosmetics.mixin;

import blcosmetics.ui.ItemBinds;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion's {@code GuiTextField.setFocused} ({@code avw.b}, avw.java:459-469): gaining focus sets the text-field flag
 * ({@code yq_1.bc(true)}), losing it clears the flag only if the field had focus. Chat focuses its field in
 * {@code initGui} (awv.java:56), so per-item binds stay off while chat is open.
 */
@Mixin(TextFieldWidget.class)
abstract class TextFieldFocusMixin {
  @Shadow private boolean focused;

  @Inject(method = "setFocused", at = @At("HEAD"))
  private void blcosmetics$textFocus(boolean focus, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (focus) ItemBinds.textFocused = true;
    else if (focused) ItemBinds.textFocused = false;
  }
}
