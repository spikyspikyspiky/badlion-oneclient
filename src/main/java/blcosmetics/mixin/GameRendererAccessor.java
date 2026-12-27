package blcosmetics.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The fog colour EntityRenderer.setupFog stores and passes to glFog (Badlion's {@code VR.adE..adH}). */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
  @Accessor("fogRed") float blcosmetics$fogRed();

  @Accessor("fogGreen") float blcosmetics$fogGreen();

  @Accessor("fogBlue") float blcosmetics$fogBlue();
}
