package blcosmetics.diff;

import java.lang.reflect.Field;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.resource.Identifier;

/**
 * Argentum 1.1.1+'s deferred texture binds, as its 1.1.2 jar does them (read from {@code EntityInstancing},
 * {@code TextureManagerMixin} and the instancing {@code GlStateManagerMixin}):
 * <ul>
 *   <li>while an entity capture is open, {@code TextureManager.bind} loads the texture but binds nothing: the id is
 *       recorded for the active unit ({@code deferTexture}; nothing when that unit's cache already holds it; a pending
 *       bind on another unit is applied first);</li>
 *   <li>the head of {@code GlStateManager.bindTexture} drops a pending bind on the active unit ({@code dropDeferredTexture});</li>
 *   <li>the head of {@code GlStateManager.callList} applies it ({@code applyDeferredTexture}: that unit, the bind, the unit
 *       back), as do the head of {@code BufferUploader.end} (the Tesselator's draw, {@code BufferUploaderMixin}) and the
 *       batch's flush.</li>
 * </ul>
 * So a draw that binds through the TextureManager and then draws with neither a display list nor the Tesselator
 * (immediate mode, its own client arrays or buffers, a program) uses whatever was bound before. The harness's agent
 * calls {@link #bindTexture}, {@link #callList} and {@link #upload} at the head of those methods; the fake client's
 * TextureManager is {@link Textures}.
 *
 * <p>Stage 23: Argentum 1.3's deferred modelview, as its 1.3.2 jar does it ({@code DeferredModelView},
 * {@code ModelViewDeferral} and the {@code features.matrix} mixins). While a capture's view is open and not yet
 * loaded, the cancellable HEAD hooks on GlStateManager's {@code pushMatrix}, {@code popMatrix}, {@code translate},
 * {@code rotate}, {@code scale} and {@code multMatrix} keep the call in the view's own stack and skip GL's;
 * {@code loadIdentity} loads the view and gives up tracking ("lost"). {@code loadCurrent()} (called at the head of
 * {@code callList}, {@code BufferUploader.end} and {@code getFloat(GL_MODELVIEW_MATRIX)}) pushes
 * GL's matrix and multiplies the view's in; from then on every call reaches GL as well, and a pop below the depth it was
 * loaded at re-pushes. The view's end pops what it pushed, or multiplies a net transform left at depth 0 into GL. So
 * a draw that reaches GL another way (immediate mode, raw {@code glCallList}, its own buffers, a program) or reads GL's
 * modelview raw sees the capture's starting matrix until something loads the view. The mod loads it with {@code GlStateManager.callList(0)}.
 */
public final class Argentum {
  private Argentum() {}

  /** Whether an entity capture is open (the dirty state sets it for one path run). */
  static boolean capturing;
  /** The deferred texture (-1: none) and its unit, as {@code EntityInstancing.deferredTexture}/{@code deferredTextureUnit}. */
  static int deferred = -1, deferredUnit;

  /** Closes the capture as the batch's flush does: a bind still pending is applied. True when one was. */
  static boolean flush() {
    boolean pending = deferred >= 0;
    apply();
    capturing = false;
    return pending;
  }

  /** {@code GlStateManager.bindTexture}'s head. */
  public static void bindTexture(int texture, Object ci) {
    if (capturing && deferredUnit == unit()) deferred = -1;
  }

  /** {@code GlStateManager.callList}'s head (the texture hook, then 1.3's matrix hook). */
  public static void callList(int list, Object ci) {
    if (capturing) apply();
    loadCurrent();
  }

  /** {@code BufferUploader.end}'s head (the Tesselator's draw; both hooks too). */
  public static void upload(net.minecraft.client.render.vertex.BufferBuilder builder, Object ci) {
    if (capturing) apply();
    loadCurrent();
  }

  // ---- Argentum 1.3's deferred modelview (see the class comment) ----

  private static final int MODELVIEW = 0x1700, DEPTH = 64;
  /** The view is open ({@code DeferredModelView.active}), loaded into GL, or lost (tracking given up). */
  static boolean viewOpen;
  private static boolean loaded, lost, underflowed;
  private static int depth, loadDepth, matrixMode = MODELVIEW;
  /** The view's own stack: products relative to GL's matrix when the view opened. */
  private static final java.util.ArrayDeque<double[]> view = new java.util.ArrayDeque<>();

  /** The capture opens its view ({@code begin}: nothing deferred yet, the modelview mode assumed). */
  static void openView() {
    viewOpen = true;
    loaded = lost = underflowed = false;
    depth = loadDepth = 0;
    matrixMode = MODELVIEW;
    view.clear();
    view.push(GlRecorder.identity());
  }

  /** The capture ends ({@code end}): a loaded view pops what it pushed; a net transform at depth 0 goes into GL. */
  static void closeView() {
    if (!viewOpen) return;
    viewOpen = false;
    boolean pop = loaded && !underflowed;
    boolean moved = !lost && depth == 0 && !java.util.Arrays.equals(view.peek(), GlRecorder.identity());
    if (pop || moved) inModelview(() -> {
      if (pop) org.lwjgl.opengl.GL11.glPopMatrix();
      if (moved) GlRecorder.multiply(view.peek());
    });
  }

  /** {@code ModelViewDeferral.loadCurrent()} / {@code DeferredModelView.load()}. */
  public static void loadCurrent() {
    if (!viewOpen || loaded) return;
    inModelview(Argentum::pushLoaded);
    loaded = true;
    loadDepth = depth;
  }

  private static boolean tracks() {
    return viewOpen && !lost && matrixMode == MODELVIEW;
  }

  private static boolean lose() {
    loadCurrent();
    lost = true;
    return false;
  }

  private static void pushLoaded() {
    org.lwjgl.opengl.GL11.glPushMatrix();
    GlRecorder.multiply(view.peek());
  }

  private static void inModelview(Runnable action) {
    if (matrixMode != MODELVIEW) org.lwjgl.opengl.GL11.glMatrixMode(MODELVIEW);
    action.run();
    if (matrixMode != MODELVIEW) org.lwjgl.opengl.GL11.glMatrixMode(matrixMode);
  }

  /** Applies {@code m} on the right of the view's top (a GlStateManager call it tracks). */
  private static boolean track(double[] m) {
    if (!tracks()) return false;
    view.push(GlRecorder.multiply(view.pop(), m));
    return !loaded;
  }

  // GlStateManager's heads (cancellable: true skips the GL call), as the 1.3.2 features.matrix GlStateManagerMixin
  public static void matrixMode(int mode, Object ci) {
    if (viewOpen) matrixMode = mode;
  }

  public static boolean pushMatrix(Object ci) {
    if (!tracks()) return false;
    if (depth == DEPTH - 1) return lose();
    view.push(view.peek().clone());
    depth++;
    return !loaded;
  }

  public static boolean popMatrix(Object ci) {
    if (!tracks()) return false;
    if (depth == 0) {
      underflowed = true;
      return lose();
    }
    view.pop();
    depth--;
    if (!loaded || depth >= loadDepth) return !loaded;
    loadDepth = depth;
    org.lwjgl.opengl.GL11.glPopMatrix();
    pushLoaded();
    return true;
  }

  public static boolean loadIdentity(Object ci) {
    return tracks() && lose();
  }

  public static boolean translatef(float x, float y, float z, Object ci) {
    return translated(x, y, z, ci);
  }

  public static boolean translated(double x, double y, double z, Object ci) {
    double[] m = GlRecorder.identity();
    m[12] = x; m[13] = y; m[14] = z;
    return track(m);
  }

  public static boolean scalef(float x, float y, float z, Object ci) {
    return scaled(x, y, z, ci);
  }

  public static boolean scaled(double x, double y, double z, Object ci) {
    double[] m = GlRecorder.identity();
    m[0] = x; m[5] = y; m[10] = z;
    return track(m);
  }

  public static boolean rotatef(float angle, float x, float y, float z, Object ci) {
    double len = Math.sqrt(x * x + y * y + z * z);
    if (!tracks()) return false;
    if (len == 0) return !loaded; // JOML skips a zero axis; the call is still deferred
    double ux = x / len, uy = y / len, uz = z / len, r = Math.toRadians(angle), c = Math.cos(r), s = Math.sin(r), t = 1 - c;
    double[] m = GlRecorder.identity();
    m[0] = ux * ux * t + c;      m[4] = ux * uy * t - uz * s; m[8] = ux * uz * t + uy * s;
    m[1] = uy * ux * t + uz * s; m[5] = uy * uy * t + c;      m[9] = uy * uz * t - ux * s;
    m[2] = ux * uz * t - uy * s; m[6] = uy * uz * t + ux * s; m[10] = uz * uz * t + c;
    return track(m);
  }

  public static boolean multMatrix(java.nio.FloatBuffer b, Object ci) {
    double[] m = new double[16];
    for (int i = 0; i < 16; i++) m[i] = b.get(b.position() + i);
    return track(m);
  }

  /** {@code GlStateManager.getFloat}'s head: a read of the modelview loads the view. */
  public static void getFloat(int name, java.nio.FloatBuffer out, Object ci) {
    if (name == 0x0BA6) loadCurrent();
  }

  private static void defer(int texture) {
    if (deferred >= 0 && deferredUnit != unit()) apply();
    deferredUnit = unit();
    deferred = texture == cached(deferredUnit) ? -1 : texture;
  }

  private static void apply() {
    int texture = deferred;
    if (texture < 0) return;
    deferred = -1;
    int unit = unit();
    GlStateManager.activeTexture(0x84C0 + deferredUnit);
    GlStateManager.bindTexture(texture);
    GlStateManager.activeTexture(0x84C0 + unit);
  }

  /** GlStateManager's active unit ({@code GlStateManager.texture}). */
  private static int unit() {
    try {
      return UNIT.getInt(null);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The texture GlStateManager's cache holds for {@code unit}. */
  private static int cached(int unit) {
    try {
      Object state = ((Object[]) TEXTURES.get(null))[unit];
      Field id = state.getClass().getDeclaredField("texture");
      id.setAccessible(true);
      return id.getInt(state);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static final Field UNIT = R.field(GlStateManager.class, "texture"), TEXTURES = R.field(GlStateManager.class, "TEXTURES");

  /**
   * The fake client's TextureManager (allocated, its texture map filled in by {@code DiffRender}): vanilla's
   * {@code bind}, except that under a capture the bind of the loaded texture goes to Argentum's {@code deferTexture}.
   */
  static final class Textures extends net.minecraft.client.render.texture.TextureManager {
    private Textures() {
      super(null);
    }

    @Override
    public void bind(Identifier id) {
      Texture texture = capturing ? get(id) : null; // the harness's map loads every location on lookup
      if (texture == null) super.bind(id);
      else defer(texture.getGlId());
    }
  }
}
