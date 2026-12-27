package blcosmetics.render;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Badlion's per-cosmetic placement adjustments for head and back cosmetics: {@code aei_0.a(aCV, modelName, ada)}
 * (research/src/net/badlion/a/aei_0.java:30-350), ported verbatim. It translates and returns an extra scale. With a
 * helmet the offsets come from id and model-name tables; without one, from how far the wearer's skin hat layer reaches
 * ({@code cxv}: rows from the top of the hat layer's sides, {@code cxw}: empty rows from their bottom), read from the
 * skin file in Minecraft's skin cache on a background thread; a failed read is retried at most once a second with the
 * player's current skin path ({@code aEj}/{@code aEk}).
 */
public final class HeadOffsets {
  private static final Map<UUID, int[]> SKIN = new ConcurrentHashMap<>();
  private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();
  private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "Badlion Cosmetics Skins");
    t.setDaemon(true);
    return t;
  });
  /** {@code <assets>/skins}, set at startup. */
  public static File skinCache;

  private HeadOffsets() {}

  private static void tr(double x, double y, double z) {
    GlStateManager.translated(x, y, z);
  }

  /** M3: a numeric global field, or false — bad server data must not throw after a {@code pushMatrix}. */
  private static boolean hasNum(JsonObject o, String key) {
    return o != null && o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsJsonPrimitive().isNumber();
  }

  private static double num(JsonObject o, String key) {
    return o.get(key).getAsDouble();
  }

  public static double apply(Equipped e, String model, RenderContext c) {
    double d2 = 0.0;
    int n2 = e.id;
    CosmeticType type = e.type;
    JsonObject global = e.global;
    if (type == CosmeticType.BACK) {
      tr(0.0, -0.33, c.chest ? -0.22 : -0.16);
      return 0.0625;
    }
    if ((type == CosmeticType.EYES || type == CosmeticType.MASK || type == CosmeticType.NOSE) && hasNum(global, "location"))
      tr(0.0, num(global, "location") * 0.08, 0.0);
    if (type == CosmeticType.BANDANA && hasNum(global, "location"))
      tr(0.0, num(global, "location") * 0.06, 0.0);
    if (c.chest && type == CosmeticType.NECK) GlStateManager.translatef(0.0f, 0.065f, 0.065f);
    boolean facemask = model.equals("facemask");
    if (c.helmet && !facemask) {
      if (type == CosmeticType.HAT) {
        switch (n2) {
          case 1, 14 -> GlStateManager.translatef(0.0f, 0.16f, 0.03f);
          case 2, 13, 3 -> GlStateManager.translatef(0.0f, 0.15f, 0.0f);
          case 9, 12, 25, 85, 86 -> GlStateManager.translatef(0.0f, 0.09f, 0.0f);
          case 24 -> GlStateManager.translatef(0.0f, 0.05f, 0.0f);
          case 51 -> d2 = 0.012;
          case 115 -> { d2 = 0.018; GlStateManager.translatef(0.0f, -0.5f, 0.0f); }
          case 116 -> { d2 = 0.014; GlStateManager.translatef(0.0f, -0.4f, 0.0f); }
          case 119, 121, 122, 144 -> GlStateManager.translatef(0.0f, 0.065f, 0.0f);
          default -> {}
        }
      }
      switch (model) {
        case "cowboy" -> GlStateManager.translatef(0.0f, 0.18f, 0.0f);
        case "dogears", "catears", "spring_hat" -> GlStateManager.translatef(0.0f, 0.065f, 0.0f);
        case "santa_hat_v3" -> GlStateManager.translatef(0.0f, 0.1f, 0.0f);
        case "mistletoe_hat" -> GlStateManager.translatef(0.0f, 0.13f, 0.0f);
        case "panda", "bee", "fox", "turkey", "firefighter", "koala", "dragon", "piglin", "ghast", "zombiepiglin",
            "beaver", "ocelothat", "wolfhat", "starcrown", "frankenstein_bolt", "chicken_hat", "oktoberfest", "leaf_crown",
            "penguin_hat", "polar_hat", "ice_crown_v2", "frosted_crown", "nutcracker_hat", "christmas_tree_hat",
            "elf_v2_hat", "heart_crown", "walli_hat", "spring_flower_crown", "frog_hat", "dino_hat", "deer_hat", "bear_hat",
            "redpanda_hat", "unicorn_hat", "turtle_hat", "samurai_hat", "birthday_hat", "square_mask", "pumpkin_hat",
            "clown_mask" -> { d2 = 0.018; GlStateManager.translatef(0.0f, -0.1f, 0.0f); }
        case "maleficient_hat" -> d2 = 0.018;
        case "flowers" -> { d2 = 0.0025; GlStateManager.translatef(0.0f, -0.2f, 0.0f); }
        case "flowersnew" -> d2 = 0.015;
        default -> {}
      }
      switch (type) {
        case BANDANA -> d2 = 0.012;
        case EYES -> { d2 = 0.0015; GlStateManager.translatef(0.0f, 0.0f, 0.02f); }
        default -> {}
      }
    } else {
      int[] a2 = SKIN.get(c.uuid);
      if (a2 == null) {
        analyse(c.uuid, c.skinPath);
        return d2;
      }
      int n3 = a2[0], n4 = a2[1];
      if (n3 == 0 && n4 == 0) return d2;
      if (type == CosmeticType.HAT) {
        switch (n2) {
          case 1, 14 -> { if (n3 > 6) GlStateManager.translatef(0.0f, 0.03f, 0.04f); }
          case 2, 13 -> { if (n3 > 6) GlStateManager.translatef(0.0f, 0.1f, 0.0f); }
          case 3 -> GlStateManager.translatef(0.0f, 0.01f * n3, 0.0f);
          case 5 -> GlStateManager.translatef(0.0f, 0.0f, 0.03f);
          case 64 -> { if (n3 > 0) { d2 = 0.0015; GlStateManager.translatef(0.0f, 0.0f, 0.02f); } }
          case 68 -> { if (n3 > 6) GlStateManager.translatef(0.0f, 0.08f, 0.0f); }
          case 115 -> { if (n3 > 5) { d2 = 0.008; GlStateManager.translatef(0.0f, -0.15f, 0.0f); } }
          case 116 -> { d2 = 0.008; GlStateManager.translatef(0.0f, -0.24f, 0.0f); }
          case 119, 121, 122 -> GlStateManager.translatef(0.0f, 0.04f, 0.0f);
          default -> {}
        }
      }
      switch (model) {
        case "facemask" -> { if (n4 < 5) GlStateManager.translatef(0.0f, 0.0f, 0.03f); }
        case "dognose" -> { if (n4 < 5) d2 = 0.002; }
        case "dogears", "spring_hat" -> { if (n3 > 7) GlStateManager.translatef(0.0f, 0.04f, 0.0f); }
        case "catears" -> { if (n3 > 7) d2 = 0.004; }
        case "santa_hat_v3", "mistletoe_hat" -> GlStateManager.translatef(0.0f, 0.07f, 0.0f);
        case "panda", "bee", "fox", "turkey", "firefighter", "koala", "dragon", "piglin", "ghast", "zombiepiglin",
            "beaver", "ocelothat", "wolfhat", "starcrown", "maleficient_hat", "chicken_hat", "penguin_hat", "polar_hat",
            "ice_crown_v2", "frosted_crown", "christmas_tree_hat", "elf_v2_hat", "heart_crown", "walli_hat",
            "spring_flower_crown", "cow_hat", "frog_hat", "dino_hat", "deer_hat", "redpanda_hat", "unicorn_hat",
            "turtle_hat", "samurai_hat", "birthday_hat", "square_mask", "pumpkin_hat", "clown_mask" -> {
          if (n3 > 5) { d2 = 0.008; GlStateManager.translatef(0.0f, -0.05f, 0.0f); }
        }
        case "frankenstein_bolt" -> { if (n3 > 5) { d2 = 0.012; GlStateManager.translatef(0.0f, -0.05f, 0.0f); } }
        case "flowers" -> { if (n3 > 4) { d2 = 8.0E-4; GlStateManager.translatef(0.0f, -0.05f, 0.0f); } }
        case "flowersnew" -> { if (n3 > 4) { d2 = 0.006; GlStateManager.translatef(0.0f, -0.05f, 0.0f); } }
        case "bear_hat" -> { if (n3 > 5) { d2 = 0.015; GlStateManager.translatef(0.0f, -0.05f, 0.0f); } }
        default -> {}
      }
      switch (type) {
        case BANDANA -> { if (n3 > 4) d2 = 0.001; }
        case EYES -> { if (n3 > 4 && e.id != 64 && !facemask) d2 = 8.0E-4; }
        default -> {}
      }
    }
    return d2;
  }

  /**
   * {@code aei_0.k} (research/src/net/badlion/a/aei_0.java:353-359): one read per UUID at a time, on the worker. The
   * first successful read is kept for good ({@code cxp}); nothing re-analyses it.
   */
  private static void analyse(UUID uuid, String skinPath) {
    if (uuid == null || skinPath == null || skinPath.isEmpty() || skinCache == null || !PENDING.add(uuid)) return;
    WORKER.execute(() -> read(uuid, skinPath));
  }

  /**
   * {@code aEj.run} with {@code aEk} (decoded.jar {@code net/badlion/a/aEj}, {@code aEk}; CFR's
   * {@code research/src/net/badlion/a/aEk.java}; {@code aEj} is missing from research/src because it collides with
   * {@code aej} on a case-insensitive disk). Reads {@code <assets>/skins/<hash[0:2]>/<hash>} from the path's
   * {@code substring(6)}. On failure (the default skin's {@code textures/entity/...} path, or a skin not downloaded yet)
   * {@code aEk} only clears the pending mark a second later, so the next render calls {@link #analyse} again with the
   * player's then-current skin path: one attempt per second, not per frame (A2-M10), and the real skin is analysed once
   * it has downloaded, as in Badlion.
   */
  private static void read(UUID uuid, String skinPath) {
    try {
      String hash = skinPath.substring(6);
      BufferedImage image = ImageIO.read(new File(new File(skinCache, hash.substring(0, 2)), hash));
      if (image == null) throw new java.io.IOException("not an image");
      SKIN.put(uuid, new int[] {top(image), bottom(image)});
      PENDING.remove(uuid);
    } catch (Exception e) {
      WORKER.schedule(() -> PENDING.remove(uuid), 1000, TimeUnit.MILLISECONDS);
    }
  }

  /** {@code aei_0.q}: 8 minus the first hat-layer-side row (y 8..15, x 32..63) with any pixel; 0 if none. */
  static int top(BufferedImage img) {
    int n3 = 8;
    for (int y = 8; y < 16; y++, n3--)
      for (int x = 32; x < 64; x++) if (img.getRGB(x, y) >> 24 != 0) return n3;
    return 0;
  }

  /** {@code aei_0.r}: empty rows above row 15 before the first with a pixel; 0 if none. */
  static int bottom(BufferedImage img) {
    int n3 = 0;
    for (int y = 15; y >= 8; y--, n3++)
      for (int x = 32; x < 64; x++) if (img.getRGB(x, y) >> 24 != 0) return n3;
    return 0;
  }
}
