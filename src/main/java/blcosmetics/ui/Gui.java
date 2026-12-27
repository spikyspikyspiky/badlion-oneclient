package blcosmetics.ui;

import blcosmetics.BadlionConfig;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's gui3 drawing ({@code yq_1} render setup, research/src/net/badlion/a/yq_1.java:155-176, and the primitives of
 * {@code gi_1}): an ortho over the raw display in pixels ({@code glOrtho(0, displayWidth, displayHeight, 0)}), ignoring
 * Minecraft's GUI scale; every style size is {@code px x UI Scale} ({@code kp_0}). All coordinates here are display
 * pixels. Rounded rectangles use {@code gi_1}'s non-batched path (a polygon plus the four corner-piece textures,
 * gi_1.java:280-365) and outlines its 18-segment strips with alpha +25 (gi_1.java:410-490).
 */
public final class Gui {
  private Gui() {}

  private static final Deque<int[]> CLIPS = new ArrayDeque<>();

  /** {@code kb_0.getScale() * DISPLAY_MULTIPLIER} (the multiplier is 1 on 1.8.9). */
  public static float scale() {
    return BadlionConfig.uiScaleFactor();
  }

  /** A style size: {@code kp_0} = value x UI Scale. */
  public static float px(float v) {
    return v * scale();
  }

  public static int width() {
    return Math.max(1, Minecraft.getInstance().width);
  }

  public static int height() {
    return Math.max(1, Minecraft.getInstance().height);
  }

  /** Mouse x in display pixels ({@code yq_1.java:911-933}). */
  public static int mouseX() {
    return Mouse.getX();
  }

  /** Mouse y in display pixels, top-down: {@code displayHeight - Mouse.getY()} as ave.java:1719 passes it. */
  public static int mouseY() {
    return height() - Mouse.getY();
  }

  /** {@code yq_1.java:160-176}: the pixel ortho, blend on, alpha test on, depth off. */
  public static void begin() {
    GlStateManager.matrixMode(GL11.GL_PROJECTION);
    GlStateManager.pushMatrix();
    GlStateManager.loadIdentity();
    GlStateManager.ortho(0.0, width(), height(), 0.0, 1000.0, 3500.0);
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.pushMatrix();
    GlStateManager.loadIdentity();
    GlStateManager.translatef(0.0f, 0.0f, -1900.0f);
    GlStateManager.disableDepthTest();
    GlStateManager.disableLighting();
    GlStateManager.disableCull();
    GlStateManager.enableBlend();
    GlStateManager.enableAlphaTest();
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.0f);
    GlStateManager.enableTexture();
  }

  public static void end() {
    popAllClips();
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
    GlStateManager.matrixMode(GL11.GL_PROJECTION);
    GlStateManager.popMatrix();
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.popMatrix();
    GlStateManager.enableDepthTest();
    GlStateManager.color4f(1, 1, 1, 1);
  }

  /** Every primitive blends ({@code gi_1} sets it each draw; a preview in between turns it off). */
  static void color(int argb) {
    GlStateManager.enableBlend();
    GlStateManager.color4f((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
  }

  /** {@code gi_1.a(x, y, w, h, aCO)}: a plain rectangle. */
  public static void rect(float x, float y, float w, float h, int argb) {
    if ((argb >>> 24) == 0) return;
    GlStateManager.disableTexture();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    color(argb);
    GL11.glBegin(GL11.GL_QUADS);
    GL11.glVertex2f(x, y);
    GL11.glVertex2f(x, y + h);
    GL11.glVertex2f(x + w, y + h);
    GL11.glVertex2f(x + w, y);
    GL11.glEnd();
    GlStateManager.enableTexture();
  }

  /** {@code gi_1.a(x, y, w, h, ji_0, aCO)} with one radius on every corner. */
  public static void round(float x, float y, float w, float h, float r, int argb) {
    round(x, y, w, h, r, r, r, r, argb);
  }

  /**
   * {@code gi_1.a(x, y, w, h, tl, bl, tr, br, aCO, false, null)} (gi_1.java:280-365): the inner polygon in the colour,
   * then each corner as its {@code corner_piece_N.png} quarter circle, radii truncated to whole pixels.
   */
  public static void round(float x, float y, float w, float h, float tl, float bl, float tr, float br, int argb) {
    if ((argb >>> 24) == 0) return;
    int n3 = (int) tl, n4 = (int) bl, n5 = (int) tr, n6 = (int) br;
    float x2 = x + w, y2 = y + h;
    GlStateManager.disableTexture();
    GlStateManager.blendFunc(770, 771);
    color(argb);
    GL11.glBegin(GL11.GL_QUADS);
    GL11.glVertex2f(x + n3, y); GL11.glVertex2f(x2 - n5, y); GL11.glVertex2f(x2 - n5, y + n5); GL11.glVertex2f(x + n3, y + n3);
    GL11.glVertex2f(x2 - n5, y + n5); GL11.glVertex2f(x2, y + n5); GL11.glVertex2f(x2, y2 - n6); GL11.glVertex2f(x2 - n6, y2 - n6);
    GL11.glVertex2f(x + n4, y2 - n4); GL11.glVertex2f(x2 - n6, y2 - n6); GL11.glVertex2f(x2 - n6, y2); GL11.glVertex2f(x + n4, y2);
    GL11.glVertex2f(x, y + n3); GL11.glVertex2f(x + n3, y + n3); GL11.glVertex2f(x + n4, y2 - n4); GL11.glVertex2f(x, y2 - n4);
    GL11.glVertex2f(x + n3, y + n3); GL11.glVertex2f(x2 - n5, y + n5); GL11.glVertex2f(x2 - n6, y2 - n6); GL11.glVertex2f(x + n4, y2 - n4);
    GL11.glEnd();
    GlStateManager.enableTexture();
    if (n3 > 0) corner(CORNERS[0], x, y, n3, argb);
    if (n4 > 0) corner(CORNERS[1], x, y2 - n4, n4, argb);
    if (n6 > 0) corner(CORNERS[2], x2 - n6, y2 - n6, n6, argb);
    if (n5 > 0) corner(CORNERS[3], x2 - n5, y, n5, argb);
  }

  private static final String[] CORNERS = {"blc/textures/gui/container/corner_piece_1.png", "blc/textures/gui/container/corner_piece_2.png",
      "blc/textures/gui/container/corner_piece_3.png", "blc/textures/gui/container/corner_piece_4.png"};

  private static void corner(String path, float x, float y, float size, int argb) {
    UiTextures.Tex t = UiTextures.get(path);
    if (t == null) return;
    t.bind();
    color(argb);
    quad(x, y, size, size, 0, 0, 1, 1);
  }

  /**
   * {@code gi_1.a(x, y, w, h, tl, bl, tr, br, width, colors)} (gi_1.java:410-490): one triangle strip around the box, 18
   * segments per corner, the line centred on the edge ({@code +-width}), alpha raised by 25 as Badlion does.
   */
  static void strip(float f2, float f3, float f4, float f5, float f6, float f7, float f8, float f9, float f10, int argb) {
    stripColored(f2, f3, f4, f5, f6, f7, f8, f9, f10, Math.min((argb >>> 24) + 25, 255) << 24 | argb & 0xFFFFFF);
  }

  private static void stripColored(float f2, float f3, float f4, float f5, float f6, float f7, float f8, float f9, float f10, int c) {
    float f12 = f2 + f4, f13 = f3 + f5;
    GlStateManager.disableTexture();
    GlStateManager.blendFunc(770, 771);
    color(c);
    int n3 = 18;
    float step = 90.0f / n3;
    GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
    GL11.glVertex2f(f2 + f6, f3 + f10);
    GL11.glVertex2f(f2 + f6, f3 - f10);
    GL11.glVertex2f(f12 - f8, f3 + f10);
    GL11.glVertex2f(f12 - f8, f3 - f10);
    float cx = f12 - f8, cy = f3 + f8;
    for (int i = 0; i < n3; ++i) arc(cx, cy, f8, f10, 90.0f - i * step);
    GL11.glVertex2f(f12 + f10, f13 - f9);
    GL11.glVertex2f(f12 - f10, f13 - f9);
    cx = f12 - f9;
    cy = f13 - f9;
    for (int i = n3; i >= 0; --i) arc(cx, cy, f9, f10, i * step + 270.0f);
    GL11.glVertex2f(f2 + f7, f13 + f10);
    GL11.glVertex2f(f2 + f7, f13 - f10);
    cx = f2 + f7;
    cy = f13 - f7;
    for (int i = n3; i >= 0; --i) arc(cx, cy, f7, f10, i * step + 180.0f);
    GL11.glVertex2f(f2 - f10, f3 + f6);
    GL11.glVertex2f(f2 + f10, f3 + f6);
    cx = f2 + f6;
    cy = f3 + f6;
    for (int i = n3; i >= 0; --i) arc(cx, cy, f6, f10, i * step + 90.0f);
    GL11.glEnd();
    GlStateManager.enableTexture();
  }

  /** {@code cos/sin(toRadians(d))} for whole degrees 0..360, the same doubles {@link #arc} computed per vertex. */
  private static final double[] COS = new double[361], SIN = new double[361];

  static {
    for (int d = 0; d <= 360; d++) {
      COS[d] = Math.cos(Math.toRadians((float) d));
      SIN[d] = Math.sin(Math.toRadians((float) d));
    }
  }

  private static void arc(float cx, float cy, float r, float w, float deg) {
    int d = (int) deg;
    boolean table = d == deg && d >= 0 && d <= 360; // the strip's angles are whole multiples of 5 degrees
    double c = table ? COS[d] : Math.cos(Math.toRadians(deg)), s = table ? SIN[d] : Math.sin(Math.toRadians(deg));
    GL11.glVertex2f((float) (cx + (r + w) * c), (float) (cy - (r + w) * s));
    GL11.glVertex2f((float) (cx + (r - w) * c), (float) (cy - (r - w) * s));
  }

  /**
   * {@code gi_1.a(x, y, w, h, jg_0)} (gi_1.java:492-518) for {@code jg_0(thickness, colour, radius)}. Badlion's menus
   * run the batched path ({@code gi_1.tb}, set in yq_1.java:173-176 when {@code akr_0.bDT()}): measured live, the border
   * is {@code thickness} pixels just inside the box edge, in its own colour over the fill (no +25 alpha). Drawn here as
   * the strip centred half a thickness inside the edge.
   */
  public static void outline(float x, float y, float w, float h, float thickness, float radius, int argb) {
    float t = thickness / 2.0f, r = Math.max(0, radius - t);
    stripColored(x + t, y + t, w - thickness, h - thickness, r, r, r, r, t, argb);
  }

  /** A textured quad in the current texture. */
  public static void quad(float x, float y, float w, float h, float u0, float v0, float u1, float v1) {
    GL11.glBegin(GL11.GL_QUADS); // corners in vanilla's (and Badlion's) order: bottom left first, counter-clockwise
    GL11.glTexCoord2f(u0, v1); GL11.glVertex2f(x, y + h);
    GL11.glTexCoord2f(u1, v1); GL11.glVertex2f(x + w, y + h);
    GL11.glTexCoord2f(u1, v0); GL11.glVertex2f(x + w, y);
    GL11.glTexCoord2f(u0, v0); GL11.glVertex2f(x, y);
    GL11.glEnd();
  }

  /** {@code gi_1.a(x, y, w, h, aCO, texture)}: a Badlion texture tinted by {@code argb}. */
  public static void texture(String path, float x, float y, float w, float h, int argb) {
    UiTextures.Tex t = UiTextures.get(path);
    if (t == null) return;
    t.bind();
    GlStateManager.blendFunc(770, 771);
    color(argb);
    quad(x, y, w, h, 0, 0, 1, 1);
  }

  /**
   * An image with its aspect kept, fitted inside the box and centred: {@code ae_0} with {@code bx(true)} and
   * {@code a.BOTH} (research/src/net/badlion/a/ae_0.java:131-161), as gui3 icon buttons draw their icons.
   */
  public static void textureFit(String path, float x, float y, float w, float h, int argb) {
    UiTextures.Tex t = UiTextures.get(path);
    if (t == null) return;
    float fw = h * t.width / t.height, fh = h;
    if (fw > w) {
      fw = w;
      fh = w * t.height / t.width;
    }
    texture(path, (int) (x + (w - fw) / 2), (int) (y + (h - fh) / 2), fw, fh, argb);
  }

  /** The texture's size in pixels, or null while it isn't loaded. */
  public static int[] size(String path) {
    UiTextures.Tex t = UiTextures.get(path);
    return t == null ? null : new int[] {t.width, t.height};
  }

  /** Drops every clip (for overlays such as tooltips, which draw above everything). */
  static void popAllClips() {
    while (!CLIPS.isEmpty()) popClip();
  }

  /** Clips drawing to a rectangle (intersected with the current clip), in display pixels. */
  public static void pushClip(float x, float y, float w, float h) {
    int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), x1 = (int) Math.ceil(x + w), y1 = (int) Math.ceil(y + h);
    int[] top = CLIPS.peek();
    if (top != null) {
      x0 = Math.max(x0, top[0]);
      y0 = Math.max(y0, top[1]);
      x1 = Math.min(x1, top[2]);
      y1 = Math.min(y1, top[3]);
    }
    CLIPS.push(new int[] {x0, y0, Math.max(x0, x1), Math.max(y0, y1)});
    apply();
  }

  /** Whether any of a box is inside the current clip ({@code clip(...) != null} without the array). */
  static boolean visible(float x, float y, float w, float h) {
    return clip(x, y, w, h, null);
  }

  /** The part of a box inside the current clip as {x, y, w, h}, or null when nothing of it is visible. */
  static float[] clip(float x, float y, float w, float h) {
    float[] out = new float[4];
    return clip(x, y, w, h, out) ? out : null;
  }

  /** {@link #clip(float, float, float, float)} into {@code out} (when not null); false when nothing is visible. */
  static boolean clip(float x, float y, float w, float h, float[] out) {
    float x0 = x, y0 = y, x1 = x + w, y1 = y + h;
    int[] top = CLIPS.peek();
    if (top != null) {
      x0 = Math.max(x0, top[0]);
      y0 = Math.max(y0, top[1]);
      x1 = Math.min(x1, top[2]);
      y1 = Math.min(y1, top[3]);
    }
    if (!(x1 > x0 && y1 > y0)) return false;
    if (out != null) {
      out[0] = x0;
      out[1] = y0;
      out[2] = x1 - x0;
      out[3] = y1 - y0;
    }
    return true;
  }

  public static void popClip() {
    CLIPS.pop();
    apply();
  }

  private static void apply() {
    int[] c = CLIPS.peek();
    if (c == null) {
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      return;
    }
    GL11.glEnable(GL11.GL_SCISSOR_TEST);
    GL11.glScissor(c[0], height() - c[3], c[2] - c[0], c[3] - c[1]);
  }

  public static boolean inside(float mx, float my, float x, float y, float w, float h) {
    return mx >= x && my >= y && mx < x + w && my < y + h;
  }

  /** Linear blend of two ARGB colours, per channel. */
  public static int lerp(int a, int b, float t) {
    t = Math.max(0, Math.min(1, t));
    int out = 0;
    for (int s = 0; s < 32; s += 8) {
      int ca = a >>> s & 255, cb = b >>> s & 255;
      out |= Math.round(ca + (cb - ca) * t) << s;
    }
    return out;
  }
}
