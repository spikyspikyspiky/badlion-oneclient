package blcosmetics.mixin;

import blcosmetics.Icons;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A Badlion player's name text moved for the icon ({@link Icons#nameTagShift}) and the icon passes after it, in the
 * label's own transform: the see-through pass after the see-through name draw (depth test off there) and the
 * depth-tested pass after the opaque one. Mods that cancel the nametag (PolyNametag, cera) take the icon with it.
 *
 * <p>Value hooks, not wrappers or {@code @Inject}s (stage 16): they allocate nothing and their handlers stay small enough
 * to inline, so {@code renderNameTag}, which several mods wrap, still fits C2's inlining budget while the mod is off.
 * Priority 900 applies them before the other mods' wrappers of the two draws (PolyNametag, the Lunar mod): those wrap
 * the call itself, so they receive the shifted x, as they did from the outer wrapper this replaced, and the icon draws
 * after the whole wrapped draw.
 */
@Mixin(value = EntityRenderer.class, priority = 900)
abstract class NameTagTextMixin {
  private static final String DRAW = "Lnet/minecraft/client/render/TextRenderer;draw(Ljava/lang/String;III)I";

  @ModifyArg(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE", target = DRAW, ordinal = 0), index = 1)
  private int blcosmetics$shiftSeeThrough(int x, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) String label) {
    return blcosmetics.ModSwitch.on ? x + Icons.nameTagShift(entity, label) : x;
  }

  @ModifyArg(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE", target = DRAW, ordinal = 1), index = 1)
  private int blcosmetics$shift(int x, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) String label) {
    return blcosmetics.ModSwitch.on ? x + Icons.nameTagShift(entity, label) : x;
  }

  @ModifyExpressionValue(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE", target = DRAW, ordinal = 0))
  private int blcosmetics$seeThroughIcon(int width, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) String label) {
    if (blcosmetics.ModSwitch.on) Icons.nameTagIcon(entity, label, ((EntityRenderer<?>) (Object) this).getTextRenderer(), true);
    return width;
  }

  @ModifyExpressionValue(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE", target = DRAW, ordinal = 1))
  private int blcosmetics$icon(int width, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) String label) {
    if (blcosmetics.ModSwitch.on) Icons.nameTagIcon(entity, label, ((EntityRenderer<?>) (Object) this).getTextRenderer(), false);
    return width;
  }
}
