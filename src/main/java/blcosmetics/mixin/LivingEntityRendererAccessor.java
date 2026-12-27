package blcosmetics.mixin;

import java.util.List;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.layer.EntityRenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The renderer's layers, which {@code EmoteLayers} draws on a Badlion emote's pose. */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererAccessor {
  @Accessor("layers")
  List<EntityRenderLayer<?>> blcosmetics$layers();
}
