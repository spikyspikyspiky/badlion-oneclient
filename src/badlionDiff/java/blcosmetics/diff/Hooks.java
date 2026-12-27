package blcosmetics.diff;

import java.util.Random;
import java.util.function.*;

/**
 * Where {@link Redirect} sends Badlion's rewritten calls. Shared with Badlion's class loader, so its values are the
 * scenario's: one scripted clock for both sides, and one seeded random stream that both Badlion's unseeded draws and
 * the mod's random seam ({@code blcosmetics.render.particle.Rand} in the comparisons that use it) read in call order.
 */
public final class Hooks {
  private Hooks() {}

  /** The scripted wall clock both sides read (ms). */
  public static long millis = 1_000_000;

  public static long millis() { return millis; }

  public static long nanos() { return millis * 1_000_000L; }

  /** The shared random stream; {@link #reseed} before each scenario. */
  public static Random stream = new Random(1);

  public static void reseed(long seed) { stream = new Random(seed); }

  public static double random() { return stream.nextDouble(); }

  public static float nextFloat(Random ignored) { return stream.nextFloat(); }

  public static double nextDouble(Random ignored) { return stream.nextDouble(); }

  public static int nextInt(Random ignored, int bound) { return stream.nextInt(bound); }

  public static int nextInt(Random ignored) { return stream.nextInt(); }

  public static boolean nextBoolean(Random ignored) { return stream.nextBoolean(); }

  public static double nextGaussian(Random ignored) { return stream.nextGaussian(); }

  public static int nextInt(Random ignored, int origin, int bound) { return origin + stream.nextInt(bound - origin); }

  public static double nextDouble(Random ignored, double origin, double bound) { return origin + stream.nextDouble() * (bound - origin); }

  public static float nextFloat(Random ignored, float origin, float bound) { return origin + stream.nextFloat() * (bound - origin); }

  /** A redirected check whose answer is "no". */
  public static boolean no(Object receiver, Object a, Object b, boolean c) { return false; }

  /** A redirected static call whose answer is "none" (null). */
  public static Object none() { return null; }

  /** A redirected call whose answer is "none" (null). */
  public static Object nothing(Object receiver) { return null; }

  public static String blTextureRegister(Object registry, String key, String path, boolean linear, boolean mipmap, boolean icon) {
    return (String) answer("blTextureRegister", registry, key, path);
  }

  public static String blTextureRegisterIcon(Object registry, String key, String path) {
    return (String) answer("blTextureRegister", registry, key, path);
  }

  /** Per-comparison overrides of redirected client calls, by hook name (see {@link Redirect#CALLS}). */
  public static final java.util.Map<String, Function<Object[], Object>> overrides = new java.util.HashMap<>();

  /** A redirected call that a comparison answers ({@link #overrides}); the call's arguments, receiver first. */
  public static Object answer(String hook, Object... args) {
    Function<Object[], Object> f = overrides.get(hook);
    if (f == null) throw new IllegalStateException("badlionDiff: no answer for redirected call " + hook);
    return f.apply(args);
  }
}
