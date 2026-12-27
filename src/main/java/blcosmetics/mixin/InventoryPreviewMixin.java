package blcosmetics.mixin;

import blcosmetics.emote.Emotes;
import net.minecraft.client.gui.screen.game.inventory.SurvivalInventoryScreen;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The inventory doll never emotes: {@code GuiInventory.drawEntityOnScreen} sets {@code o_0.cl} around its draw (azc.java:74,111). */
@Mixin(SurvivalInventoryScreen.class)
abstract class InventoryPreviewMixin {
  @Inject(method = "renderEntity", at = @At("HEAD"))
  private static void blcosmetics$begin(int x, int y, int size, float mx, float my, LivingEntity e, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    Emotes.inventoryPreview = e instanceof PlayerEntity p ? p : null;
  }

  @Inject(method = "renderEntity", at = @At("TAIL"))
  private static void blcosmetics$end(int x, int y, int size, float mx, float my, LivingEntity e, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    Emotes.inventoryPreview = null;
  }
}
