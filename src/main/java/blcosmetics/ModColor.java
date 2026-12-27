package blcosmetics;

import com.google.gson.JsonObject;
import java.awt.Color;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * A cosmetic's mod colour, {@code aCO} (research/src/net/badlion/a/aCO.java): a mode (STATIC, CHROMA, RAINBOW, BREATHING,
 * GRADIENT), its speed (0.5 unless the data says otherwise), and the colour it currently holds ({@code aCO.color}),
 * which the draw code changes:
 * <ul>
 *   <li>{@link #update} ({@code aCY.X}/{@code V}'s {@code awr()} once per client tick): RAINBOW and CHROMA take
 *       {@code HSB(ColorClock.hue(speed), 0.95, 0.95)} ({@code brg}), BREATHING an alpha of {@code 0.1 + 0.9 * breath}
 *       ({@code brf});</li>
 *   <li>{@link #bind} ({@code aCO.bO}): CHROMA takes {@code W.getChromaColor(speed, 0, 0)}, then glColor.</li>
 * </ul>
 * Per-vertex chroma reads the saturation of the colour held at that moment ({@code W.O(aCO)}); badlionDiff's "Cosmetic
 * draws" compares it. One instance per worn item, as Badlion's {@code aCV.modColor}.
 */
public final class ModColor {
  private final int base;
  private final String mode;
  private final float speed;
  /** {@code aCO.color}. */
  private int color;
  /** {@code aCO.lastTick}, for {@code hM}. */
  private int lastTick;

  private ModColor(int base, String mode, float speed) {
    this.base = base;
    this.mode = mode;
    this.speed = speed;
    this.color = base;
  }

  /**
   * The colour picker's Speed ({@code AZ}'s slider on the item's {@code aCO}): local to this client and session, for the
   * player's own items only, by cosmetic; Badlion doesn't send it.
   */
  private static final java.util.Map<String, Float> OWN_SPEED = new java.util.concurrent.ConcurrentHashMap<>();
  /** Set on the local player's own items: their speed follows {@link #OWN_SPEED}. */
  private String ownKey;

  public static float ownSpeed(CosmeticType type, int id) {
    return OWN_SPEED.getOrDefault(type + "#" + id, 0.5f);
  }

  public static void ownSpeed(CosmeticType type, int id, float speed) {
    OWN_SPEED.put(type + "#" + id, speed);
  }

  /** Marks this as one of the local player's items, whose speed the picker sets. */
  public ModColor own(CosmeticType type, int id) {
    ownKey = ownKey(type, id);
    return this;
  }

  /** {@code <type>#<id>} per type and id, built once (the menus make a colour per card per frame). */
  private static final String[][] OWN_KEYS = new String[CosmeticType.values().length][];

  private static String ownKey(CosmeticType type, int id) {
    if (id < 0 || id > 0xFFFF) return type + "#" + id;
    synchronized (OWN_KEYS) {
      String[] keys = OWN_KEYS[type.ordinal()];
      if (keys == null || keys.length <= id) OWN_KEYS[type.ordinal()] = keys = java.util.Arrays.copyOf(keys == null ? new String[0] : keys, Math.max(id + 1, 64));
      String k = keys[id];
      if (k == null) keys[id] = k = type + "#" + id;
      return k;
    }
  }

  public static ModColor fixed(int argb) {
    return new ModColor(argb, "STATIC", 0.5f);
  }

  /** A mode name from the item's data ({@code aCO.d(aCO.a.valueOf(name))}); other players' data carries no speed. */
  public static ModColor mode(int base, String mode, JsonObject data) {
    return new ModColor(base, mode, 0.5f);
  }

  public int base() { return base; }
  public boolean chroma() { return "CHROMA".equals(mode); }
  public boolean breathing() { return "BREATHING".equals(mode); }
  public float speed() { return ownKey == null ? speed : OWN_SPEED.getOrDefault(ownKey, speed); }

  /** {@code aCO.color}: the colour held now. */
  public int color() { return color; }

  /**
   * {@code aCY.X}/{@code V} (aCY.java:1257-1263, 1598-1610): unless the colour is fully transparent outside BREATHING,
   * {@code awr()} once per client tick ({@code hM(f.KQ())}).
   */
  public void update(int clientTick) {
    boolean transparent = (color >>> 24) == 0 && !"BREATHING".equals(mode);
    if (transparent || lastTick == clientTick) return;
    lastTick = clientTick;
    switch (mode) {
      case "RAINBOW", "CHROMA" -> { // brg
        int alpha = color >>> 24;
        color = alpha << 24 | Color.HSBtoRGB(ColorClock.hue(speed()), 0.95f, 0.95f) & 0xFFFFFF;
      }
      case "BREATHING" -> color = (int) (255.0f * (0.1f + ColorClock.breath(speed()) * 0.9f)) << 24 | color & 0xFFFFFF; // brf
      default -> {}
    }
  }

  /**
   * {@code W.O(aCO)} = {@code W.aq} of the colour held: (max-min)/max, the saturation per-vertex chroma uses. Normally a
   * bind ({@code aCY.V}) has just set it to the chroma colour (0.8); hat 159 skips that bind ({@code load/a.java:52}), so
   * its sweep takes the RAINBOW-clock colour {@link #update} left (0.95).
   */
  public float saturation() {
    int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
    int max = Math.max(r, Math.max(g, b));
    return max == 0 ? 0 : (float) (max - Math.min(r, Math.min(g, b))) / max;
  }

  /** The colour now for flat uses (icons, particles): the chroma colour in CHROMA mode, else the colour held. */
  /** {@code aCO.brd()}: the colour this item holds now (its per-tick update, {@link #update}), not the chroma sweep. */
  public int held() {
    return color;
  }

  public int argb() {
    return chroma() ? chromaNow() : color;
  }

  /** {@code W.getChromaColor(speed, 0, 0)} (clientcommon/util/W.java:149-150). */
  private int chromaNow() {
    double t = (System.currentTimeMillis() * (Math.round(10.0f * speed()) / 5.0)) % 2000.0 / 2000.0;
    return Color.HSBtoRGB((float) t, 0.8f, 0.8f); // opaque, as aCO.color.set(...) stores it
  }

  /**
   * {@code W.getChromaColor(speed, x, y, z, W.O(aCO))} (clientcommon/util/W.java:167-169): the chroma sweep at a point,
   * with the saturation of the colour held; opaque.
   */
  public int chromaAt(double x, double y, double z) {
    double t = (System.currentTimeMillis() * (Math.round(10.0f * speed()) / 5.0) - x * 20.0 - y * 20.0 - z * 20.0) % 2000.0;
    return Color.HSBtoRGB((float) t / 2000.0f, saturation(), 0.8f);
  }

  /** {@code aCO.bind()} = {@code bO(0, 0)}: CHROMA takes the chroma colour; glColor from the colour held. */
  public void bind() {
    if (chroma()) color = chromaNow();
    glColor();
  }

  /** {@code db.iW.color(aCO.bra(), ...)}: glColor from the colour held, unchanged ({@code aCY.W}). */
  public void glColor() {
    int c = color;
    GlStateManager.color4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
  }
}
