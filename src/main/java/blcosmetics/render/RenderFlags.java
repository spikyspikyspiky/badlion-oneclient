package blcosmetics.render;

import blcosmetics.BadlionConfig;

/**
 * Switches for the stage 19 GPU paths, each revertible on its own. A path runs only when its flag and the "GPU Rendering"
 * setting ({@link BadlionConfig#gpuRendering}) are on, and its program linked here; otherwise the CPU path draws.
 * Defaults come from system properties ({@code -Dblcosmetics.<flag>=false}); the perf harness flips them at run time
 * through {@link #set} to measure one path against its CPU path in the same game. Render thread.
 */
public final class RenderFlags {
  private RenderFlags() {}

  /** World particles billboarded by a vertex shader from per-particle data (exact up to float rounding). */
  public static boolean gpuParticles = flag("gpuParticles");
  /** MD5 models skinned by a vertex shader, drawn together once per frame after the entity pass. */
  public static boolean gpuMd5 = flag("gpuMd5");
  /**
   * Stage 21 harness switch (off by default): every MD5 record's mirrored modelview is checked against GL, not one a
   * pass ({@link Modelview#check}; counters from {@link Modelview#stats}).
   */
  public static boolean checkModelview = "true".equals(System.getProperty("blcosmetics.checkModelview"));

  private static boolean flag(String name) {
    return !"false".equals(System.getProperty("blcosmetics." + name));
  }

  /** Whether GPU paths may run at all: the setting, read each frame. */
  public static boolean gpu() {
    return BadlionConfig.gpuRendering;
  }

  /** Harness hook: one flag by name ({@code set gpuParticles false}); returns the flags after. */
  static String set(String name, String value) {
    boolean on = Boolean.parseBoolean(value);
    switch (name) {
      case "gpuParticles" -> gpuParticles = on;
      case "gpuMd5" -> gpuMd5 = on;
      case "checkModelview" -> checkModelview = on;
      default -> throw new IllegalArgumentException("no flag " + name);
    }
    return "gpuParticles=" + gpuParticles + " gpuMd5=" + gpuMd5 + " checkModelview=" + checkModelview;
  }
}
