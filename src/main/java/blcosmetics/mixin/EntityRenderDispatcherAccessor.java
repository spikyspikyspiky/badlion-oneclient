package blcosmetics.mixin;

import net.minecraft.client.render.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The dispatcher's render offset ({@code biu.o/p/q}), which Badlion's {@code apc_0.act/acu/acv} return. */
@Mixin(EntityRenderDispatcher.class)
public interface EntityRenderDispatcherAccessor {
  @Accessor("offsetX") double blcosmetics$offsetX();
  @Accessor("offsetY") double blcosmetics$offsetY();
  @Accessor("offsetZ") double blcosmetics$offsetZ();
}
