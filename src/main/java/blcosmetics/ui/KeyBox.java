package blcosmetics.ui;

/**
 * The keybind box {@code fe_0} with style {@code keybind} (IR.java:419): {@code backgroundDarkColor}, hover
 * {@code normalButtonHoverColor}, the 1 px normal outline, 5 px rounding, the key name centred.
 */
final class KeyBox {
  private KeyBox() {}

  static void draw(float x, float y, float size, String key) {
    Gui.round(x, y, size, size, Gui.px(5), CosmeticWheelScreen.BG_DARK);
    Gui.outline(x, y, size, size, 1, Gui.px(5), CosmeticWheelScreen.OUTLINE);
    keyText(key, x, y, size, size, Gui.px(16));
  }

  /**
   * {@code fe_0.a(IR)}'s key text (fe_0.java:181-217): cut to the box's width - 2 and centred by its width in Open Sans
   * Bold, but drawn in the style's font, so text narrower in that font sits left of centre (the Emotes menu's "NONE").
   */
  static void keyText(String key, float x, float y, float w, float h, float size) {
    String s = Fonts.truncate(Fonts.Face.OPEN_SANS_BOLD, size, key, w - 2);
    float tx = x + (w - Fonts.width(Fonts.Face.OPEN_SANS_BOLD, size, s)) * 0.5f;
    Fonts.box(Fonts.Face.MENU, size, s, tx, y, w, h, 0.0f, 0.5f, false, CosmeticWheelScreen.WHITE);
  }
}
