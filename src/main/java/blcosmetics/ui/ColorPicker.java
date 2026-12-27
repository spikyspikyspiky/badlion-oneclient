package blcosmetics.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.function.Consumer;
import org.lwjgl.input.Mouse;

/**
 * A card's colour picker: {@code AY} (research/src/net/badlion/a/AY.java) with {@code bJ(true)} draws the colour wheel
 * ({@code gp_1.vo}) and toggles {@code AZ} (AZ.java), the picker, in a {@code color-picker-sb} box beside it
 * ({@code ku_0(width + 10)}, {@code ku_0(-height)}; 410 x 330, or 365 with the speed row; IR.java:527-559): the 200 px
 * saturation/brightness square ({@code be_0} over {@code main-color-rectangle.png}), the hue and alpha sliders
 * ({@code bh_0}, {@code bi_0}: 50 x 200, a 2 px overhanging white handle with a shadow), the presets column ("S" and seven
 * fixed colours, "R" and the recent ones), Effect (the {@code aCO.a} options with opacity and without gradient:
 * Breathing, Rainbow, Static, Chroma), Hex, the R/G/B/A readout and, unless Static, Speed (the player's own animation
 * speed for that item, local to the session as {@code aCO}'s is; {@code ModColor.ownSpeed}). A left-pointing arrow marks
 * the swatch ({@code AZ.a(IR)}). A click outside closes it ({@code AY.o}); closing remembers the colour in the recent
 * list ({@code AY.Ck}, 12 kept) and hands it back ({@code YY}: the card writes it with {@code awr()} and sends
 * {@code aCY.P}). The recent list lives for the session (Badlion keeps it in the mod profile).
 */
final class ColorPicker {
  private static final String[] MODES = {"BREATHING", "RAINBOW", "STATIC", "CHROMA"};
  private static final String[] MODE_NAMES = {"Breathing", "Rainbow", "Static", "Chroma"};
  private static final int[] PRESETS = {-65536, -16454869, -15650305, -329216, -438268, -4980481, -3815995};
  private static final Deque<Integer> RECENT = new ArrayDeque<>();

  private final float swatchX, swatchY, swatchW, swatchH;
  private final Consumer<ColorPicker> done;
  private float hue, sat, bright, alpha;
  private int mode;
  private float speed;
  private boolean dragSquare, dragHue, dragAlpha;
  private boolean modeOpen;
  private final Popup.SliderRow speedSlider;
  private final Widgets.Search hex;
  private final long opened = System.currentTimeMillis();

  ColorPicker(float swatchX, float swatchY, float swatchW, float swatchH, JsonObject data, int base, float speed,
              Consumer<ColorPicker> done) {
    this.swatchX = swatchX;
    this.swatchY = swatchY;
    this.swatchW = swatchW;
    this.swatchH = swatchH;
    this.done = done;
    int argb = base;
    mode = 2;
    if (data != null && data.get("color") instanceof JsonPrimitive p) {
      if (p.isNumber()) argb = p.getAsInt();
      else mode = Math.max(0, java.util.Arrays.asList(MODES).indexOf(p.getAsString()));
    }
    if ((argb >>> 24) == 0) argb |= 0xFF000000;
    setColor(argb);
    this.speed = speed;
    speedSlider = (Popup.SliderRow) Popup.slider(0, 1, 0.1f, speed, v -> this.speed = v);
    hex = new Widgets.Search("FFFFFF", 6, hexText());
  }

  private void setColor(int argb) {
    float[] hsb = Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
    hue = hsb[0];
    sat = hsb[1];
    bright = hsb[2];
    alpha = (argb >>> 24) / 255.0f;
  }

  /** The colour as ARGB ({@code AZ.Cp}). */
  int argb() {
    int rgb = Color.HSBtoRGB(hue, sat, bright) & 0xFFFFFF;
    return Math.round(alpha * 255) << 24 | rgb;
  }

  /** The {@code color} value {@code awr()} writes: the ARGB int when Static, else the mode's name. */
  void writeTo(JsonObject data) {
    if (MODES[mode].equals("STATIC")) data.addProperty("color", argb());
    else data.addProperty("color", MODES[mode]);
  }

  /** The Speed slider's value: the local chroma/rainbow/breathing speed ({@code aCO}'s), not sent. */
  float speed() {
    return speed;
  }

  private String hexText() {
    return String.format(Locale.ROOT, "%06x", argb() & 0xFFFFFF).toUpperCase(Locale.US);
  }

  // Every size goes through UI Scale, as IR's do (audit 17 A5-L6).
  private float w() { return Gui.px(410); }
  private float h() { return Gui.px(MODES[mode].equals("STATIC") ? 330 : 365); }
  private float x() { return swatchX + swatchW + Gui.px(10); }
  private float y() { return swatchY - swatchH; }

  /** Leaves without {@code done}: the colour is dropped unsent (an in-game account switch). */
  void discard() {
    Widgets.Search.blur();
  }

  void close() {
    Widgets.Search.blur(); // EC.nQ: the hex field leaves with the picker
    RECENT.remove(argb()); // AY.Ck: the colour goes to the front of the recent list, 12 kept
    RECENT.addFirst(argb());
    while (RECENT.size() > 12) RECENT.removeLast();
    done.accept(this);
  }

  void draw(Gui3Screen screen, int mx, int my) {
    float x = x(), y = y(), w = w(), h = h(), u = Gui.px(1), p = 8 * u;
    screen.click(0, 0, Gui.width(), Gui.height(), () -> {
      if (System.currentTimeMillis() > opened + 100) close();
    });
    screen.click(x, y, w, h, () -> {});
    // the arrow at the swatch: a 10 px outline triangle, then an 8 px one in the fill
    float ay = swatchY + swatchH / 2;
    triangle(x, ay, 10 * u, Widgets.OUTLINE);
    triangle(x, ay, 8 * u, 0xE60F0F0F);
    Gui.round(x, y, w, h, Gui.px(5), 0xE60F0F0F);
    Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE);
    float ix = x + p, iy = y + p;
    // be_0: hue fill, the rectangle texture, then the 7 px ring at the picked point
    float sq = 200 * u;
    if (dragSquare && Mouse.isButtonDown(0)) {
      sat = Math.max(0, Math.min(1, (mx - ix) / sq));
      bright = Math.max(0, Math.min(1, 1 - (my - iy) / sq));
    } else dragSquare = false;
    Gui.round(ix, iy, sq, sq, 4 * u, 0xFF000000 | Color.HSBtoRGB(hue, 1, 1));
    Gui.texture("blc/textures/slideout/overlay/color-picker/main-color-rectangle.png", ix, iy, sq, sq, Widgets.WHITE);
    float px = ix + sat * sq, py = iy + (1 - bright) * sq;
    Gui.outline(px - 4 * u, py - 4 * u, 7 * u, 7 * u, 2 * u, 5 * u, Widgets.WHITE);
    screen.click(ix, iy, sq, sq, () -> dragSquare = true);
    // bh_0 hue: six vertical gradients red..red
    float hx = ix + sq + p, hy = iy; // color-picker-popup-color-slider: margin-left 8
    if (dragHue && Mouse.isButtonDown(0)) hue = Math.min(0.99f, Math.max(0, Math.min(1, (my - hy) / sq)));
    else dragHue = false;
    int[] stops = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
    float sw = 50 * u;
    for (int i = 0; i < 6; i++) gradient(hx, hy + sq / 6 * i, sw, sq / 6, stops[i], stops[i + 1]);
    handle(hx, hy + hue * sq, sw, u);
    screen.click(hx, hy, sw, sq, () -> dragHue = true);
    // bi_0 alpha: white to grey, handle at 1 - alpha
    float ax = hx + sw + p;
    if (dragAlpha && Mouse.isButtonDown(0)) alpha = 1 - Math.max(0, Math.min(1, (my - hy) / sq));
    else dragAlpha = false;
    gradient(ax, hy, sw, sq, 0xFFFFFFFF, 0xFF808080);
    handle(ax, hy + (1 - alpha) * sq, sw, u);
    screen.click(ax, hy, sw, sq, () -> dragAlpha = true);
    // presets: "S", divider, seven colours, "R", divider, the recent ones (19 px, margin 2)
    float cx = ax + sw + p, cy = hy;
    cy = presetLabel("S", cx, cy, u);
    for (int c : PRESETS) cy = preset(screen, c, cx, cy, u);
    cy = presetLabel("R", cx, cy, u);
    int n = 0;
    for (int c : RECENT) {
      if (n++ >= 7) break;
      cy = preset(screen, c, cx, cy, u);
    }
    // the effect block (260 x 100, margin-top 18): Effect + dropdown, Hex + input
    float ey = iy + sq + 18 * u, small = Gui.px(20), lw = 70 * u;
    Fonts.box(Fonts.Face.MENU, small, "Effect:", ix + p, ey, lw, 40 * u, 0, 0.5f, false, Widgets.WHITE);
    float dx = ix + p + lw, dw = 175 * u, dh = 40 * u; // effect-title: 70 x 40, margin-left 8, margin-bottom 8
    Gui.round(dx, ey, dw, dh, Gui.px(5), 0x800F0F0F);
    Gui.outline(dx, ey, dw, dh, 1, Gui.px(5), Widgets.OUTLINE);
    Fonts.box(Fonts.Face.MENU, Gui.px(16), MODE_NAMES[mode], dx + p, ey, dw - p * 3 - 14 * u, dh, 0, 0.5f, true, Widgets.WHITE);
    Popup.chevron(dx + dw - p - 14 * u, ey + (dh - 8 * u) / 2, 14 * u, 8 * u, modeOpen);
    screen.click(dx, ey, dw, dh, () -> modeOpen = !modeOpen);
    float hy2 = ey + dh + p;
    Fonts.box(Fonts.Face.MENU, small, "Hex:", ix + p, hy2, lw, dh, 0, 0.5f, false, Widgets.WHITE);
    if (!hex.focused()) hex.set(hexText()); // AZ.Cs: the field follows the colour
    hex.draw(dx, hy2, dw, dh, mx, my);
    screen.click(dx, hy2, dw, dh, () -> hex.click(dx, hy2, dw, dh, mx, my));
    // info: R / G / B / A
    int c = argb();
    float infoX = x + w - p - 100 * u, infoY = iy + sq + p, line = Fonts.lineHeight(Fonts.Face.MENU, small);
    String[] info = {"R: " + (c >> 16 & 255), "G: " + (c >> 8 & 255), "B: " + (c & 255), "A: " + (int) (alpha * 100) + "%"};
    for (int i = 0; i < 4; i++) Fonts.box(Fonts.Face.MENU, small, info[i], infoX, infoY + line * i, 100 * u, line, 0, 0, false, Widgets.WHITE);
    if (!MODES[mode].equals("STATIC")) {
      float sy = ey + 100 * u;
      Fonts.box(Fonts.Face.MENU, small, "Speed:", ix + p, sy, lw, 30 * u, 0, 0.5f, false, Widgets.WHITE);
      speedSlider.draw(null, screen, ix + p + lw + p - 8 * u, sy - 10 * u, dw + 16 * u, mx, my);
    }
    if (modeOpen) {
      screen.click(0, 0, Gui.width(), Gui.height(), () -> modeOpen = false);
      Gui.round(dx, ey + dh, dw, dh * MODES.length, Gui.px(5), 0xBA1F1F1F);
      Gui.outline(dx, ey + dh, dw, dh * MODES.length, 1, Gui.px(5), Widgets.OUTLINE);
      for (int i = 0; i < MODES.length; i++) {
        float oy = ey + dh * (i + 1);
        if (Gui.inside(mx, my, dx, oy, dw, dh)) Gui.rect(dx, oy, dw, dh, 0xC2202020);
        Fonts.box(Fonts.Face.MENU, Gui.px(18), MODE_NAMES[i], dx + p, oy, dw - p, dh, 0, 0.5f, false, Widgets.WHITE);
        int index = i;
        screen.click(dx, oy, dw, dh, () -> {
          mode = index;
          modeOpen = false;
        });
      }
    }
  }

  /** Hex typed: applied once it's six digits ({@code ba_0}). */
  void key(char ch, int key) {
    if (!hex.focused()) return;
    if (hex.key(ch, key) && hex.query().length() == 6) {
      try {
        setColor(Math.round(alpha * 255) << 24 | Integer.parseInt(hex.query(), 16));
      } catch (NumberFormatException bad) {
        // not hex yet
      }
    }
  }

  private float presetLabel(String s, float x, float y, float u) {
    Fonts.box(Fonts.Face.MENU, Gui.px(20), s, x + 2 * u, y + 2 * u, 20 * u, 20 * u, 0.5f, 0, false, Widgets.WHITE);
    Gui.rect(x + 2 * u, y + 26 * u, 20 * u, 1, Widgets.OUTLINE);
    return y + 29 * u;
  }

  private float preset(Gui3Screen screen, int argb, float x, float y, float u) {
    Gui.round(x + 2 * u, y + 2 * u, 19 * u, 19 * u, Gui.px(5), argb);
    screen.click(x + 2 * u, y + 2 * u, 19 * u, 19 * u, () -> {
      setColor(argb);
      mode = 2;
    });
    return y + 23 * u;
  }

  /** {@code bg_0}: the handle 2 px wider than the slider, 10 tall, a black shadow 4 px lower, then white r2 ({@code u} = 1 px). */
  private static void handle(float x, float y, float w, float u) {
    Gui.round(x - 2 * u, y - u, w + 4 * u, 10 * u, 4 * u, 0xFF000000);
    Gui.round(x - 2 * u, y - 5 * u, w + 4 * u, 10 * u, 2 * u, Widgets.WHITE);
  }

  private static void gradient(float x, float y, float w, float h, int top, int bottom) {
    net.minecraft.client.render.platform.GlStateManager.disableTexture();
    net.minecraft.client.render.platform.GlStateManager.blendFunc(770, 771);
    net.minecraft.client.render.platform.GlStateManager.shadeModel(7425);
    // raw per-vertex colours: GL_CURRENT_BIT saved and restored so GlStateManager's colour cache stays true (audit 8 L7)
    org.lwjgl.opengl.GL11.glPushAttrib(org.lwjgl.opengl.GL11.GL_CURRENT_BIT);
    org.lwjgl.opengl.GL11.glBegin(org.lwjgl.opengl.GL11.GL_QUADS);
    vertex(top, x, y);
    vertex(bottom, x, y + h);
    vertex(bottom, x + w, y + h);
    vertex(top, x + w, y);
    org.lwjgl.opengl.GL11.glEnd();
    org.lwjgl.opengl.GL11.glPopAttrib();
    net.minecraft.client.render.platform.GlStateManager.shadeModel(7424);
    net.minecraft.client.render.platform.GlStateManager.enableTexture();
  }

  private static void vertex(int c, float x, float y) {
    org.lwjgl.opengl.GL11.glColor4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
    org.lwjgl.opengl.GL11.glVertex2f(x, y);
  }

  private static void triangle(float x, float y, float s, int argb) {
    net.minecraft.client.render.platform.GlStateManager.disableTexture();
    Gui.color(argb);
    org.lwjgl.opengl.GL11.glBegin(org.lwjgl.opengl.GL11.GL_TRIANGLES);
    org.lwjgl.opengl.GL11.glVertex2f(x, y - s);
    org.lwjgl.opengl.GL11.glVertex2f(x - s, y);
    org.lwjgl.opengl.GL11.glVertex2f(x, y + s);
    org.lwjgl.opengl.GL11.glEnd();
    net.minecraft.client.render.platform.GlStateManager.enableTexture();
  }
}
