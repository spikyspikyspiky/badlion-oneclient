package blcosmetics.mixin;

import java.io.File;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
  /** The assets folder; its {@code skins/} subfolder is the skin cache Badlion's hat offsets read. */
  @Accessor("assetsDir")
  File blcosmetics$assetsDir();
}
