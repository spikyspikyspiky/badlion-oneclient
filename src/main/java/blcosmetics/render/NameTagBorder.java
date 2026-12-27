package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import org.lwjgl.opengl.GL11;

/**
 * The name tag border ({@code INSIDER_NAMETAG_BORDER}): Badlion's {@code LH} (research/src/net/badlion/a/LH.java) with
 * its style {@code aCM} (aCM.java), the wearer's {@code borderStyle} (cosmetic data): a one-pixel frame around the name
 * tag's background, in colour segments that run around it (CIRCULAR) or along two sides (DIAGONAL), STRIPED or
 * GRADIENT (smooth between segment colours) or one MOD_COLOR, animated on the wall clock. Drawn see-through at alpha
 * 0.125 and then depth-tested, by the player's name tag ({@code biv.java:375-382}), the message line ({@code aEJ}) and
 * pet name tags ({@code hooks/m.a}). Badlion's Name Tags "Name Tag Borders" setting is on by default.
 */
public final class NameTagBorder {
  private NameTagBorder() {}

  private static final Gson GSON = new Gson();
  /** {@code LH.asC}/{@code asD}: the alpha every vertex takes while set ({@code bC}). */
  private static float alpha = 1.0f;
  private static boolean alphaSet;

  /** {@code LH.bC(alpha)}. */
  static void lineWidth(float a) {
    alpha = a;
    alphaSet = true;
  }

  /** {@code LH.Mo()}. */
  static void resetLineWidth() {
    alpha = 1.0f;
    alphaSet = false;
  }

  private static Equipped border(UUID uuid) {
    if (uuid == null) return null;
    List<Equipped> list = BadlionCosmetics.cosmetics(uuid);
    if (list == null) return null;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped e = list.get(ix); if (e.type == CosmeticType.INSIDER_NAMETAG_BORDER) return e; }
    return null;
  }

  /** {@code LH.g(uuid)}: the player wears a border. */
  public static boolean has(UUID uuid) {
    return border(uuid) != null;
  }

  /** {@code LH.a(uuid, x0, x1, y0, y1)}: the wearer's border around that box, smooth-shaded. */
  public static void draw(UUID uuid, int x0, int x1, int y0, int y1) {
    Equipped e = border(uuid);
    if (e == null) return;
    GlStateManager.shadeModel(GL11.GL_SMOOTH);
    draw(x0, x1, y0, y1, style(e));
    GlStateManager.shadeModel(GL11.GL_FLAT);
  }

  /**
   * {@code biv.java:370-383}: a player's border around the name tag's box (as the background quad has it, widened for the
   * icon), see-through at alpha 0.125 and then depth-tested, before the background draws.
   */
  public static void nameTag(java.util.UUID uuid, float x0, float x1, float y0, float y1) {
    if (!has(uuid)) return;
    GlGuard.enter(); // stage 20
    try {
      lineWidth(0.125f);
      draw(uuid, (int) x0, (int) x1, (int) y0, (int) y1);
      resetLineWidth();
      GlStateManager.enableDepthTest();
      GlStateManager.depthMask(true);
      draw(uuid, (int) x0, (int) x1, (int) y0, (int) y1);
      GlStateManager.enableTexture();
      GlStateManager.disableDepthTest();
      GlStateManager.disableTexture();
    } finally {
      GlGuard.exit();
    }
  }

  /** Parsed once per {@code borderStyle} value (stage 14); {@link Style#layout} recomputes all per-draw state. */
  private static final ParsedData<Void, Style> STYLES = new ParsedData<>("borderStyle", (raw, none) -> parseStyle(raw));

  /** {@code aCV.brA()}: the cosmetic data's {@code borderStyle} (a JSON string), else the default style. */
  static Style style(Equipped e) {
    return STYLES.get(e, null);
  }

  private static Style parseStyle(JsonElement raw) {
    if (raw != null && raw.isJsonPrimitive()) {
      try {
        Style s = GSON.fromJson(raw.getAsString(), Style.class);
        if (s != null) return s;
      } catch (RuntimeException bad) {
        // Badlion logs it and keeps the default style
      }
    }
    return new Style();
  }

  /** {@code LH.a(x0, x1, y0, y1, aCM)}. */
  static void draw(int n2, int n3, int n4, int n5, Style s) {
    s.layout((n3 + n5 - n2 - n4) * 2);
    GlStateManager.disableTexture();
    if (s.mode == Mode.GRADIENT) GlStateManager.shadeModel(GL11.GL_SMOOTH);
    // Badlion fills its tesselator (POSITION_COLOR quads); here immediate-mode quads, as the name tag's own buffer is
    // being filled when the border draws. The current colour is kept, so GlStateManager's colour cache stays true.
    GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
    GL11.glBegin(GL11.GL_QUADS);
    try {
      frame(n2, n3, n4, n5, 1.0f, s, null);
    } finally {
      GL11.glEnd();
      GL11.glPopAttrib();
    }
    if (s.mode == Mode.GRADIENT) GlStateManager.shadeModel(GL11.GL_FLAT);
  }

  private static void frame(float f2, float f3, float f4, float f5, float f6, Style s, BufferBuilder b) {
    Cursor c = new Cursor(s);
    if (s.mode != Mode.MOD_COLOR) {
      int n2 = s.startIndex();
      float f7 = s.startOffset();
      if (s.motionDirection == Direction.DIAGONAL) {
        c.start(n2);
        c.left = f7;
        run(f2 - 1.0f, f4 - 1.0f, f3 - f2 + 1.0f, f6, Side.RIGHT, c, b);
        run(f3 + 0.0f, f4 - 1.0f, f5 - f4 + 1.0f, f6, Side.DOWN, c, b);
        c.start(n2);
        c.left = f7;
        run(f2 - 1.0f, f4 + 0.0f, f5 - f4 + 1.0f, f6, Side.DOWN, c, b);
        run(f2 + 0.0f, f5 + 0.0f, f3 - f2 + 1.0f, f6, Side.RIGHT, c, b);
      } else {
        c.start(n2);
        c.left = f7;
        run(f2 - 1.0f, f4 - 1.0f, f3 - f2 + 1.0f, f6, Side.RIGHT, c, b);
        run(f3 + 0.0f, f4 - 1.0f, f5 - f4 + 1.0f, f6, Side.DOWN, c, b);
        run(f3 + 1.0f, f5 + 0.0f, f3 - f2 + 1.0f, f6, Side.LEFT, c, b);
        run(f2 - 1.0f, f5 + 1.0f, f5 - f4 + 1.0f, f6, Side.UP, c, b);
      }
    } else {
      Colour col = c.colour();
      segment(f2 - 1.0f, f4 - 1.0f, f3 + 0.0f, f4 - 1.0f, f6, Side.UP, col, col, b);
      segment(f2 + 0.0f, f5 + 0.0f, f3 + 1.0f, f5 + 0.0f, f6, Side.UP, col, col, b);
      segment(f2 - 1.0f, f4 + 0.0f, f2 - 1.0f, f5 + 1.0f, f6, Side.UP, col, col, b);
      segment(f3 + 0.0f, f4 - 1.0f, f3 + 0.0f, f5 + 0.0f, f6, Side.UP, col, col, b);
    }
  }

  /** {@code LH.a(x, y, length, scale, side, cursor)}: one side, cut into segments that carry on from the last side. */
  private static void run(float f2, float f3, float f4, float f5, Side a2, Cursor c, BufferBuilder b) {
    float f6 = f2, f7 = f3;
    float f8 = c.style.segment;
    boolean more = true;
    while (more) {
      if (c.left <= 0.0f) {
        c.left = f8;
        c.next();
      }
      float f9 = f6 + (float) a2.dx * c.left;
      float f10 = f7 + (float) a2.dy * c.left;
      f4 -= c.left;
      c.left = f8;
      if (f4 < 0.0f) {
        c.left = -f4;
        f9 += (float) a2.dx * f4;
        f10 += (float) a2.dy * f4;
        more = false;
      }
      Colour end = c.style.mode == Mode.GRADIENT ? c.previous() : c.colour();
      segment(f6, f7, f9, f10, f5, a2, c.colour(), end, b);
      if (more) c.next();
      f6 = f9;
      f7 = f10;
    }
    if (c.style.mode == Mode.GRADIENT) c.next();
  }

  /** {@code LH.a(x0, y0, x1, y1, scale, side, from, to)}: a one-pixel quad, its corners coloured by the side. */
  private static void segment(float f2, float f3, float f4, float f5, float f6, Side a2, Colour from, Colour to, BufferBuilder b) {
    float t;
    if (f4 < f2) {
      t = f2;
      f2 = f4;
      f4 = t;
    }
    if (f5 < f3) {
      t = f3;
      f3 = f5;
      f5 = t;
    }
    if (f2 == f4) f4 += 1.0f;
    else f5 += 1.0f;
    float f7 = f2 * f6, f8 = f3 * f6, f9 = f4 * f6, f10 = f5 * f6;
    Colour c6, c7, c5, c4;
    switch (a2) {
      case RIGHT -> { c6 = c7 = to; c4 = c5 = from; }
      case DOWN -> { c6 = c4 = to; c7 = c5 = from; }
      case LEFT -> { c4 = c5 = to; c6 = c7 = from; }
      default -> { c7 = c5 = to; c6 = c4 = from; }
    }
    vertex(b, f7, f8, c6.at(f2, f3));
    vertex(b, f7, f10, c7.at(f2, f5));
    vertex(b, f9, f10, c5.at(f4, f5));
    vertex(b, f9, f8, c4.at(f4, f3));
  }

  private static void vertex(BufferBuilder b, float x, float y, int argb) {
    float r = (float) (argb >> 16 & 0xFF) / 255.0f, g = (float) (argb >> 8 & 0xFF) / 255.0f, bl = (float) (argb & 0xFF) / 255.0f;
    float a = (float) (argb >> 24 & 0xFF) / 255.0f;
    if (alphaSet) a = alpha;
    GL11.glColor4f(r, g, bl, a);
    GL11.glVertex3f(x, y, 0.0f);
  }

  enum Mode { MOD_COLOR, STRIPED, GRADIENT }

  enum Direction { DIAGONAL, CIRCULAR }

  private enum Side {
    UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

    final int dx, dy;

    Side(int dx, int dy) {
      this.dx = dx;
      this.dy = dy;
    }
  }

  /** {@code aCO} as a border colour: its Gson fields, and {@code Z(x, y)}. */
  static final class Colour {
    boolean enabled = true;
    Bytes color;
    float colorModeSpeed = 0.5f;
    String mode = "STATIC";

    static final class Bytes {
      byte red, green, blue, alpha;
    }

    Colour() {}

    Colour(int argb) {
      color = new Bytes();
      color.alpha = (byte) (argb >> 24);
      color.red = (byte) (argb >> 16);
      color.green = (byte) (argb >> 8);
      color.blue = (byte) argb;
    }

    private int argb() {
      if (color == null) return 0;
      return (color.alpha & 0xFF) << 24 | (color.red & 0xFF) << 16 | (color.green & 0xFF) << 8 | (color.blue & 0xFF);
    }

    /** {@code aCO.Z(x, y)}: transparent when disabled; chroma by position on the wall clock ({@code W.a}); else the colour. */
    int at(float x, float y) {
      if (!enabled) return 0;
      if ("CHROMA".equals(mode)) {
        int rgb = Color.HSBtoRGB((float) (((double) System.currentTimeMillis() * ((double) Math.round(10.0f * colorModeSpeed) / 5.0)
            - (double) x * 10.0 - (double) y * 10.0) % 2000.0) / 2000.0f, 0.8f, 0.8f);
        float a = (float) (argb() >>> 24) / 255.0f;
        return rgb & 0xFFFFFF | (int) (a * 255.0f) << 24;
      }
      return argb();
    }
  }

  /** {@code aCM}. */
  static final class Style {
    Mode mode = Mode.GRADIENT;
    List<Colour> modColors = new ArrayList<>(List.of(new Colour(-14826497), new Colour(-741078), new Colour(-16579837)));
    int segmentWidth = 10;
    int animationSpeed = 10;
    Direction motionDirection = Direction.CIRCULAR;
    transient int totalSegments;
    transient float segment;

    /** {@code bqR}. */
    List<Colour> colours() {
      if (modColors == null || modColors.isEmpty()) modColors = new ArrayList<>(List.of(new Colour(-1)));
      return modColors;
    }

    /** {@code hK(perimeter)}: the segment count and length. */
    void layout(int n2) {
      if (segmentWidth < 1) segmentWidth = 1;
      if (motionDirection == Direction.CIRCULAR) {
        totalSegments = Math.round((1.0f - (float) segmentWidth / 100.0f) * 32.0f) * colours().size();
        totalSegments = Math.max(1, totalSegments);
        if (mode == Mode.GRADIENT && colours().size() > 2) {
          int n3 = colours().size() - 4;
          if (n3 < 0) n3 += colours().size();
          totalSegments += n3;
        }
        segment = (float) n2 / (float) totalSegments;
      } else {
        totalSegments = (int) Math.ceil(0.5f * (float) n2 / (float) segmentWidth) * 2;
        segment = segmentWidth;
      }
    }

    /** {@code bqM}: the animation's phase. */
    float phase() {
      int n2 = Math.round(segment * (float) colours().size() / (float) animationSpeed * 1000.0f);
      return (float) (System.currentTimeMillis() % (long) n2) / (float) n2;
    }

    /** {@code bqK}. */
    int startIndex() {
      int n2 = colours().size();
      int n3 = (int) (phase() * (float) n2);
      return n2 - n3 - 1;
    }

    /** {@code bqL}. */
    float startOffset() {
      return phase() * (float) colours().size() * segment % segment;
    }
  }

  /** {@code LH.b}: the colour index walking the frame. */
  private static final class Cursor {
    final Style style;
    int current, prev;
    float left;

    Cursor(Style style) {
      this.style = style;
    }

    Colour colour() {
      return style.colours().get(current);
    }

    Colour previous() {
      return style.colours().get(prev);
    }

    void start(int n2) {
      int n3 = style.colours().size();
      current = n2;
      prev = (n3 + n2 - 1) % n3;
    }

    void next() {
      prev = current;
      current = (current + 1) % style.colours().size();
    }
  }
}
