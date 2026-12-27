package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.resource.Identifier;

/**
 * HD skins ({@code HD_SKIN}): a player's high-resolution skin replacing the vanilla one, Badlion's {@code aak_0}
 * (research/src/net/badlion/a/aak_0.java) with its download thread ({@code aAl}, decoded.jar) and the skin hook
 * ({@code R.java:215}, "HD Skins" on): the cosmetic's {@code skinUrl} is downloaded once per id, converted as a 1.8 skin
 * ({@code aak_0.m}: square, a legacy 2:1 skin's limbs copied over, the opaque and transparent areas forced) and used as
 * the player's skin; textures expire three minutes after their last use, as Badlion's Caffeine cache.
 */
public final class HdSkins {
  private HdSkins() {}

  private record Entry(Identifier id, DynamicTexture texture, long[] lastUse) {}

  /** {@code cqa}: loaded skins by cosmetic id; {@code cqb}: ids queued or downloading; {@code cqc}: the queue. */
  private static final Map<Integer, Entry> LOADED = new ConcurrentHashMap<>();
  private static final Set<Integer> PENDING = ConcurrentHashMap.newKeySet();
  private static final BlockingQueue<Object[]> QUEUE = new LinkedBlockingQueue<>();
  private static final Map<Integer, BufferedImage> READY = new ConcurrentHashMap<>();
  /** Ids whose download failed, with when to try again. */
  private static final Map<Integer, Long> FAILED = new ConcurrentHashMap<>();
  private static Thread worker;

  /** {@code R.a(uuid, ...)} with {@code aak_0.G(uuid)}: the player's HD skin, or null to keep the vanilla one. */
  public static Identifier skin(UUID uuid) {
    if (!BadlionConfig.showHdSkins || uuid == null) return null;
    List<Equipped> list = BadlionCosmetics.cosmetics(uuid);
    if (list == null) return null;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) {
      Equipped e = list.get(ix);
      if (e.type != CosmeticType.HD_SKIN) continue;
      upload();
      Entry loaded = LOADED.get(e.id);
      long now = System.currentTimeMillis();
      if (loaded != null && now - loaded.lastUse()[0] > 180_000L) { // expireAfterAccess(3 min)
        LOADED.remove(e.id);
        Minecraft.getInstance().getTextureManager().close(loaded.id());
        loaded = null;
      }
      Long retry = FAILED.get(e.id);
      if (loaded == null && !PENDING.contains(e.id) && (retry == null || now >= retry) && e.data != null && e.data.has("skinUrl")) {
        PENDING.add(e.id);
        QUEUE.add(new Object[] {e.id, e.data.get("skinUrl").getAsString()});
        start();
      }
      if (loaded == null) return null;
      loaded.lastUse()[0] = now;
      return loaded.id();
    }
    return null;
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): the HD skin textures and every queue and cache go (render thread).
   * They load again as players are drawn once switched on.
   */
  public static void release() {
    QUEUE.clear();
    READY.clear();
    FAILED.clear();
    PENDING.clear();
    for (Entry e : LOADED.values()) Minecraft.getInstance().getTextureManager().close(e.id());
    LOADED.clear();
  }

  /** {@code aAm}: on the render thread, the downloaded image becomes a texture. */
  private static void upload() {
    for (Map.Entry<Integer, BufferedImage> r : READY.entrySet()) {
      READY.remove(r.getKey());
      DynamicTexture t = new DynamicTexture(r.getValue());
      Identifier id = Minecraft.getInstance().getTextureManager().register("blcosmetics_hdskin", t);
      LOADED.put(r.getKey(), new Entry(id, t, new long[] {System.currentTimeMillis()}));
      PENDING.remove(r.getKey());
    }
  }

  /** {@code aAl}: one daemon thread taking the queue. */
  private static synchronized void start() {
    if (worker != null) return;
    worker = new Thread(() -> {
      while (true) {
        Object[] job;
        try {
          job = QUEUE.take();
        } catch (InterruptedException e) {
          return;
        }
        int id = (Integer) job[0];
        String url = (String) job[1];
        if (!blcosmetics.ModSwitch.live()) { // switched off since it was queued: no request
          PENDING.remove(id);
          continue;
        }
        java.net.HttpURLConnection c = null;
        boolean ok = false;
        try {
          // https only, with timeouts (audit 6 A-L1): the URL comes from another player's cosmetic data. Badlion's aAl
          // takes any URL with no timeout.
          java.net.URI uri = java.net.URI.create(url);
          if (!"https".equalsIgnoreCase(uri.getScheme())) throw new java.io.IOException("not an https URL");
          c = (java.net.HttpURLConnection) uri.toURL().openConnection();
          c.setConnectTimeout(10_000);
          c.setReadTimeout(20_000);
          BufferedImage img;
          try (java.io.InputStream in = c.getInputStream()) {
            img = convert(javax.imageio.ImageIO.read(in));
          }
          if (img != null) {
            READY.put(id, img);
            ok = true;
          }
        } catch (Throwable t) {
          BadlionCosmetics.LOG.warn("Failed to download HD skin: {}", t.getClass().getSimpleName());
        } finally {
          if (!ok) { // tried again after the cache's 3 minutes, not never (audit 6 A-L2)
            FAILED.put(id, System.currentTimeMillis() + 180_000L);
            PENDING.remove(id);
          }
          if (c != null) c.disconnect();
        }
      }
    }, "High-Def-Skin-Thread");
    worker.setDaemon(true);
    worker.start();
  }

  /** {@code aak_0.m}: the 1.8 skin conversion at the image's scale ({@code width / 64}). */
  static BufferedImage convert(BufferedImage in) {
    if (in == null) return null;
    int n2 = in.getWidth(), n3 = in.getHeight();
    BufferedImage out = new BufferedImage(n2, n2, BufferedImage.TYPE_INT_ARGB);
    Graphics g = out.getGraphics();
    g.drawImage(in, 0, 0, null);
    int s = n2 / 64;
    if (n2 / n3 == 2) {
      int[][] copies = {{24, 48, 20, 52, 4, 16, 8, 20}, {28, 48, 24, 52, 8, 16, 12, 20}, {20, 52, 16, 64, 8, 20, 12, 32},
          {24, 52, 20, 64, 4, 20, 8, 32}, {28, 52, 24, 64, 0, 20, 4, 32}, {32, 52, 28, 64, 12, 20, 16, 32},
          {40, 48, 36, 52, 44, 16, 48, 20}, {44, 48, 40, 52, 48, 16, 52, 20}, {36, 52, 32, 64, 48, 20, 52, 32},
          {40, 52, 36, 64, 44, 20, 48, 32}, {44, 52, 40, 64, 40, 20, 44, 32}, {48, 52, 44, 64, 52, 20, 56, 32}};
      for (int[] c : copies) g.drawImage(out, c[0] * s, c[1] * s, c[2] * s, c[3] * s, c[4] * s, c[5] * s, c[6] * s, c[7] * s, null);
    }
    g.dispose();
    int[] px = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
    opaque(px, n2, s, 0, 0, 32, 16);
    transparent(px, n2, s, 32, 0, 64, 32);
    opaque(px, n2, s, 0, 16, 64, 32);
    transparent(px, n2, s, 0, 32, 16, 48);
    transparent(px, n2, s, 16, 32, 40, 48);
    transparent(px, n2, s, 40, 32, 56, 48);
    transparent(px, n2, s, 0, 48, 16, 64);
    opaque(px, n2, s, 16, 48, 48, 64);
    transparent(px, n2, s, 48, 48, 64, 64);
    return out;
  }

  /** {@code aak_0.a(int[], ...)}: an overlay area keeps its alpha when it has any see-through pixel, else goes clear. */
  private static void transparent(int[] px, int w, int s, int x0, int y0, int x1, int y1) {
    x0 *= s; y0 *= s; x1 *= s; y1 *= s;
    for (int x = x0; x < x1; ++x)
      for (int y = y0; y < y1; ++y)
        if ((px[x + y * w] >> 24 & 0xFF) < 128) return;
    for (int x = x0; x < x1; ++x)
      for (int y = y0; y < y1; ++y) px[x + y * w] &= 0xFFFFFF;
  }

  /** {@code aak_0.b}: an area forced opaque. */
  private static void opaque(int[] px, int w, int s, int x0, int y0, int x1, int y1) {
    x0 *= s; y0 *= s; x1 *= s; y1 *= s;
    for (int x = x0; x < x1; ++x)
      for (int y = y0; y < y1; ++y) px[x + y * w] |= 0xFF000000;
  }
}
