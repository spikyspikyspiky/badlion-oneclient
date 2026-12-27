package blcosmetics.mixin;

import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.Polygon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Box.class)
public interface BoxAccessor {
  /** The box's six faces, for {@link blcosmetics.render.ImmediateParts}. */
  @Accessor("faces")
  Polygon[] blcosmetics$faces();
}
