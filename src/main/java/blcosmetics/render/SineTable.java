package blcosmetics.render;

/**
 * Badlion's own sine table, {@code XH.sin/cos(double)} (decoded {@code net/badlion/a/XH}): 65536 doubles,
 * {@code sin(n * 2pi / 65536)}, indexed in double precision. Vanilla's {@code MathHelper} table is float and indexed in
 * float, so the two pick neighbouring entries now and then; Badlion code that calls {@code XH} is ported with this.
 */
public final class SineTable {
  private SineTable() {}

  public static double sin(double a) {
    return Math.sin((double) ((int) (a * 10430.3779296875) & 0xFFFF) * Math.PI * 2.0 / 65536.0);
  }

  public static double cos(double a) {
    return Math.sin((double) ((int) (a * 10430.3779296875 + 16384.0) & 0xFFFF) * Math.PI * 2.0 / 65536.0);
  }
}
