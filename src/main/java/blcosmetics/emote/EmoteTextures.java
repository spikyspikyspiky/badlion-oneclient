package blcosmetics.emote;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;

/**
 * Binds the emote meshes' textures, which Badlion names as resource locations ({@code db_2.jd.dY(path)}): a texture
 * already registered (the player's skin), a vanilla resource ({@code textures/blocks/dirt.png}), or one of Badlion's own
 * files ({@code common/models/props/*.png}), which live only in Badlion's asset jars and are loaded from there.
 */
final class EmoteTextures {
  private final AssetSource assets;
  private final Map<String, Identifier> resolved = new HashMap<>();

  EmoteTextures(AssetSource assets) {
    this.assets = assets;
  }

  /** Frees the textures loaded from Badlion's files (switched off; render thread). The skin and vanilla ones aren't ours. */
  void release() {
    TextureManager tm = Minecraft.getInstance().getTextureManager();
    for (Identifier id : resolved.values()) if (id != null && "blcosmetics".equals(id.getNamespace())) tm.close(id);
    resolved.clear();
  }

  void bind(String location) {
    if (location == null) return;
    Identifier id = resolved.computeIfAbsent(location, this::resolve);
    if (id != null) blcosmetics.render.CosmeticTextures.bind(id);
  }

  private Identifier resolve(String location) {
    Identifier id = new Identifier(location);
    TextureManager tm = Minecraft.getInstance().getTextureManager();
    if (tm.get(id) != null) return id;
    try {
      Minecraft.getInstance().getResourceManager().getResource(id);
      return id;
    } catch (Exception notVanilla) {
      // Badlion's own file
    }
    String path = "assets/" + id.getNamespace() + "/" + id.getPath();
    if (!assets.ready(path)) { // a CDN chunk still downloading: null isn't cached, so this runs again next frame
      assets.prefetch(path);
      return null;
    }
    try {
      Optional<byte[]> bytes = assets.read(path);
      if (bytes.isEmpty()) return null;
      Identifier own = new Identifier("blcosmetics", "emote/" + id.getPath());
      tm.register(own, new DynamicTexture(ImageIO.read(new ByteArrayInputStream(bytes.get()))));
      return own;
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Emote texture {} failed: {}", path, e.getClass().getSimpleName());
      return null;
    }
  }
}
