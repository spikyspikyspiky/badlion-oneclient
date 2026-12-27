package blcosmetics.mixin;

import net.minecraft.client.render.vertex.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The buffer's translation ({@code BufferBuilder.offset}), which {@code vertex(x, y, z)} adds to each position. The world
 * particles write whole quads with {@code vertices(int[])} and add it themselves, as {@code vertex} would.
 */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccessor {
  @Accessor("offsetX")
  double blcosmetics$offsetX();

  @Accessor("offsetY")
  double blcosmetics$offsetY();

  @Accessor("offsetZ")
  double blcosmetics$offsetZ();
}
