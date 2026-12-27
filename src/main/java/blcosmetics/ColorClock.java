package blcosmetics;

/**
 * The account-wide colour-mode clock, {@code clientcommon/util/o} ({@code db.eW()}): seconds of frames, advanced once per
 * frame from {@code Wrapper.frameTick} with {@code System.nanoTime}; RAINBOW and CHROMA items take their hue from it
 * ({@code ea}), BREATHING its alpha ({@code eb}).
 */
public final class ColorClock {
  private ColorClock() {}

  private static long last = -1L;
  private static double seconds;

  /** {@code o.tick()}: once per frame. */
  public static void frameTick(long nanos) {
    if (last == -1L) {
      last = nanos;
      return;
    }
    seconds += (double) (nanos - last) / 1.0E9;
    last = nanos;
  }

  /** {@code o.ea(speed)}: the hue, {@code seconds * speed} mod 1. */
  public static float hue(float speed) {
    return (float) (seconds * (double) speed % 1.0);
  }

  /** {@code o.eb(speed)}: the breathing level, 1 - (triangle wave)³. */
  public static float breath(float speed) {
    double d = seconds * (double) speed;
    float f = (float) ((d %= 2.0) <= 1.0 ? d : 2.0 - d);
    f *= f * f;
    return 1.0f - f;
  }
}
