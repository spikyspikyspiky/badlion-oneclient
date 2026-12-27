package blcosmetics.mixin;

import blcosmetics.Icons;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Badlion's Tab icons in the Lunar mod's layout: the player's name column grows 9, the icon goes at the name's x with
 * the name 9 right, and the icons draw after the whole list (so Argentum's batched slot backgrounds can't cover them).
 * The name string is left alone, so HyInfo's prefixes still work, and the ping isn't touched. Priority 1100: next to
 * the Lunar mod's wrapper of the same name draws (priority 1000) this one is the outer, so the Badlion icon takes the
 * name's x and the Lunar logo follows it.
 */
@Mixin(value = PlayerTabOverlay.class, priority = 1100)
abstract class PlayerTabOverlayMixin {
  @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderer;getWidth(Ljava/lang/String;)I", ordinal = 0))
  private int blcosmetics$nameWidth(TextRenderer font, String name, Operation<Integer> original, @Local PlayerInfo info) {
    if (!blcosmetics.ModSwitch.on) return original.call(font, name);
    return original.call(font, name) + Icons.tabWidth(info);
  }

  // The spectator and normal name draws (0 is the header, 3 the footer).
  @WrapOperation(method = "render", at = {
      @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderer;drawWithShadow(Ljava/lang/String;FFI)I", ordinal = 1),
      @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderer;drawWithShadow(Ljava/lang/String;FFI)I", ordinal = 2)})
  private int blcosmetics$name(TextRenderer font, String name, float x, float y, int color, Operation<Integer> original, @Local PlayerInfo info) {
    if (!blcosmetics.ModSwitch.on) return original.call(font, name, x, y, color);
    return original.call(font, name, Icons.tabNameX(info, x, y), y, color);
  }

  @WrapMethod(method = "render", order = 2000)
  private void blcosmetics$drawIcons(int width, Scoreboard scoreboard, ScoreboardObjective objective, Operation<Void> original) {
    if (!blcosmetics.ModSwitch.on) {
      original.call(width, scoreboard, objective);
      return;
    }
    try {
      original.call(width, scoreboard, objective);
    } finally {
      Icons.drawTab();
    }
  }
}
