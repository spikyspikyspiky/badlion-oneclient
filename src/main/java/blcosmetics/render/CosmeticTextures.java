package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import blcosmetics.avif.AvifDecoder;
import blcosmetics.avif.FrameCache;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * Cosmetic textures as Badlion's texture loader makes them ({@code j_0}, research/src/net/badlion/clientcommon/util/j_0.java:182-226):
 * every AVIF frame is its own {@code GL_RGBA8} texture; wrap CLAMP_TO_EDGE; NEAREST unless the cosmetic asks for LINEAR;
 * no mipmaps except nametag icons ({@code glGenerateMipmap}, min filter NEAREST_MIPMAP_NEAREST / LINEAR_MIPMAP_LINEAR,
 * MAX_LEVEL 6). Files decode on a background thread and upload on the render thread the next time they are asked for,
 * one texture per frame (four while a Badlion menu is open), as {@code j_0.bAb} drains its upload queue (j_0.java:80-100,
 * audit 6 B1). Binds go through GlStateManager so its binding cache stays right.
 */
public final class CosmeticTextures {
  public static final String ROOT = "assets/minecraft/blc/textures/cosmetics/";

  /** A loaded texture: one GL id per frame. */
  public record Frames(int[] ids, int width, int height, int minFilter, int magFilter) {
    /** {@code dx_2.P}: the frame's id, or -1 outside the range. */
    public int id(int frame) {
      return frame < 0 || frame >= ids.length ? -1 : ids[frame];
    }
  }

  private sealed interface Slot permits Loading, Decoded, Ready, Missing {}
  /**
   * A decode in flight. A class, not a record, so each instance is equal only to itself: the worker installs its
   * result with {@code slots.replace(path, itsLoading, result)}, which fails once a purge (or a newer load) has taken the
   * slot, so a stale decode never comes back (A2-M9).
   */
  private static final class Loading implements Slot {}
  /** L6: the RGBA frames are built as direct buffers on the worker thread; only {@code glTexImage2D} is on the render thread. */
  private record Decoded(ByteBuffer[] frames, int width, int height, boolean linear, boolean mipmap) implements Slot {}
  private record Ready(Frames frames) implements Slot {}
  private record Missing() implements Slot {}

  private final AssetSource assets;
  private final FrameCache decoder;
  private final Map<String, Slot> slots = new ConcurrentHashMap<>();
  private final ExecutorService workers = Executors.newFixedThreadPool(2, r -> {
    Thread t = new Thread(r, "Badlion Cosmetics Textures");
    t.setDaemon(true);
    return t;
  });

  /**
   * Uploads left this frame: {@code j_0.bAb} runs {@code n3} upload tasks per frame, 1, or 4 while one of its cosmetic
   * menus is open. Unlimited until the game's frame loop first sets it (the harness has no frames).
   */
  private static int uploadsLeft = Integer.MAX_VALUE;

  /** Each frame ({@code Wrapper.frameTick} → {@code db_2.fy} → {@code jl.bAb()}, db_2.java:718). */
  public static void frameStart(boolean menuOpen) {
    uploadsLeft = menuOpen ? 4 : 1;
  }

  public CosmeticTextures(AssetSource assets, FrameCache decoder) {
    this.assets = assets;
    this.decoder = decoder;
  }

  /** Whether the file is in the asset bundle ({@code isRegistered}/{@code md} checks in Badlion). */
  public boolean exists(String path) {
    return assets.exists(ROOT + path);
  }

  /**
   * The texture at {@code ROOT + path}, or null while it loads (or when it's missing). Call on the render thread. A file
   * whose CDN chunk isn't ready isn't queued yet (its chunk is fetched, and the next frame asks again), so the workers
   * never wait on a download.
   */
  public Frames get(String path, boolean linear, boolean mipmap) {
    Slot slot = slots.get(path);
    if (slot == null) {
      if (!assets.exists(ROOT + path)) {
        slots.put(path, new Missing());
        return null;
      }
      if (!assets.ready(ROOT + path)) {
        assets.prefetch(ROOT + path);
        return null;
      }
      Loading loading = new Loading();
      slots.put(path, loading);
      workers.execute(() -> load(path, loading, linear, mipmap));
      return null;
    }
    if (slot instanceof Ready ready) return ready.frames();
    if (slot instanceof Decoded decoded) {
      if (uploadsLeft <= 0) return null; // next frame
      uploadsLeft--;
      Frames frames = upload(decoded);
      if (slots.replace(path, decoded, new Ready(frames))) return frames;
      delete(frames); // A2-M9: the slot changed under us; don't leak the ids we just made
      return null;
    }
    return null;
  }

  /**
   * Binds frame {@code frame} of a texture as Badlion's {@code load/a.a(dx, n2, aCV, aNN)} does: an animated cosmetic's
   * frame outside the file binds nothing (false); a still one falls back to frame 0.
   */
  public static boolean bind(Frames frames, int frame, boolean animated) {
    if (frames == null) return false;
    int id = frames.id(frame);
    if (id == -1 && !animated) id = frames.id(0);
    if (id == -1) return false;
    GlStateManager.bindTexture(id);
    // A3-M1: filters are set once, at upload, as j_0.java:198-209 does. The stage-2b white capes came from the old
    // upload (MAX_LEVEL 6 with no mipmaps made the texture incomplete); MAX_LEVEL 0 fixes that, so nothing is re-written
    // per bind (stage 3's live shots on the test laptop, where the white capes were seen, draw capes textured).
    return true;
  }

  /**
   * Binds a texture by resource location (vanilla files, skins, the mod's registered textures) for any draw: the
   * TextureManager loads or registers it, then its GL id is bound through GlStateManager. Stage 22: Argentum 1.1.1+
   * defers {@code TextureManager.bind} while it captures an entity, applied at the next display list or Tesselator draw,
   * so a draw with neither (immediate mode, own buffers, a program) would use the texture bound before.
   * GlStateManager's bind also drops that pending bind. Without such a mod the TextureManager has bound it already, and
   * the second bind is a cache hit (no GL call).
   */
  public static void bind(net.minecraft.resource.Identifier location) {
    net.minecraft.client.render.texture.TextureManager manager = net.minecraft.client.Minecraft.getInstance().getTextureManager();
    manager.bind(location);
    net.minecraft.client.render.texture.Texture texture = manager.get(location);
    if (texture != null) GlStateManager.bindTexture(texture.getGlId());
  }

  /** Worker thread: decode, convert, and install the result only if {@code loading} still holds the slot. */
  private void load(String path, Loading loading, boolean linear, boolean mipmap) {
    try {
      Optional<byte[]> bytes = assets.read(ROOT + path);
      if (bytes.isEmpty()) {
        slots.replace(path, loading, new Missing());
        return;
      }
      // L6: decode and the per-pixel RGBA conversion both run here, on the worker, not in the cape layer.
      AvifDecoder.Image image = decoder.decode(bytes.get());
      int w = image.width(), h = image.height();
      java.util.List<int[]> argbFrames = image.frames();
      ByteBuffer[] frames = new ByteBuffer[argbFrames.size()];
      for (int i = 0; i < frames.length; i++) {
        ByteBuffer rgba = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        for (int argb : argbFrames.get(i))
          rgba.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
        rgba.flip();
        frames[i] = rgba;
        argbFrames.set(i, null); // A2-M9: drop each ARGB frame once converted, so both copies aren't held at once
      }
      slots.replace(path, loading, new Decoded(frames, w, h, linear, mipmap));
    } catch (blcosmetics.asset.ChunkUnavailableException e) {
      slots.remove(path, loading); // not a miss: asked for again once the chunk is back (R1)
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't load Badlion texture {}: {}", path, e.toString());
      slots.replace(path, loading, new Missing());
    }
  }

  private static void delete(Frames frames) {
    for (int id : frames.ids()) GL11.glDeleteTextures(id);
  }

  /** {@code j_0.a(String, ByteBuffer[], AVIFInfo, min, mag, mipmap)}: render thread, GL upload only. */
  private static Frames upload(Decoded decoded) {
    int w = decoded.width(), h = decoded.height();
    boolean linear = decoded.linear(), mipmap = decoded.mipmap();
    int[] ids = new int[decoded.frames().length];
    // L5/j_0.bAd (j_0.java:586-591): reset the pixel-unpack state another mod may have left set.
    GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
    GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    // Raw binds, restoring the previous binding afterwards, so GlStateManager's cache stays true to GL.
    int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    for (int i = 0; i < ids.length; i++) {
      ByteBuffer rgba = decoded.frames()[i];
      int id = GL11.glGenTextures();
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER,
          mipmap ? (linear ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_NEAREST_MIPMAP_NEAREST) : (linear ? GL11.GL_LINEAR : GL11.GL_NEAREST));
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, mipmap ? 6 : 0);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, linear ? GL11.GL_LINEAR : GL11.GL_NEAREST);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
      if (mipmap) GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
      ids[i] = id;
    }
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
    return new Frames(ids, w, h,
        mipmap ? (linear ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_NEAREST_MIPMAP_NEAREST) : (linear ? GL11.GL_LINEAR : GL11.GL_NEAREST),
        linear ? GL11.GL_LINEAR : GL11.GL_NEAREST);
  }

  /**
   * {@code aCY.bsh} ({@code aCY.java:1203-1222}): on world unload Badlion deletes every cosmetic texture that isn't on
   * your own list. {@code keep} is the set of texture paths to keep (your own equipped/preview cosmetics' base and
   * overlay paths); everything else has its GL ids deleted and its decoded frames dropped, freeing VRAM and heap (H1).
   * Called on the render thread.
   */
  public void purge(java.util.Set<String> keep) {
    for (Map.Entry<String, Slot> e : slots.entrySet()) {
      if (keep.contains(e.getKey())) continue;
      if (e.getValue() instanceof Ready ready) delete(ready.frames());
      slots.remove(e.getKey());
    }
    GlStateManager.bindTexture(0);
  }

  /** Stops the decode workers (switched off: this instance isn't used again). */
  public void shutdown() {
    workers.shutdownNow();
  }

  /** Frees one loaded texture (a particle sprite once it is copied into the atlas, A3-L1). */
  public void release(String path) {
    if (slots.get(path) instanceof Ready ready) {
      delete(ready.frames());
      slots.remove(path);
    }
  }

  /** How many textures are loaded and pending, for F3. */
  public String status() {
    long ready = slots.values().stream().filter(s -> s instanceof Ready).count();
    long loading = slots.values().stream().filter(s -> s instanceof Loading || s instanceof Decoded).count();
    return ready + " textures" + (loading > 0 ? ", " + loading + " loading" : "");
  }
}
