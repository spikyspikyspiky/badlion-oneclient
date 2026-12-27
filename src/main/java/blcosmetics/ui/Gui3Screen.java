package blcosmetics.ui;

import blcosmetics.BadlionConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Base for Badlion's gui3 menus shown as a Minecraft screen ({@code yq_1}'s menu stack): draws in display pixels
 * ({@link Gui}) with the mouse in display pixels as {@code ave} passes it ({@code Mouse.getX(), displayHeight -
 * Mouse.getY()}, ave.java:1719-1720), the int wheel delta ({@code Vp()}, ave.java:1723), and the open animation
 * {@code yx_1(CENTER, ms)}: a clip rectangle that grows from the centre of the menu's box over {@code ms / Menu
 * Animation Speed} ({@code yx_1.r}, yx_1.java:30-55; {@code yw_1.getDuration}), off when Menu Animations is off. The
 * content is drawn at full size; only the clip changes.
 *
 * <p>Input goes to what was drawn: while drawing, a screen records its clickable boxes ({@link #click}) and scroll
 * containers ({@link #scrollArea}), each cut to the clip in force, and presses and wheel events go to the topmost one
 * under the mouse, as gui3 routes them to the hovered element. Tooltips are {@code IJ}'s: shown after more than 5 ticks
 * of hover, hidden when the mouse moves over 10 px away, anchored to their element ({@link #tooltip}). ESC and the exit
 * buttons close every open menu with {@code close(true)} ({@code yq_1.d(true, true)}, yq_1.java:371-384, 747-758) and
 * return to the screen the menu was opened from. Badlion's menus don't pause the game.
 */
public abstract class Gui3Screen extends Screen {
  private final long openMs;
  private long opened = -1L;
  private final Screen parent;

  /** A clickable box (already cut to its clip). */
  private record Region(float x, float y, float w, float h, Runnable action) {}

  private record ScrollRegion(float x, float y, float w, float h, Scroll scroll) {}

  private List<Region> regions = new ArrayList<>(), drawing = new ArrayList<>();
  private List<ScrollRegion> scrolls = new ArrayList<>(), drawingScrolls = new ArrayList<>();

  protected Gui3Screen(long openMs) {
    this.openMs = openMs;
    this.parent = Minecraft.getInstance().screen instanceof Gui3Screen ? null : Minecraft.getInstance().screen;
  }

  @Override
  public void init() {
    if (opened == -1L) opened = System.currentTimeMillis();
    Keyboard.enableRepeatEvents(true);
  }

  @Override
  public void removed() {
    Keyboard.enableRepeatEvents(false);
  }

  @Override
  public boolean shouldPauseGame() {
    return false;
  }

  /** The open animation's progress, 0..1 ({@code yw_1.Ar}). */
  protected float openProgress() {
    long duration = BadlionConfig.menuAnimations ? (long) (openMs / Math.max(0.2, BadlionConfig.menuAnimationSpeed)) : 0;
    if (duration <= 0) return 1.0f;
    return Math.max(0.0f, Math.min(1.0f, (System.currentTimeMillis() - opened) / (float) duration));
  }

  /** The box the open animation reveals: the menu's root element. */
  protected float[] animationBox() {
    return new float[] {0, 0, Gui.width(), Gui.height()};
  }

  @Override
  public void render(int mx, int my, float partial) {
    blcosmetics.render.GlGuard.enter(); // stage 20: the menus and their previews in the GL state guard
    Gui.begin();
    try {
      float t = openProgress();
      boolean clip = t < 1.0f;
      if (clip) { // yx_1 CENTER: f(x + w/2 (1-t), y + h/2 (1-t), x + w - w/2 (1-t), y + h - h/2 (1-t))
        float[] b = animationBox();
        float ix = b[2] / 2 * (1 - t), iy = b[3] / 2 * (1 - t);
        Gui.pushClip(b[0] + ix, b[1] + iy, b[2] - ix * 2, b[3] - iy * 2);
      }
      drawing.clear();
      drawingScrolls.clear();
      draw(Gui.mouseX(), Gui.mouseY(), partial);
      if (clip) Gui.popClip();
      List<Region> r = regions;
      regions = drawing;
      drawing = r;
      List<ScrollRegion> s = scrolls;
      scrolls = drawingScrolls;
      drawingScrolls = s;
      Gui.popAllClips(); // gui3 tooltips draw over the whole screen, outside any scroll clip
      Tooltip.draw();
      Toasts.draw();
    } finally {
      Gui.end();
      blcosmetics.render.GlGuard.exit();
      blcosmetics.render.particle.Emitters.menusDrawn(); // yq_1: aCY.hg(false) once the menus have drawn
    }
  }

  /** Draws the menu; coordinates and mouse are display pixels. */
  protected abstract void draw(int mx, int my, float partial);

  /** Records a clickable box for this frame, cut to the current clip; later boxes are on top. */
  protected final void click(float x, float y, float w, float h, Runnable action) {
    float[] c = clipped;
    if (Gui.clip(x, y, w, h, c)) drawing.add(new Region(c[0], c[1], c[2], c[3], action));
  }

  /** Records a scroll container for this frame: the wheel goes to the topmost one under the mouse. */
  protected final void scrollArea(float x, float y, float w, float h, Scroll scroll) {
    float[] c = clipped;
    if (Gui.clip(x, y, w, h, c)) drawingScrolls.add(new ScrollRegion(c[0], c[1], c[2], c[3], scroll));
  }

  /** Scratch for the two above (render thread). */
  private final float[] clipped = new float[4];

  /** Forgets the boxes recorded so far this frame (a popup drawn over the page takes every click). */
  protected final void clearClicks() {
    drawing.clear();
    drawingScrolls.clear();
  }

  /** {@code IJ} with {@code DOWN} (above the element, centred) for the element {@code (x, y, w, h)}. */
  protected static void tooltip(String text, float x, float y, float w, float h, int mx, int my) {
    if (Gui.inside(mx, my, x, y, w, h) && Gui.visible(x, y, w, h)) Tooltip.hover(text, x, y, w, h);
  }

  @Override
  public void tick() {
    Tooltip.tick();
  }

  @Override
  public void handleMouse() {
    int x = Gui.mouseX(), y = Gui.mouseY();
    int button = Mouse.getEventButton();
    if (button >= 0) {
      if (Mouse.getEventButtonState()) press(x, y, button);
      else release(x, y, button);
    }
    int wheel = Mouse.getEventDWheel();
    if (wheel != 0) scroll(x, y, wheel);
  }

  /** A press: the topmost recorded box under the mouse, for the left button. */
  protected void press(int x, int y, int button) {
    if (button != 0) return;
    for (int i = regions.size() - 1; i >= 0; i--) {
      Region r = regions.get(i);
      if (Gui.inside(x, y, r.x, r.y, r.w, r.h)) {
        r.action.run();
        return;
      }
    }
  }

  protected void release(int x, int y, int button) {
    for (ScrollRegion s : scrolls) s.scroll.release();
  }

  /** The wheel: the topmost scroll container under the mouse. */
  protected void scroll(int x, int y, double amount) {
    for (int i = scrolls.size() - 1; i >= 0; i--) {
      ScrollRegion s = scrolls.get(i);
      if (Gui.inside(x, y, s.x, s.y, s.w, s.h)) {
        s.scroll.wheel(amount);
        return;
      }
    }
  }

  /** The scroll container under the mouse, or null. */
  protected Scroll hoveredScroll() {
    int x = Gui.mouseX(), y = Gui.mouseY();
    for (int i = scrolls.size() - 1; i >= 0; i--) {
      ScrollRegion s = scrolls.get(i);
      if (Gui.inside(x, y, s.x, s.y, s.w, s.h)) return s.scroll;
    }
    return null;
  }

  @Override
  protected void keyPressed(char c, int key) {
    if (key == Keyboard.KEY_ESCAPE) {
      close();
      return;
    }
    Scroll s = hoveredScroll();
    if (s != null && s.key(key)) return;
    key(c, key);
  }

  protected void key(char c, int key) {}

  /** {@code close(true)} on the menu (and any popup over it), back to the screen it was opened from. */
  public void close() {
    minecraft.openScreen(parent);
  }
}
