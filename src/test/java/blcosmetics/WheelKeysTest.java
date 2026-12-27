package blcosmetics;

/**
 * {@link WheelKeys#key}: only a wheel key still at the other state's default moves (B=48, G=34 in LWJGL 2 codes).
 * {@link WheelKeys#plainKey}: only a single plain key moves, and null arrays don't throw.
 */
public final class WheelKeysTest {
  public static void main(String[] args) {
    int b = 48, g = 34, m = 50;
    check(WheelKeys.key(b, b, g, true, false), g, "first start with the Lunar mod: B moves to G");
    check(WheelKeys.key(m, b, g, true, false), m, "a key the user chose stays");
    check(WheelKeys.key(b, b, g, true, true), b, "B chosen again next to the Lunar mod stays");
    check(WheelKeys.key(g, b, g, false, true), b, "the Lunar mod removed: G goes back to B");
    check(WheelKeys.key(m, b, g, false, true), m, "the Lunar mod removed: a chosen key stays");
    check(WheelKeys.key(g, b, g, false, false), g, "without the Lunar mod a chosen G stays");
    check(WheelKeys.plainKey(new int[] {b}, null, 0), b, "no mouse array (null): still a plain key");
    check(WheelKeys.plainKey(null, null, 0), -1, "no key array (null)");
    check(WheelKeys.plainKey(new int[] {b}, new int[0], 0), b, "an empty mouse array");
    check(WheelKeys.plainKey(new int[] {b}, new int[] {0}, 0), -1, "a mouse button too");
    check(WheelKeys.plainKey(new int[] {b, g}, null, 0), -1, "two keys");
    check(WheelKeys.plainKey(new int[] {b}, null, 1), -1, "a modifier");
    System.out.println("WheelKeysTest ok");
  }

  private static void check(int got, int want, String what) {
    if (got != want) throw new AssertionError(what + ": got " + got + ", want " + want);
  }
}
