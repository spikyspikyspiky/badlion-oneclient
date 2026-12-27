package blcosmetics.ui;

import org.lwjgl.input.Keyboard;

/**
 * gui3 controls drawn in display pixels: the button base ({@code ay_0}: background lerps to its hover colour with
 * {@code aNE(10/s)}), the toggle switch ({@code aw_0}), the search field ({@code EN}/{@code EC}) and tab buttons
 * ({@code IH} with {@code tab-active}). Theme values from {@code IR.h}/{@code JA.h}.
 */
public final class Widgets {
  private Widgets() {}

  public static final int OUTLINE = 0x33FFFFFF, BUTTON = 0x330F0F0F, BUTTON_HOVER = 0x33FFFFFF, WHITE = 0xFFFFFFFF;
  public static final int ACTIVE = 0xFF1DC3FF, ACTIVE_HOVER = 0xFF30C8FF, SECONDARY = 0x80FFFFFF;
  public static final int BG = 0x330F0F0F, BG_LIGHT = 0xB22E2E2E, BG_MEDIUM = 0xBA1F1F1F, BG_DARK = 0xC2202020, BG_SUPER_DARK = 0xCA101010;
  public static final int PREMIUM = 0xFFF4B12A, PREMIUM_HOVER = 0xFFFFC14D;

  /** A gui3 button's hover state ({@code ay_0}): the fill lerps from base to hover at 10/s. */
  public static final class Hover {
    final Tween t = new Tween(0, 10);

    public float update(boolean over) {
      t.target(over ? 1 : 0);
      return t.update();
    }
  }

  /** A normal button: base/hover fill, 5 px rounding, 1 px outline, label centred in {@code size} px. */
  public static boolean button(float x, float y, float w, float h, String label, float size, Hover hover, int mx, int my,
                               int base, int over, int text) {
    boolean in = Gui.inside(mx, my, x, y, w, h);
    Gui.round(x, y, w, h, Gui.px(5), Gui.lerp(base, over, hover.update(in)));
    Gui.outline(x, y, w, h, 1, Gui.px(5), OUTLINE);
    if (label != null) Fonts.box(Fonts.Face.MENU, size, label, x, y, w, h, 0.5f, 0.5f, true, text);
    return in;
  }

  /** A button with an icon and a label ({@code AI}): icon at the left, label after it, both v-centred. */
  public static boolean iconButton(float x, float y, float w, float h, String icon, String label, Hover hover, int mx, int my) {
    boolean in = Gui.inside(mx, my, x, y, w, h);
    Gui.round(x, y, w, h, Gui.px(5), Gui.lerp(BUTTON, BUTTON_HOVER, hover.update(in)));
    Gui.outline(x, y, w, h, 1, Gui.px(5), OUTLINE);
    float is = Gui.px(20), size = Gui.px(18);
    float tw = Fonts.width(Fonts.Face.MENU, size, label), total = is + Gui.px(8) + tw;
    float ix = x + (w - total) / 2;
    Gui.textureFit(icon, ix, y + (h - is) / 2, is, is, WHITE); // AC's icon: ae_0 BOTH, aspect kept (live: the cart starts 5 px in)
    Fonts.box(Fonts.Face.MENU, size, label, ix + is + Gui.px(8), y, tw + 1, h, 0, 0.5f, false, WHITE);
    return in;
  }

  /** The toggle switch {@code aw_0} (aw_0.java:52-101). */
  public static final class Toggle {
    final Tween knob, ring = new Tween(0, 10);
    /** {@code az_0} forced toggles: green when on, red when off. */
    private static final int FORCED_ON = 0xFF60DC60, FORCED_OFF = 0xFFDC4040;
    private static final int OFF = 0xFF484A4D, RING = 0x80FFFFFF;

    public Toggle(boolean on) {
      knob = new Tween(on ? 1 : 0, 15);
    }

    public void set(boolean on) {
      knob.target(on ? 1 : 0);
    }

    public void draw(float x, float y, float w, float h, boolean forced, boolean on, int mx, int my) {
      float f2 = (int) (h / 7.0f);
      float t = knob.update();
      ring.target(Gui.inside(mx, my, x, y, w, h) ? 1 : 0);
      float r = ring.update();
      int track = forced ? (on ? FORCED_ON : FORCED_OFF) : Gui.lerp(OFF, ACTIVE, t);
      Gui.round(x, y, w, h, h / 2.0f, track);
      float kx = x + f2 + Math.round((w - h) * t), ks = h - f2 * 2.0f;
      Gui.round(kx, y + f2, ks, ks, ks / 2.0f, WHITE);
      int a = track >>> 24;
      Gui.texture("blc/textures/menu/new_toggle_disabled.png", kx, y + f2, ks, ks, (Math.round(a * (1 - t)) << 24) | track & 0xFFFFFF);
      Gui.texture("blc/textures/menu/new_toggle_enabled.png", kx, y + f2, ks, ks, (Math.round(a * t) << 24) | track & 0xFFFFFF);
      Gui.outline(x, y, w, h, 2, h / 2.0f, Gui.lerp(RING & 0xFFFFFF, RING, r));
    }
  }

  /**
   * The search field ({@code EN} + {@code EC}, research/src/net/badlion/a/EC.java): r4 fill, normal outline,
   * "Search..." placeholder, Roboto Light 22. Editing as EC: a caret with Left/Right/Home/End, Shift for a selection,
   * Backspace/Delete, Ctrl/Cmd + A/C/X/V, and {@code §} rejected (EC.java:295-345, 687-846). The text is clipped to the
   * field and scrolls to keep the caret in view.
   */
  public static final class Search {
    private final StringBuilder text = new StringBuilder();
    private boolean focused;
    /** The one field with focus: a click anywhere takes it away first ({@link #blur}), as every {@code EC} loses focus. */
    private static Search current;
    private int caret, anchor;
    private float scrollX;
    private final String placeholder;
    private final int maxLength;

    public Search() {
      this("Search...", Integer.MAX_VALUE, "");
    }

    /** A field with its own placeholder, length limit ({@code EC.bg/bk}) and starting text. */
    public Search(String placeholder, int maxLength, String value) {
      this.placeholder = placeholder;
      this.maxLength = maxLength;
      if (value != null) text.append(value);
      caret = anchor = text.length();
    }

    /** The text; the same String while it is unchanged (menus ask every frame). */
    public String query() {
      String q = query;
      if (q == null || !q.contentEquals(text)) query = q = text.toString();
      return q;
    }

    private String query;

    public void draw(float x, float y, float w, float h, int mx, int my) {
      Gui.round(x, y, w, h, Gui.px(4), BG);
      Gui.outline(x, y, w, h, 1, Gui.px(5), OUTLINE);
      float size = Gui.px(22), pad = Gui.px(8), tx = x + pad, tw = w - pad * 2;
      Fonts.Face face = Fonts.Face.ROBOTO_LIGHT;
      if (text.length() == 0 && !focused) {
        Fonts.box(face, size, placeholder, tx, y, tw, h, 0, 0.5f, false, SECONDARY);
        return;
      }
      String s = text.toString();
      float caretX = Fonts.width(face, size, s.substring(0, caret));
      if (caretX - scrollX > tw) scrollX = caretX - tw;
      if (caretX - scrollX < 0) scrollX = caretX;
      scrollX = Math.max(0, Math.min(scrollX, Math.max(0, Fonts.width(face, size, s) - tw + 1)));
      Gui.pushClip(tx, y, tw + 1, h);
      if (caret != anchor) {
        int a = Math.min(caret, anchor), b = Math.max(caret, anchor);
        float sx = tx - scrollX + Fonts.width(face, size, s.substring(0, a)), ex = tx - scrollX + Fonts.width(face, size, s.substring(0, b));
        Gui.rect(sx, y + h * 0.2f, ex - sx, h * 0.6f, 0x801DC3FF);
      }
      Fonts.box(face, size, s, tx - scrollX, y, Fonts.width(face, size, s) + 1, h, 0, 0.5f, false, WHITE);
      if (focused && (System.currentTimeMillis() / 500) % 2 == 0)
        Gui.rect(tx - scrollX + caretX, y + h * 0.25f, Math.max(1, Gui.px(1)), h * 0.5f, WHITE);
      Gui.popClip();
    }

    public void click(float x, float y, float w, float h, int mx, int my) {
      focus(Gui.inside(mx, my, x, y, w, h));
      if (focused) caret = anchor = text.length();
    }

    public boolean focused() {
      return focused;
    }

    /**
     * {@code EC.a(boolean)} (EC.java:620-650): focus also sets Badlion's "a text field has focus" flag
     * ({@code yq_1.bc}, {@link ItemBinds#textFocused}), and losing it clears the flag (EC.java:515-535).
     */
    private void focus(boolean on) {
      if (on) {
        if (current != null && current != this) current.focused = false;
        current = this;
        focused = true;
        ItemBinds.textFocused = true;
      } else if (focused) {
        focused = false;
        if (current == this) current = null;
        ItemBinds.textFocused = false;
      }
    }

    /**
     * Takes focus from whichever field has it: a left press in a menu before its click handlers run (EC's
     * LOSE_FOCUS, so two fields are never focused together), and a popup or picker closing ({@code EC.nQ}).
     */
    public static void blur() {
      if (current != null) current.focus(false);
    }

    /** True when the text changed. */
    public boolean key(char c, int key) {
      if (!focused) return false;
      boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
      boolean ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
          || Keyboard.isKeyDown(Keyboard.KEY_LMETA) || Keyboard.isKeyDown(Keyboard.KEY_RMETA);
      int a = Math.min(caret, anchor), b = Math.max(caret, anchor);
      if (ctrl && key == Keyboard.KEY_A) {
        anchor = 0;
        caret = text.length();
        return false;
      }
      if (ctrl && key == Keyboard.KEY_C) {
        if (a < b) net.minecraft.client.gui.screen.Screen.setClipboard(text.substring(a, b));
        return false;
      }
      if (ctrl && key == Keyboard.KEY_X) {
        if (a == b) return false;
        net.minecraft.client.gui.screen.Screen.setClipboard(text.substring(a, b));
        replace(a, b, "");
        return true;
      }
      if (ctrl && key == Keyboard.KEY_V) {
        replace(a, b, filter(net.minecraft.client.gui.screen.Screen.getClipboard()));
        return true;
      }
      if (key == Keyboard.KEY_BACK) {
        if (a == b && a > 0) a = text.offsetByCodePoints(a, -1);
        if (a == b) return false;
        replace(a, b, "");
        return true;
      }
      if (key == Keyboard.KEY_DELETE) {
        if (a == b && b < text.length()) b = text.offsetByCodePoints(b, 1);
        if (a == b) return false;
        replace(a, b, "");
        return true;
      }
      if (key == Keyboard.KEY_LEFT) {
        move(caret > 0 ? text.offsetByCodePoints(caret, -1) : 0, shift);
        return false;
      }
      if (key == Keyboard.KEY_RIGHT) {
        move(caret < text.length() ? text.offsetByCodePoints(caret, 1) : caret, shift);
        return false;
      }
      if (key == Keyboard.KEY_HOME) {
        move(0, shift);
        return false;
      }
      if (key == Keyboard.KEY_END) {
        move(text.length(), shift);
        return false;
      }
      if (ctrl) return false;
      String typed = filter(String.valueOf(c));
      if (typed.isEmpty()) return false;
      replace(a, b, typed);
      return true;
    }

    private void move(int to, boolean select) {
      caret = to;
      if (!select) anchor = to;
    }

    private void replace(int a, int b, String with) {
      int room = maxLength - (text.length() - (b - a));
      if (with.length() > room) with = with.substring(0, Math.max(0, room));
      text.replace(a, b, with);
      caret = anchor = a + with.length();
    }

    /** EC's filter: printable characters only, never {@code §}. */
    private static String filter(String s) {
      if (s == null) return "";
      StringBuilder out = new StringBuilder();
      s.codePoints().filter(cp -> cp >= 32 && cp != 127 && cp != 0xA7).forEach(out::appendCodePoint);
      return out.toString();
    }

    /** Replaces the text (no change event). */
    public void set(String s) {
      if (s.contentEquals(text)) return;
      text.setLength(0);
      text.append(s);
      caret = anchor = text.length();
    }

    public void clear() {
      text.setLength(0);
      caret = anchor = 0;
      scrollX = 0;
    }
  }
}
