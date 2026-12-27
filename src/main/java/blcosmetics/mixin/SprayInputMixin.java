package blcosmetics.mixin;

import blcosmetics.spray.Sprays;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Placing and dropping a picked spray (aFM.bwD/bwE, ym_0.java:833-839):
 * <ul>
 *   <li>The attack press places it instead of attacking, but only when attack is on the left mouse button: Badlion's
 *       {@code es_1} carries {@code attackKey + 100} and the spray takes only key 0 (ave.java:1460, ym_0.java:833).
 *       (Badlion's click limiter {@code ae_0.hz} before it is off on macOS/Linux and unset without a server.)</li>
 *   <li>ESC drops it instead of pausing. Badlion sees ESC as an {@code fp_2} only in the world's own key loop
 *       ({@code avb.a}, ave.java:1777, which runs with no screen or an {@code allowUserInput} one: ave.java:1711), and
 *       then skips that loop's pause (ave.java:1803). So it is the key loop's pause call that is wrapped: a screen's ESC
 *       (chat, inventory) closes the screen and keeps the pick, and the lost-focus pause (GameRenderer) still pauses.</li>
 *   <li>For 500 ms after either, the held attack doesn't start breaking blocks (ave.java:1988).</li>
 * </ul>
 */
@Mixin(Minecraft.class)
abstract class SprayInputMixin {
  @Shadow public net.minecraft.client.options.GameOptions options;

  @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
  private void blcosmetics$placeSpray(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (options.attackKey.getKeyCode() == -100 && Sprays.click()) ci.cancel();
  }

  @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseGame()V"))
  private boolean blcosmetics$dropSpray(Minecraft self) {
    return !blcosmetics.ModSwitch.on || !Sprays.escape();
  }

  @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;handleMouseDown(Z)V"))
  private boolean blcosmetics$holdAttack(boolean down) {
    if (!blcosmetics.ModSwitch.on) return down;
    return down && !Sprays.handledWithin(500L);
  }
}
