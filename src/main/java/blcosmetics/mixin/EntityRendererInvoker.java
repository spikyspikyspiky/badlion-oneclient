package blcosmetics.mixin;

import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** {@code Render.canRenderName} / {@code Render.renderName}, which the emote draw calls itself (o_0.java:190-195). */
@Mixin(EntityRenderer.class)
public interface EntityRendererInvoker {
  @Invoker("shouldRenderNameTag")
  boolean blcosmetics$shouldRenderNameTag(Entity entity);

  @Invoker("renderNameTag")
  void blcosmetics$renderNameTag(Entity entity, double x, double y, double z);
}
