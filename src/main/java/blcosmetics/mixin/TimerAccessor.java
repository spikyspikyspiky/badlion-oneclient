package blcosmetics.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.TickTimer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The game timer, for Badlion's {@code db.minecraft.US().akf()} (the render partial tick) in the particle code. */
@Mixin(Minecraft.class)
public interface TimerAccessor {
  @Accessor("timer")
  TickTimer blcosmetics$timer();
}
