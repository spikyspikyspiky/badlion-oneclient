package blcosmetics.diff;

import net.minecraft.client.render.texture.AbstractTexture;
import net.minecraft.client.resource.manager.ResourceManager;

/** A texture that is already loaded, its GL id the recorder's name for a resource location (see {@link GlRecorder#named}). */
final class NamedTexture extends AbstractTexture {
  NamedTexture(String name) {
    glId = GlRecorder.named(name);
  }

  @Override public void load(ResourceManager manager) {}
}
