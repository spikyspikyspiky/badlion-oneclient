package blcosmetics.render;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Live check (off unless {@code -Dblcosmetics.argentumCheck=true}), sampled in the cape layer before the cosmetics draw:
 * whether Argentum's entity instancing has a capture open, and (stage 23, Argentum 1.3+) whether that capture's
 * modelview is deferred at that moment, i.e. GL doesn't hold GlStateManager's matrix ({@link DeferredModelview}).
 * Argentum before 1.3 had a {@code suppressFixedFunction} flag instead (audit A3-M4); it is counted when present.
 * Counts are read with the parity probe; nothing is changed.
 */
public final class ArgentumCheck {
  private ArgentumCheck() {}

  public static final boolean ENABLED = Boolean.getBoolean("blcosmetics.argentumCheck");
  private static Method current, view, defers;
  private static Field suppress;
  private static boolean resolved;
  /** Samples: no capture open; a capture open (of which: suppressing, or with its modelview still deferred). */
  public static volatile long none, open, suppressing, deferring;

  /** Called from the cape layer before the cosmetics draw. */
  public static void sample() {
    if (!ENABLED) return;
    try {
      if (!resolved) {
        resolved = true;
        Class<?> c = Class.forName("dev.rdh.argentum.impl.render.entity.instancing.EntityCapture");
        current = c.getMethod("current");
        try {
          suppress = c.getDeclaredField("suppressFixedFunction");
          suppress.setAccessible(true);
        } catch (NoSuchFieldException e) {
          suppress = null; // 1.3+: the modelview deferral instead
        }
        try {
          view = Class.forName("dev.rdh.argentum.impl.render.matrix.ModelViewDeferral").getMethod("current");
          defers = view.getReturnType().getMethod("defers");
        } catch (ReflectiveOperationException e) {
          view = null; // before 1.3
        }
      }
      if (current == null) return;
      Object capture = current.invoke(null);
      if (capture == null) {
        none++;
        return;
      }
      open++;
      if (suppress != null && suppress.getBoolean(capture)) suppressing++;
      Object v = view == null ? null : view.invoke(null);
      if (v != null && (boolean) defers.invoke(v)) deferring++;
    } catch (ReflectiveOperationException | RuntimeException e) {
      current = null; // Argentum absent or changed: stop sampling
    }
  }

  public static String report() {
    return "argentum capture: none=" + none + " open=" + open + " suppressing=" + suppressing + " deferring=" + deferring
        + (view == null ? "" : " (1.3+ modelview deferral)") + (current == null && resolved ? " (Argentum not found)" : "");
  }
}
