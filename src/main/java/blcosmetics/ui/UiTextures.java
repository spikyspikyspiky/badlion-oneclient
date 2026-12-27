package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Badlion's menu textures ({@code gp_1} ids -> {@code blc/textures/...}.png, loaded by {@code j_0}), read from the local
 * Badlion install like the cosmetics. Linear filtering, clamped. A missing file stays missing (null), as Badlion skips
 * drawing an unregistered texture.
 */
public final class UiTextures {
  private UiTextures() {}

  private static AssetSource assets;
  private static final Map<String, Optional<Tex>> CACHE = new ConcurrentHashMap<>();

  public static void init(AssetSource source) {
    assets = source;
  }

  /** One uploaded texture. */
  public static final class Tex {
    final int id;
    public final int width, height;

    Tex(int id, int width, int height) {
      this.id = id;
      this.width = width;
      this.height = height;
    }

    public void bind() {
      GlStateManager.enableTexture();
      GlStateManager.bindTexture(id);
    }

    void delete() {
      org.lwjgl.opengl.GL11.glDeleteTextures(id);
    }
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): every menu texture goes (this cache, the font atlases, the grayscale
   * target and the store promo); they load again when a menu next draws them. Render thread, with the menus closed.
   */
  public static void release() {
    for (Optional<Tex> t : CACHE.values()) t.ifPresent(Tex::delete);
    CACHE.clear();
    Fonts.release();
    Grayscale.release();
    StorePromo.close();
  }

  /** {@code path} under {@code assets/minecraft/}, e.g. {@code blc/textures/gui/icon/exit.png}; render thread. */
  public static Tex get(String path) {
    Optional<Tex> t = CACHE.get(path);
    if (t == null) {
      if (assets == null) return null; // before init: not cached, so the menu gets it once the assets are there (A4-M15)
      if (!assets.ready("assets/minecraft/" + path)) { // a CDN chunk still downloading: ask again on a later frame
        assets.prefetch("assets/minecraft/" + path);
        return null;
      }
      t = Optional.ofNullable(load(path));
      CACHE.put(path, t);
    }
    return t.orElse(null);
  }

  private static Tex load(String path) {
    if (assets == null) return null;
    try {
      Optional<byte[]> bytes = assets.read("assets/minecraft/" + path);
      if (bytes.isEmpty()) return null;
      BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes.get()));
      return upload(img, true);
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("UI texture {} failed: {}", path, e.getClass().getSimpleName());
      return null;
    }
  }

  /** Uploads an image without mipmaps (glyph atlases, the promo image); restores the previous binding. */
  static Tex upload(BufferedImage img) {
    return upload(img, false);
  }

  /**
   * Uploads an image; restores the previous binding. Menu textures ({@code mipmap}) are set up as Badlion's registry
   * sets up its {@code go_1} textures (clientcommon/util/j.java:255-272 with linear and mipmap on, as always on a Mac):
   * mipmaps up to level 6, {@code LINEAR_MIPMAP_LINEAR}, clamped. Drawn far below their size (a 256 px icon in a 20 px
   * box), plain linear sampling skips texels and shows detail Badlion's averages away (the Buy Emotes cart's grid).
   */
  static Tex upload(BufferedImage img, boolean mipmap) {
    int w = img.getWidth(), h = img.getHeight();
    int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
    ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
    for (int p : argb) buf.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
    buf.flip();
    int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    int id = GL11.glGenTextures();
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
    if (mipmap) {
      // The mip chain is built here (2x2 box averages, what drivers' glGenerateMipmap does) and uploaded level by level:
      // OneClient's LWJGL 2 layer left GL-generated chains incomplete (white textures, live on the Air).
      int level = 0, lw = w, lh = h;
      byte[] px = new byte[w * h * 4];
      buf.get(0, px);
      while (level < 6 && (lw > 1 || lh > 1)) {
        int nw = Math.max(1, lw / 2), nh = Math.max(1, lh / 2);
        byte[] next = new byte[nw * nh * 4];
        for (int y = 0; y < nh; y++)
          for (int x = 0; x < nw; x++)
            for (int c = 0; c < 4; c++) {
              int x0 = Math.min(x * 2, lw - 1), x1 = Math.min(x * 2 + 1, lw - 1), y0 = Math.min(y * 2, lh - 1), y1 = Math.min(y * 2 + 1, lh - 1);
              int sum = (px[(y0 * lw + x0) * 4 + c] & 255) + (px[(y0 * lw + x1) * 4 + c] & 255) + (px[(y1 * lw + x0) * 4 + c] & 255)
                  + (px[(y1 * lw + x1) * 4 + c] & 255);
              next[(y * nw + x) * 4 + c] = (byte) ((sum + 2) / 4);
            }
        level++;
        lw = nw;
        lh = nh;
        px = next;
        ByteBuffer lb = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
        lb.put(px).flip();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA, lw, lh, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, lb);
      }
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, level);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
    }
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
    return new Tex(id, w, h);
  }
}
