package blcosmetics.render;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Stage 21: the modelview matrix kept on the CPU during the world's entity pass, so the draws that need it later take it
 * without a glGet per player (each glGet stalls NVIDIA's threaded driver). Its readers: the GPU MD5 path's deferred
 * records ({@code Md5Gpu.record}), the emote skin shader ({@code SkinShader.captureMatrices}) and the emote layers' bone
 * matrices ({@code EmoteLayers.matrix}).
 *
 * <p>{@link #begin} reads GL's modelview (the camera transform) and matrix mode once as the pass starts. Until {@link #end}, every
 * modelview call through GlStateManager (push, pop, loadIdentity, translate, rotate, scale, multMatrix: the
 * {@code GlStateManagerMixin} hooks) is applied here as well, each product rounded to float as GL stores it. Vanilla's
 * entity rendering (the dispatcher, LivingEntityRenderer, ModelPart) and every path of this mod change the modelview
 * only through GlStateManager, so the top of this stack is GL's matrix to float rounding: the entity's translation,
 * rotations, scale, the model parts' transforms, sneaking, riding, emote bones and partial ticks are all applied here as
 * the game makes them.
 *
 * <p>A mod that changes the modelview with raw GL11 calls inside the pass would break that. {@link #check} catches it: one
 * MD5 record a pass (a different one each frame) is read back from GL and compared. On a mismatch the mirror is off for
 * the session (every reader reads GL again, as in stage 20) and the mismatch is logged once.
 *
 * <p>Render thread only; the hooks return at once outside the pass and when the mod is switched off.
 */
public final class Modelview {
  private Modelview() {}

  private static float[] stack = new float[16 * 32];
  /** Offset of the top matrix in {@link #stack}; 0 holds the matrix read at {@link #begin}. */
  private static int top;
  /** Inside the pass, never popped below its start, and never caught out by {@link #check}. */
  private static boolean live;
  /** Cleared for the session by a failed {@link #check}. */
  private static boolean trusted = true;
  private static boolean projectionRead;
  private static final float[] PROJECTION = new float[16], READ = new float[16];
  private static final FloatBuffer BUF = BufferUtils.createFloatBuffer(16);
  /** Products in double before the float store (no allocation per call). */
  private static final double[] ROT = new double[9], OUT = new double[16];
  /** Relative tolerance of {@link #check}, per column: float rounding over a pass's chain stays far below it. */
  public static final double TOLERANCE = 1e-4;
  /** Checks made, mismatches, the largest column-relative difference seen, and chroma colour checks (harness counters). */
  private static long checks, mismatches, colorChecks, colorMismatches;
  private static double worst;

  /**
   * The entity pass starts: two reads, GL's modelview and its matrix mode (none once {@link #check} has failed). The mode
   * goes to {@link GlMirror#matrixMode}, which the hooks follow: another mod may have switched it behind GlStateManager.
   */
  public static void begin() {
    live = false;
    projectionRead = false;
    if (!trusted) return;
    GlMirror.matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
    read(GL11.GL_MODELVIEW_MATRIX, stack, 0);
    top = 0;
    live = true;
  }

  /** The entity pass returned. */
  public static void end() {
    live = false;
  }

  /** Copies the current modelview into {@code out} (column-major); false (nothing copied) when not following GL. */
  public static boolean copy(float[] out) {
    if (!live) return false;
    System.arraycopy(stack, top, out, 0, 16);
    return true;
  }

  /**
   * The projection for the emote skin shader: read once per pass at the first call (no entity-pass code changes it), or
   * false outside the pass.
   */
  public static boolean projection(float[] out) {
    if (!live) return false;
    if (!projectionRead) {
      read(GL11.GL_PROJECTION_MATRIX, PROJECTION, 0);
      projectionRead = true;
    }
    System.arraycopy(PROJECTION, 0, out, 0, 16);
    return true;
  }

  /**
   * Reads GL's modelview and compares {@code mirrored} (from {@link #copy}) with it, column by column relative to the
   * column's size. On a mismatch the mirror is off for the session and {@code mirrored} takes GL's matrix.
   */
  public static void check(float[] mirrored) {
    read(GL11.GL_MODELVIEW_MATRIX, READ, 0);
    double d = difference(mirrored, READ);
    checks++;
    worst = Math.max(worst, d);
    if (d <= TOLERANCE) return;
    mismatches++;
    System.arraycopy(READ, 0, mirrored, 0, 16);
    if (trusted) {
      trusted = live = false;
      blcosmetics.BadlionCosmetics.LOG.warn("Badlion cosmetics: the modelview changed outside GlStateManager in the entity pass "
          + "(another mod's raw GL; relative difference {}); reading it from GL per draw from now on", d);
    }
  }

  /** The largest difference between {@code a} and {@code b}, each column relative to its largest entry (at least 1e-6). */
  static double difference(float[] a, float[] b) {
    double worst = 0;
    for (int c = 0; c < 16; c += 4) {
      double size = 1e-6;
      for (int r = 0; r < 4; r++) size = Math.max(size, Math.max(Math.abs(a[c + r]), Math.abs(b[c + r])));
      for (int r = 0; r < 4; r++) worst = Math.max(worst, Math.abs(a[c + r] - b[c + r]) / size);
    }
    return worst;
  }

  // --- GlStateManager's modelview calls (GlStateManagerMixin; GL's semantics, GL 2.1 section 2.11.2) ---

  private static boolean tracking() {
    return live && GlMirror.matrixMode == GL11.GL_MODELVIEW;
  }

  public static void push() {
    if (!tracking()) return;
    if (top + 32 > stack.length) stack = java.util.Arrays.copyOf(stack, stack.length * 2);
    System.arraycopy(stack, top, stack, top + 16, 16);
    top += 16;
  }

  /** Popped below the pass's start: the matrix there was never known, so the mirror stops for this pass. */
  public static void pop() {
    if (!tracking()) return;
    if (top == 0) live = false;
    else top -= 16;
  }

  public static void loadIdentity() {
    if (!tracking()) return;
    float[] m = stack;
    for (int i = 0; i < 16; i++) m[top + i] = i % 5 == 0 ? 1.0f : 0.0f;
  }

  /** glTranslate: the column {@code M * (x, y, z, 1)} replaces the fourth (GL takes floats, as Mesa converts glTranslated). */
  public static void translate(float x, float y, float z) {
    if (!tracking()) return;
    float[] m = stack;
    int o = top;
    for (int r = 0; r < 4; r++) m[o + 12 + r] = (float) ((double) m[o + r] * x + (double) m[o + 4 + r] * y + (double) m[o + 8 + r] * z + m[o + 12 + r]);
  }

  public static void scale(float x, float y, float z) {
    if (!tracking()) return;
    float[] m = stack;
    int o = top;
    for (int r = 0; r < 4; r++) {
      m[o + r] *= x;
      m[o + 4 + r] *= y;
      m[o + 8 + r] *= z;
    }
  }

  /** glRotate: {@code angle} degrees about the normalised axis (a near-zero axis is ignored, as Mesa does). */
  public static void rotate(float angle, float x, float y, float z) {
    if (!tracking()) return;
    double len = Math.sqrt((double) x * x + (double) y * y + (double) z * z);
    if (len <= 1.0e-4) return;
    double ax = x / len, ay = y / len, az = z / len;
    double rad = Math.toRadians(angle), s = Math.sin(rad), c = Math.cos(rad), t = 1.0 - c;
    // column-major rotation (GL 2.1 equation 2.8)
    double[] rot = ROT, out = OUT;
    rot[0] = ax * ax * t + c; rot[1] = ay * ax * t + az * s; rot[2] = ax * az * t - ay * s;
    rot[3] = ax * ay * t - az * s; rot[4] = ay * ay * t + c; rot[5] = ay * az * t + ax * s;
    rot[6] = ax * az * t + ay * s; rot[7] = ay * az * t - ax * s; rot[8] = az * az * t + c;
    float[] m = stack;
    int o = top;
    for (int col = 0; col < 3; col++)
      for (int r = 0; r < 4; r++)
        out[col * 4 + r] = m[o + r] * rot[col * 3] + m[o + 4 + r] * rot[col * 3 + 1] + m[o + 8 + r] * rot[col * 3 + 2];
    for (int i = 0; i < 12; i++) m[o + i] = (float) out[i];
  }

  /** glMultMatrix: {@code M * B}, B the 16 floats at the buffer's position (left unmoved). */
  public static void multiply(FloatBuffer b) {
    if (!tracking()) return;
    int p = b.position();
    float[] m = stack;
    int o = top;
    double[] out = OUT;
    for (int col = 0; col < 4; col++)
      for (int r = 0; r < 4; r++) {
        double v = 0;
        for (int k = 0; k < 4; k++) v += (double) m[o + k * 4 + r] * b.get(p + col * 4 + k);
        out[col * 4 + r] = v;
      }
    for (int i = 0; i < 16; i++) m[o + i] = (float) out[i];
  }

  /** glOrtho on the modelview (nothing in the pass does it): not followed, so the mirror stops for this pass. */
  public static void ortho() {
    if (tracking()) live = false;
  }

  private static void read(int which, float[] into, int at) {
    BUF.clear();
    GL11.glGetFloat(which, BUF);
    BUF.get(into, at, 16);
  }

  /**
   * Harness check of a chroma record's colour ({@link RenderFlags#checkModelview}): {@code mirrored} (GlMirror's) against
   * GL's current colour, read here.
   */
  public static void checkColor(float r, float g, float b, float a) {
    BUF.clear();
    GL11.glGetFloat(GL11.GL_CURRENT_COLOR, BUF);
    colorChecks++;
    if (Math.abs(BUF.get(0) - r) > 1e-6f || Math.abs(BUF.get(1) - g) > 1e-6f || Math.abs(BUF.get(2) - b) > 1e-6f || Math.abs(BUF.get(3) - a) > 1e-6f)
      colorMismatches++;
  }

  /** What the checks found since the last {@link #take}. */
  public record Stats(long checks, long mismatches, double worst, long colorChecks, long colorMismatches, boolean trusted) {}

  /** Harness hook: the counters, then reset. */
  public static Stats take() {
    Stats s = new Stats(checks, mismatches, worst, colorChecks, colorMismatches, trusted);
    checks = mismatches = colorChecks = colorMismatches = 0;
    worst = 0;
    return s;
  }

  /** Harness hook (ctl): {@link #take} as text. */
  public static String stats() {
    return take().toString();
  }

  /** Harness hook (badlionDiff): a fresh session (trusted again, counters cleared). */
  public static void resetForTest() {
    trusted = true;
    live = false;
    take();
  }
}
