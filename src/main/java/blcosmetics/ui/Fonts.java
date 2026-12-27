package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's menu fonts: the FreeType font manager {@code KN} with its faces {@code MP}/{@code MN}, a port of
 * research/src/net/badlion/a/{KN,MP,MN,MT}.java on FreeType 2.13.2 (the version Badlion's {@code libfreetype-jni}
 * links, {@link FreeType}), reading the TTFs from the Badlion assets.
 *
 * <ul>
 *   <li>A face is {@code MT}'s file list (the main font, then the fallbacks). {@code MN} keeps the loaded faces
 *       <em>reversed</em> ({@code Lists.reverse}, MN.java:35), so the metrics face {@code Pw().get(0)} (MP.java:362) is
 *       the <em>last</em> file of the list (Kurinto Sans for Roboto and Open Sans), while a glyph comes from the first
 *       file that has it ({@code MP.a} loads every face in reversed order and keeps the last success, MP.java:268-274).
 *   <li>Ascent/descent are that face's {@code ascender}/{@code descender} times {@code size / units_per_EM} with the
 *       float size (MP.java:363-366).
 *   <li>Glyphs: {@code FT_Set_Pixel_Sizes(face, 0, size)} through freetype-jni's float parameters, which its JNI
 *       converts with {@code fcvtzu} (libfreetype-jni.dylib {@code FT_1Set_1Pixel_1Sizes}): the pixel size is the size
 *       <em>truncated</em>. {@code FT_Load_Glyph(index, FT_LOAD_RENDER | 0)} ({@code MT.renderLoadOptions} is 0 for
 *       every face): default hinting, 8-bit anti-aliased bitmap. Advance = {@code advance.x / 64}.
 *   <li>Layout ({@code KN.a(..., MO, MO, aCO, ...)}, KN.java:878-1170): pen x = {@code round(x)}, baseline =
 *       {@code round(y + (metric(mO2) + metric(mO)) / 2)}; a glyph's quad is its bitmap at
 *       {@code (pen + bitmap_left, baseline - bitmap_top)}; the pen moves by {@code (int) advance}. No kerning. Widths
 *       sum {@code (int) (w + advance)} (KN.java:1400-1449).
 *   <li>{@code §} codes as {@code KN} reads them (KN.java:406-420, 675-690): {@code 0-f} set the colour, {@code r}
 *       resets it, the style codes are skipped and nothing of a code is drawn or measured.
 * </ul>
 *
 * Glyphs are rasterized lazily per code point into 512 x 512 alpha pages. Where no FreeType is bundled (only macOS,
 * Linux x86_64 and Windows x86_64 are), AWT's rasterizer stands in with the same layout rules; its glyph shapes and
 * advances are close to, not the same as, Badlion's hinted FreeType ones.
 */
public final class Fonts {
  private Fonts() {}

  /** {@code MT}, with each face's regular file list. */
  public enum Face {
    ROBOTO_REGULAR("ttf/roboto/Roboto-Regular.ttf", "ttf/KurintoSans-Rg.ttf"),
    ROBOTO_BOLD("ttf/roboto/Roboto-Bold.ttf", "ttf/KurintoSans-Bd.ttf"),
    ROBOTO_LIGHT("ttf/roboto/Roboto-Light.ttf", "ttf/KurintoSans-Rg.ttf"),
    OPEN_SANS_REGULAR("ttf/OpenSans-Regular.ttf", "ttf/KurintoSans-Rg.ttf"),
    OPEN_SANS_SEMIBOLD("ttf/OpenSans-SemiBold.ttf", "otf/NotoSansJP-Medium.otf", "otf/NotoSansKR-Medium.otf",
        "otf/NotoSansTC-Medium.otf", "ttf/Cairo-SemiBold.ttf", "ttf/Rubik-Medium.ttf", "ttf/KurintoSans-SemBd.ttf"),
    OPEN_SANS_BOLD("ttf/bold/OpenSans-Bold.ttf", "otf/NotoSansJP-Bold.otf", "otf/NotoSansKR-Bold.otf", "otf/NotoSansTC-Bold.otf",
        "ttf/bold/Cairo-Bold.ttf", "ttf/bold/Rubik-Bold.ttf", "ttf/bold/KurintoSans-Bd.ttf"),
    FJALLA_ONE("ttf/FjallaOne-Regular.ttf"),
    /**
     * Text with no font of its own ({@code jm_0} with a null {@code guiFont}): Badlion's "Menu Font" setting
     * ({@code jm_0.Jn()} → {@code df_1.defaultFont}, wx_2.java:635): Roboto Regular ("BLC 4.0", the default), Open Sans
     * SemiBold ("BLC 3.0") or Open Sans Regular ("BLC 2.0").
     */
    MENU();

    final String[] files;

    Face(String... files) {
      this.files = new String[files.length];
      for (int i = 0; i < files.length; i++) this.files[i] = "assets/minecraft/blc/font/" + files[i];
    }
  }

  private static AssetSource assets;
  /** FreeType, once loaded; null on a platform without the bundled library (the AWT fallback is used). */
  private static FreeType freeType;
  /** Loaded faces; a face whose main file couldn't be read isn't cached while the assets aren't set yet (A4-M15). */
  private static final Map<Face, Optional<Loaded>> FACES = new EnumMap<>(Face.class);
  /** Atlases by face ordinal and pixel size (sizes up to 255 px; larger ones are never used by the menus but still work). */
  private static final Atlas[][] ATLASES = new Atlas[Face.values().length][256];
  private static final Map<Long, Atlas> LARGE_ATLASES = new HashMap<>();
  private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
  /** Minecraft's 16 colours for {@code §0-§f}. */
  private static final int[] CODE_COLORS = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
      0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

  /** Called from the init thread: the assets, and FreeType from {@code nativesDir} (loaded here, used on the render thread). */
  public static void init(AssetSource source, Path nativesDir) {
    FreeType.load(nativesDir).ifPresent(ft -> {
      BadlionCosmetics.LOG.info("Menu fonts: FreeType {}", ft.version());
      freeType = ft;
    });
    assets = source;
  }

  /** A rasterized glyph: 8-bit coverage, bearings and advance in pixels ({@code MZ}). */
  record Bitmap(int width, int rows, int left, int top, float advance, byte[] alpha) {}

  /**
   * One {@code MN} at one pixel size: the glyph source (FreeType faces or AWT fonts, in {@code MT} order) and the
   * metrics face's numbers.
   */
  private record Loaded(List<FreeType.Face> ftFaces, Font[] awtFonts, int unitsPerEm, int ascender, int descender) {
    /** {@code MP.a(cp, style, size, false)}: the glyph from the first face that has and loads it, or null. */
    Bitmap rasterize(int cp, float size) {
      return ftFaces != null ? rasterizeFt(cp, size) : rasterizeAwt(cp, size);
    }

    private Bitmap rasterizeFt(int cp, float size) {
      int px = (int) size; // freetype-jni's fcvtzu
      for (FreeType.Face face : ftFaces) {
        int index = face.charIndex(cp);
        if (index == 0) continue;
        face.setPixelSizes(0, px); // MN.bH sets every face; only the face being loaded matters
        FreeType.Glyph g = face.load(index, FreeType.LOAD_RENDER);
        if (g == null) continue;
        return new Bitmap(g.width(), g.rows(), g.left(), g.top(), g.advance26_6() / 64.0f, g.pixels());
      }
      return null;
    }

    private Bitmap rasterizeAwt(int cp, float size) {
      Font font = null;
      for (Font f : awtFonts) if (f.canDisplay(cp)) { font = f; break; }
      if (font == null) return null;
      font = font.deriveFont((float) (int) size);
      GlyphVector gv = font.createGlyphVector(FRC, new String(Character.toChars(cp)));
      float advance = Math.round(gv.getGlyphMetrics(0).getAdvanceX());
      Rectangle2D bounds = gv.getPixelBounds(FRC, 0, 0);
      int ox = (int) Math.floor(bounds.getX()), oy = (int) Math.floor(bounds.getY());
      int w = (int) Math.ceil(bounds.getWidth()) + 1, h = (int) Math.ceil(bounds.getHeight()) + 1;
      if (bounds.isEmpty()) return new Bitmap(0, 0, 0, 0, advance, new byte[0]);
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setColor(java.awt.Color.WHITE);
      g.drawGlyphVector(gv, -ox, -oy);
      g.dispose();
      byte[] alpha = new byte[w * h];
      for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) alpha[y * w + x] = (byte) (img.getRGB(x, y) >>> 24);
      return new Bitmap(w, h, ox, -oy, advance, alpha);
    }
  }

  /** {@link Face#MENU} as the setting picks it now. */
  static Face resolve(Face f) {
    if (f != Face.MENU) return f;
    return switch (blcosmetics.BadlionConfig.menuFont) {
      case 1 -> Face.OPEN_SANS_SEMIBOLD;
      case 2 -> Face.OPEN_SANS_REGULAR;
      default -> Face.ROBOTO_REGULAR;
    };
  }

  private static Loaded face(Face f) {
    f = resolve(f);
    Optional<Loaded> cached = FACES.get(f);
    if (cached != null) return cached.orElse(null);
    if (assets == null) return null; // not initialised yet: try again later
    boolean ready = true;
    for (String file : f.files)
      if (!assets.ready(file)) { // a CDN chunk still downloading: try again on a later frame
        assets.prefetch(file);
        ready = false;
      }
    if (!ready) return null;
    Loaded l = load(f);
    FACES.put(f, Optional.ofNullable(l));
    return l;
  }

  /** {@code MN.a(Library, List)}: every file of the list that loads, skipping missing or broken ones. */
  private static Loaded load(Face f) {
    List<FreeType.Face> ft = new ArrayList<>();
    List<Font> awt = new ArrayList<>();
    int[] m = null; // the metrics face: the last file that loaded (MN's reversed list, index 0)
    for (String file : f.files) {
      Optional<byte[]> bytes;
      try {
        bytes = assets.read(file);
      } catch (java.io.IOException e) {
        bytes = Optional.empty();
      }
      if (bytes.isEmpty()) {
        BadlionCosmetics.LOG.warn("Font {} not found", file);
        continue;
      }
      byte[] b = bytes.get();
      if (freeType != null) {
        FreeType.Face face = freeType.newFace(b);
        if (face == null) {
          BadlionCosmetics.LOG.warn("FreeType couldn't open {}", file);
          continue;
        }
        ft.add(face);
        m = new int[] {face.unitsPerEm, face.ascender, face.descender};
      } else {
        try {
          awt.add(Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(b)));
          m = metrics(b);
        } catch (Exception bad) {
          BadlionCosmetics.LOG.warn("Font {} failed: {}", file, bad.getClass().getSimpleName());
        }
      }
    }
    if (m == null) return null;
    return freeType != null ? new Loaded(ft, null, m[0], m[1], m[2]) : new Loaded(null, awt.toArray(Font[]::new), m[0], m[1], m[2]);
  }

  /** {@code head.unitsPerEm}, {@code hhea.ascender}, {@code hhea.descender} from the font file (the AWT fallback). */
  static int[] metrics(byte[] ttf) {
    ByteBuffer b = ByteBuffer.wrap(ttf);
    int tables = b.getShort(4) & 0xFFFF;
    int upem = 2048, asc = 0, desc = 0;
    for (int i = 0; i < tables; i++) {
      int rec = 12 + 16 * i;
      String tag = new String(ttf, rec, 4, java.nio.charset.StandardCharsets.US_ASCII);
      int off = b.getInt(rec + 8);
      if (tag.equals("head")) upem = b.getShort(off + 18) & 0xFFFF;
      else if (tag.equals("hhea")) {
        asc = b.getShort(off + 4);
        desc = b.getShort(off + 6);
      }
    }
    return new int[] {upem, asc, desc};
  }

  /** Face ascent at {@code size} px ({@code MO.ASCENT}, the float size, MP.java:363-364). */
  public static float ascent(Face f, float size) {
    Loaded l = face(f);
    return l == null ? size * 0.9f : l.ascender * (size / l.unitsPerEm);
  }

  /** Face descent at {@code size} px, negative ({@code MO.DESCENT}). */
  public static float descent(Face f, float size) {
    Loaded l = face(f);
    return l == null ? -size * 0.25f : l.descender * (size / l.unitsPerEm);
  }

  /** The line height {@code KN.a(mT, size, ASCENT, DESCENT)}: ascent minus descent. */
  public static float lineHeight(Face f, float size) {
    return ascent(f, size) - descent(f, size);
  }

  /**
   * Glyphs of one face at one pixel size ({@code MP}'s glyph map {@code azf} and its texture {@code MR}), rasterized on
   * first use into 512 x 512 alpha pages (shelf packing); a page is uploaded again before drawing when glyphs were
   * added to it.
   */
  private static final class Atlas {
    private static final int PAGE = 512;
    private static final float[] EMPTY = {-1, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    final Loaded face;
    final float size;
    /** Per code point: page (-1: nothing to draw), u0 v0 u1 v1, left top w h, advance. */
    final Map<Integer, float[]> glyphs = new HashMap<>();
    final List<BufferedImage> pages = new ArrayList<>();
    final List<UiTextures.Tex> textures = new ArrayList<>();
    final List<Boolean> dirty = new ArrayList<>();
    private int penX, penY, rowH;

    Atlas(Loaded face, float size) {
      this.face = face;
      this.size = size;
    }

    /** Latin-1 glyphs by code point, the rest in {@link #glyphs}: the menus' text is nearly all ASCII. */
    private final float[][] latin = new float[256][];

    float[] glyph(int cp) {
      float[] g = cp < 256 ? latin[cp] : glyphs.get(cp);
      if (g == null) {
        Bitmap b = face.rasterize(cp, size);
        g = b == null ? EMPTY : pack(b);
        if (cp < 256) latin[cp] = g;
        else glyphs.put(cp, g);
      }
      return g;
    }

    private float[] pack(Bitmap b) {
      int w = Math.min(b.width(), PAGE - 2), h = Math.min(b.rows(), PAGE - 2);
      if (w <= 0 || h <= 0) return new float[] {-1, 0, 0, 0, 0, b.left(), b.top(), 0, 0, b.advance()}; // ML empty
      if (pages.isEmpty() || penX + w + 2 > PAGE) {
        penX = 1;
        penY += rowH + 2;
        rowH = 0;
      }
      if (pages.isEmpty() || penY + h + 2 > PAGE) {
        pages.add(new BufferedImage(PAGE, PAGE, BufferedImage.TYPE_INT_ARGB));
        textures.add(null);
        dirty.add(true);
        penX = 1;
        penY = 1;
        rowH = 0;
      }
      int page = pages.size() - 1;
      BufferedImage img = pages.get(page);
      for (int y = 0; y < h; y++)
        for (int x = 0; x < w; x++) img.setRGB(penX + x, penY + y, (b.alpha()[y * b.width() + x] & 0xFF) << 24 | 0xFFFFFF);
      float[] out = {page, penX / (float) PAGE, penY / (float) PAGE, (penX + w) / (float) PAGE, (penY + h) / (float) PAGE,
          b.left(), b.top(), w, h, b.advance()};
      dirty.set(page, true);
      penX += w + 2;
      rowH = Math.max(rowH, h);
      return out;
    }

    void release() {
      for (UiTextures.Tex t : textures) if (t != null) t.delete();
    }

    void bind(int page) {
      if (dirty.get(page)) {
        UiTextures.Tex old = textures.get(page);
        if (old != null) old.delete();
        textures.set(page, UiTextures.upload(pages.get(page)));
        dirty.set(page, false);
      }
      textures.get(page).bind();
    }
  }

  /** Frees every atlas's textures and glyphs (switched off); the faces stay loaded and atlases fill again on use. */
  static void release() {
    for (Atlas[] bySize : ATLASES)
      for (int px = 0; px < bySize.length; px++) {
        if (bySize[px] != null) bySize[px].release();
        bySize[px] = null;
      }
    for (Atlas a : LARGE_ATLASES.values()) a.release();
    LARGE_ATLASES.clear();
  }

  /** The glyph map for {@code size}: keyed by the truncated pixel size, which is all FreeType sees. */
  private static Atlas atlas(Face f, float size) {
    f = resolve(f);
    int px = Math.max(1, (int) size);
    Atlas[] bySize = ATLASES[f.ordinal()];
    Atlas a = px < bySize.length ? bySize[px] : LARGE_ATLASES.get((long) f.ordinal() << 32 | px);
    if (a == null) {
      Loaded l = face(f);
      if (l == null) return null;
      a = new Atlas(l, px);
      if (px < bySize.length) bySize[px] = a;
      else LARGE_ATLASES.put((long) f.ordinal() << 32 | px, a);
    }
    return a;
  }

  /** The length of the {@code §} code at {@code i} (2 for a known code, else 0), as KN reads them. */
  private static int code(String s, int i) {
    if (s.charAt(i) != '\u00a7' || i + 1 >= s.length()) return 0;
    return "0123456789abcdefklmnor".indexOf(Character.toLowerCase(s.charAt(i + 1))) >= 0 ? 2 : 0;
  }

  /** Width of {@code s} in pixels ({@code §} codes take no space). */
  public static float width(Face f, float size, String s) {
    Atlas a = atlas(f, size);
    if (a == null || s == null) return 0;
    float w = 0;
    for (int i = 0; i < s.length(); ) {
      int c = code(s, i);
      if (c > 0) {
        i += c;
        continue;
      }
      int cp = s.codePointAt(i);
      w = (int) (w + a.glyph(cp)[9]); // KN.java:1445
      i += Character.charCount(cp);
    }
    return w;
  }

  /**
   * Draws {@code s} with its baseline at {@code y + ascent} ({@code KN.a(..., MO.ASCENT, MO.ASCENT, ...)}: the y is
   * offset by the mean of the two metrics, then rounded). Returns the width.
   */
  public static float draw(Face f, float size, String s, float x, float y, int argb) {
    return drawAt(f, size, s, x, y + ascent(f, size), argb);
  }

  /** Draws {@code s} with its baseline at {@code baseline}. */
  public static float drawAt(Face f, float size, String s, float x, float baseline, int argb) {
    Atlas a = atlas(f, size);
    if (a == null || s == null || s.isEmpty() || (argb >>> 24) == 0) return 0;
    GlStateManager.blendFuncSeparate(770, 771, 1, 771);
    int px = Math.round(x), by = Math.round(baseline), page = -1;
    int alpha = argb & 0xFF000000;
    Gui.color(argb);
    for (int i = 0; i < s.length(); ) {
      int c = code(s, i);
      if (c > 0) { // §0-f colour, §r reset
        int k = "0123456789abcdefklmnor".indexOf(Character.toLowerCase(s.charAt(i + 1)));
        if (k < 16 || k == 21) {
          if (page != -1) GL11.glEnd();
          page = -1;
          Gui.color(k < 16 ? alpha | CODE_COLORS[k] : argb);
        }
        i += c;
        continue;
      }
      int cp = s.codePointAt(i);
      i += Character.charCount(cp);
      float[] g = a.glyph(cp);
      if (g[0] < 0) { // nothing to draw (space, or no face has it)
        px += (int) g[9];
        continue;
      }
      if ((int) g[0] != page) {
        if (page != -1) GL11.glEnd();
        page = (int) g[0];
        a.bind(page);
        GL11.glBegin(GL11.GL_QUADS);
      }
      float gx = px + g[5], gy = by - g[6]; // (pen + bitmap_left, baseline - bitmap_top), KN.java:1097
      GL11.glTexCoord2f(g[1], g[2]); GL11.glVertex2f(gx, gy);
      GL11.glTexCoord2f(g[1], g[4]); GL11.glVertex2f(gx, gy + g[8]);
      GL11.glTexCoord2f(g[3], g[4]); GL11.glVertex2f(gx + g[7], gy + g[8]);
      GL11.glTexCoord2f(g[3], g[2]); GL11.glVertex2f(gx + g[7], gy);
      px += (int) g[9];
    }
    if (page != -1) GL11.glEnd();
    GlStateManager.blendFunc(770, 771);
    return px - Math.round(x);
  }

  /**
   * One line of a gui3 text element ({@code ah_0.a(IR)}, ah_0.java:123-193) in a box: horizontal justify 0/0.5/1,
   * vertical 0 (top, baseline at y + ascent) or 0.5 (centred: baseline = y + h/2 + (ascent + descent)/2), truncated with
   * "..." when {@code truncate} and it doesn't fit ({@code aQ.a}).
   */
  public static void box(Face f, float size, String s, float x, float y, float w, float h, float hAlign, float vAlign,
                         boolean truncate, int argb) {
    if (s == null) return;
    if (truncate) s = truncate(f, size, s, w);
    float tw = width(f, size, s);
    float tx = x + hAlign * (w - tw);
    float baseline;
    if (vAlign == 0.5f) baseline = y + 0.5f * h + (descent(f, size) + ascent(f, size)) * 0.5f;
    else if (vAlign == 1.0f) baseline = y + h + descent(f, size);
    else baseline = y + ascent(f, size);
    drawAt(f, size, s, tx, baseline, argb);
  }

  /** The last truncation of each string (face, size, width and result), so a label isn't cut again every frame. */
  private record Cut(Face face, float size, float width, String result) {}

  private static final Map<String, Cut> CUTS = new HashMap<>();

  /** {@code aQ.a(string, width, measure)}: the longest prefix plus "..." that fits, or the string if it fits. */
  public static String truncate(Face f, float size, String s, float w) {
    Face face = resolve(f); // MENU follows the menu font setting
    Cut c = CUTS.get(s);
    if (c != null && c.face() == face && c.size() == size && c.width() == w) return c.result();
    String r = cut(f, size, s, w);
    if (atlas(f, size) == null) return r; // fonts not loaded yet: widths are 0 for now, don't keep the answer
    if (CUTS.size() > 4096) CUTS.clear();
    CUTS.put(s, new Cut(face, size, w, r));
    return r;
  }

  private static String cut(Face f, float size, String s, float w) {
    if (width(f, size, s) <= w) return s;
    for (int n = s.codePointCount(0, s.length()) - 1; n > 0; n--) {
      String t = s.substring(0, s.offsetByCodePoints(0, n)) + "...";
      if (width(f, size, t) <= w) return t;
    }
    return "...";
  }
}
