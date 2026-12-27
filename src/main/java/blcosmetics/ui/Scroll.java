package blcosmetics.ui;

import org.lwjgl.input.Keyboard;

/**
 * The gui3 vertical scroller {@code gl_1} (research/src/net/badlion/a/gl_1.java) with the theme's {@code newScrollbar}
 * ({@code jj_0}, IR.java:327; margins right 8, top 6, bottom 6 from {@code jj_0.java:44}, scaled; the bar itself is
 * 9 px and the thumb at least 32 px, unscaled, 4.5 px rounding). The track sits at {@code right - 8 - 9}, from
 * {@code top + 6} to {@code bottom - 6} (gl_1.java:43-60), and a scroll container keeps those 17 px out of its content
 * ({@link #reserve}). Input as gl_1: the wheel's raw delta goes into a pending offset (a reversal drops what's pending)
 * eased over 20 ms; a press anywhere on the track grabs the thumb, which then follows the cursor centred on it, also
 * eased over 20 ms (gl_1.java:149-198); Page Up/Down move 0.75 of the view over 50 ms (gl_1.java:110-125).
 */
public final class Scroll {
  public static final float BAR = 9.0f, MIN_THUMB = 32.0f, RADIUS = 4.5f;
  private float offset, pending;
  private float easeMs = 30;
  private long last = -1L;
  private boolean dragging;
  /** The last laid-out viewport and content height, for input between frames. */
  private float x, y, w, h, content;
  /** The box the track is placed in, and its margins (right, top, bottom; unscaled values). */
  private float bx, by, bw, bh;
  private final float marginRight, marginTop, marginBottom;

  /** The theme's {@code newScrollbar}: margins right 8, top 6, bottom 6. */
  public Scroll() {
    this(8, 6, 6);
  }

  /** A scroller whose track keeps these margins (scaled) inside its box. */
  public Scroll(float right, float top, float bottom) {
    marginRight = right;
    marginTop = top;
    marginBottom = bottom;
  }

  /** Width a scroll container keeps out of its content for the bar: the bar and its right margin. */
  public static float reserve() {
    return BAR + Gui.px(8);
  }

  public float offset() {
    return offset;
  }

  public void reset() {
    offset = pending = 0;
  }

  private float trackX() { return bx + bw - Gui.px(marginRight) - BAR; }
  private float trackY() { return by + Gui.px(marginTop); }
  private float trackH() { return bh - Gui.px(marginTop + marginBottom); }

  /** Places the track in another box than the viewport (call after {@link #update}). */
  public void trackBox(float x, float y, float w, float h) {
    bx = x;
    by = y;
    bw = w;
    bh = h;
  }

  /** {@code gl_1.c(bl, bl2, d2)} for the wheel: positive dWheel scrolls up, as LWJGL's. */
  public void wheel(double dWheel) {
    if (dWheel > 0 && pending > 0 || dWheel < 0 && pending < 0) pending = 0;
    pending -= (float) dWheel;
    easeMs = 20;
  }

  /** True when the last wheel/drag reached the end of the content ({@code gl_1.a.END}, the lazy grids' trigger). */
  public boolean atEnd() {
    return content > h && offset >= content - h - 0.5f;
  }

  /** {@code gl_1.af}: Page Up / Page Down; true when handled. */
  public boolean key(int key) {
    float dir = key == Keyboard.KEY_PRIOR ? -1 : key == Keyboard.KEY_NEXT ? 1 : 0;
    if (dir == 0 || content <= h) return false;
    pending = (int) (dir * 0.75f * h);
    easeMs = 50;
    return true;
  }

  /**
   * {@code gl_1.k(top, bottom)} once a frame for the viewport {@code (x, y, w, h)} and {@code content} pixels of content:
   * the thumb follows a held drag, then the offset approaches the pending one, clamped to {@code [0, content - h]}.
   */
  public void update(float x, float y, float w, float h, float content) {
    this.x = x;
    this.y = y;
    this.w = w;
    this.h = h;
    this.content = content;
    bx = x;
    by = y;
    bw = w;
    bh = h;
    if (content <= h) {
      offset = pending = 0;
      dragging = false;
      return;
    }
    if (dragging) {
      if (!org.lwjgl.input.Mouse.isButtonDown(0)) dragging = false;
      else {
        float f = (Gui.mouseY() - trackY()) / trackH() - (h / content) / 2.0f;
        pending = Math.max(0, Math.min(1, f)) * content - offset;
        easeMs = 20;
      }
    }
    long now = System.nanoTime();
    float dt = last == -1L ? 0 : (now - last) / 1.0e6f;
    last = now;
    float step = pending * Math.min(1.0f, dt / easeMs);
    offset += step;
    pending -= step;
    if (offset < 0) {
      offset = 0;
      pending = 0;
    } else if (offset > content - h) {
      offset = content - h;
      pending = 0;
    }
  }

  /** {@code gl_1.a(IR)}: the track ({@code #330F0F0F}), the thumb in {@code activeTabColor}, then the outline. */
  public void draw() {
    float tx = trackX(), ty = trackY(), th = trackH();
    Gui.round(tx, ty, BAR, th, RADIUS, Widgets.BG);
    if (content > h) {
      float thumb = Math.min(Math.max(th * th / content, MIN_THUMB), th);
      float y0 = Math.max(y, offset * (th - thumb) / (content - h) + ty);
      Gui.round(tx, y0, BAR, thumb, RADIUS, Widgets.ACTIVE);
    }
    Gui.outline(tx, ty, BAR, th, 1, RADIUS, Widgets.OUTLINE);
  }

  /** {@code gl_1.l}: a press on the track grabs the thumb; true when it did. */
  public boolean press(float mx, float my) {
    if (content <= h || !Gui.inside(mx, my, trackX(), trackY(), BAR, trackH())) return false;
    dragging = true;
    return true;
  }

  public boolean inside(float mx, float my) {
    return Gui.inside(mx, my, x, y, w, h);
  }

  public void release() {
    dragging = false;
  }
}
