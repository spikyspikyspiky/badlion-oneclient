package blcosmetics.mixin;

import blcosmetics.Icons;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Widens a Badlion player's nametag box for the icon. PolyNametag replaces vanilla's box from its own wrapper of this
 * call before calling through, so this wrapper must be the inner one: a lower priority applies first, and the wrapper
 * applied last runs outermost. (The Lunar mod's wrapper sits at the same priority; both widen independently, and
 * {@link Icons#nameTag} places the Badlion icon clear of the Lunar logo.) A wrapper, unlike the text's value hooks
 * ({@link NameTagTextMixin}): a hook placed before the call would run before PolyNametag's wrapper replaced the box. The
 * handler only checks the switch and calls on, so it stays small enough to inline (stage 16).
 */
@Mixin(value = EntityRenderer.class, priority = 900)
abstract class NameTagBackgroundMixin {
  @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/Tesselator;end()V"))
  private void blcosmetics$widen(Tesselator tesselator, Operation<Void> original,
      @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) String label) {
    if (blcosmetics.ModSwitch.on) Icons.beforeNameTagBox(tesselator.getBuffer(), entity, label);
    original.call(tesselator);
  }
}
