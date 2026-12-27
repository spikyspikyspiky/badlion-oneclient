package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import blcosmetics.DebugText;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.overlay.DebugOverlay;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.Window;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DebugOverlay.class)
abstract class DebugOverlayMixin {
  @Shadow @Final private Minecraft minecraft;
  @Shadow @Final private TextRenderer textRenderer;

  @Shadow protected abstract List<String> getSystemInfo();

  /**
   * Adds the mod's lines to F3's left column, laid out so they never reach the right-hand column at any GUI scale: each
   * row gets the room left of that row's right-hand line ({@code getSystemInfo}, other mods' lines included), drawn
   * right-aligned. Vanilla's boxes: the left one spans x 1..width+3, the right one starts 3 px left of its text; a 4 px
   * gap stays between them.
   */
  @Inject(method = "getGameInfo", at = @At("RETURN"))
  private void blcosmetics$status(CallbackInfoReturnable<List<String>> cir) {
    if (!blcosmetics.ModSwitch.on) return; // nothing on F3 while switched off
    List<String> left = cir.getReturnValue(), right = getSystemInfo();
    int first = left.size(), width = new Window(minecraft).getWidth();
    try {
      left.addAll(DebugText.layout(BadlionCosmetics.debugLines(), row -> {
        String r = first + row < right.size() ? right.get(first + row) : null;
        return width - 10 - (r == null || r.isEmpty() ? 0 : textRenderer.getWidth(r));
      }, textRenderer::getWidth));
    } catch (UnsupportedOperationException immutable) {
      // Another mod returned a fixed list; skip the lines rather than break F3.
    }
  }
}
