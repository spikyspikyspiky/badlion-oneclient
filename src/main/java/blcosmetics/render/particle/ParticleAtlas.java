package blcosmetics.render.particle;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import blcosmetics.render.CosmeticTextures;
import blcosmetics.render.particle.Vec.V4;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Badlion's particle sprite atlas: {@code NJ} / {@code PN} / {@code PM} (decoded.jar {@code net/badlion/a/NJ}, {@code PN},
 * {@code PM}): every {@code particles/<name>.avif} packed into one 2048 x 2048 RGBA texture ({@code PN(11, 11)}), nearest
 * filtering, clamped, no mipmaps, no padding, packed by Badlion's guillotine packer ({@link AtlasPacker}, so sprites sit
 * where Badlion puts them); a sprite's UV is its pixel rectangle over the atlas size. The atlas doesn't grow past 2048
 * (Badlion's {@code PN.Tk} would; the sprites fill a small corner of it). Badlion decodes
 * sprites synchronously; here they decode through the mod's texture loader and are copied in once ready (a particle
 * whose sprite is still loading is skipped for that frame). Also holds {@code NJ.aCC}, the vanilla-layout sheet
 * {@code blc/textures/slideout/emotes/mc-particles.png} that {@code NQ} particles use.
 */
final class ParticleAtlas {
  enum State { READY, LOADING, MISSING }

  private static final int SIZE = 2048;
  private static final Map<String, int[]> SPRITES = new HashMap<>(); // x, y, w, h; null value = missing
  private static int texture = -1, sheet = -1;
  private static AtlasPacker packer = new AtlasPacker(SIZE, SIZE, SIZE, SIZE);
  private static AssetSource assets;

  private ParticleAtlas() {}

  static void init(AssetSource source) {
    assets = source;
  }

  /** Switched off ({@link blcosmetics.ModSwitch}): deletes the atlas and the sheet and forgets the sprites (render thread). */
  static void release() {
    if (texture != -1) GL11.glDeleteTextures(texture);
    if (sheet > 0) GL11.glDeleteTextures(sheet);
    texture = sheet = -1;
    SPRITES.clear();
    packer = new AtlasPacker(SIZE, SIZE, SIZE, SIZE);
  }

  /** {@code NH.a(PM, Vector4f)}: the sprite's UV into {@code out}. */
  static State uv(String name, V4 out) {
    if (SPRITES.containsKey(name)) {
      int[] r = SPRITES.get(name);
      if (r == null) return State.MISSING;
      out.set((float) r[0] / SIZE, (float) r[1] / SIZE, (float) (r[0] + r[2]) / SIZE, (float) (r[1] + r[3]) / SIZE);
      return State.READY;
    }
    var binder = BadlionCosmetics.binder();
    if (binder == null) return State.LOADING;
    String path = "particles/" + name + ".avif";
    if (!binder.textures().exists(path)) {
      SPRITES.put(name, null);
      return State.MISSING;
    }
    CosmeticTextures.Frames frames = binder.textures().get(path, false, false);
    if (frames == null) return State.LOADING;
    SPRITES.put(name, pack(frames));
    binder.textures().release(path); // the atlas holds the pixels now; don't keep a second copy in VRAM (A3-L1)
    return uv(name, out);
  }

  /** {@code PN.b(name, pixels, w, h)}: copy the decoded sprite into the region the packer gives it. */
  private static int[] pack(CosmeticTextures.Frames f) {
    int w = f.width(), h = f.height();
    AtlasPacker.Region region = packer.take(w, h);
    if (region == null) return null;
    ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
    GlStateManager.bindTexture(f.id(0));
    // One read-back per sprite, the first time it's used (about 20 sprites in all); the pack alignment goes back to GL's
    // default after it (A3-L1).
    GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
    GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
    GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
    bindAtlas();
    // PN.Tm: unpack row length / skips 0, alignment 1.
    GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
    GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, region.x(), region.y(), w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
    GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    return new int[] {region.x(), region.y(), w, h};
  }

  /** {@code PN.Tj}: texture on, atlas bound. */
  static void bindAtlas() {
    GlStateManager.enableTexture();
    if (texture == -1) {
      texture = GL11.glGenTextures();
      GlStateManager.bindTexture(texture);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, SIZE, SIZE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
    } else GlStateManager.bindTexture(texture);
  }

  /**
   * {@code TextureManager.bind(NJ.aCC)}: the vanilla-layout particle sheet, as a plain {@code SimpleTexture} would
   * load it (nearest, repeat). False when it can't be read.
   */
  static boolean bindSheet() {
    String sheetPath = "assets/minecraft/blc/textures/slideout/emotes/mc-particles.png";
    if (sheet == -1 && assets != null && !assets.ready(sheetPath)) { // CDN chunk still downloading: try again later
      assets.prefetch(sheetPath);
      return false;
    }
    if (sheet == -1) {
      sheet = 0;
      try {
        Optional<byte[]> png = assets == null ? Optional.empty() : assets.read(sheetPath);
        if (png.isPresent()) {
          BufferedImage img = ImageIO.read(new ByteArrayInputStream(png.get()));
          int w = img.getWidth(), h = img.getHeight();
          ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
          for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
              int argb = img.getRGB(x, y);
              buf.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
            }
          buf.flip();
          sheet = GL11.glGenTextures();
          GlStateManager.bindTexture(sheet);
          GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
          GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
          GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        }
      } catch (Exception e) {
        BadlionCosmetics.LOG.warn("Couldn't load Badlion's mc-particles.png: {}", e.toString());
      }
    }
    if (sheet == 0) return false;
    GlStateManager.bindTexture(sheet);
    return true;
  }
}
