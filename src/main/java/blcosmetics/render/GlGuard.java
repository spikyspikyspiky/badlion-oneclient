package blcosmetics.render;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

/**
 * The GL state every cosmetic draw path assumes without setting it, made true for the path and put back after it
 * (stage 20, GL-STATE-GUARD.md): no program, vertex array, array or element buffer of another mod bound; texture unit 0
 * active (server and client side); the modelview matrix mode; filled polygons; an identity texture matrix on unit 0; no
 * client array and no generic array 0-11 enabled (NVIDIA aliases 0/2/3/8/9 onto the fixed-function inputs, and the
 * mod's own programs use 0-11). Apple's driver forgives some of these; NVIDIA, AMD and Mesa honour them all, which draws
 * a cosmetic through another mod's program, buffer, texture unit or arrays, or writes the mod's pointers into another
 * mod's vertex array.
 *
 * <p>Also the modelview: an entity capture of Argentum 1.3+ holds GlStateManager's matrix calls back from GL until a
 * draw it knows about; {@link #enter} has it apply them first ({@link DeferredModelview}).
 *
 * <p>Use: {@code GlGuard.enter(); try { ... } finally { GlGuard.exit(); }} around each path's entry point (the cosmetic
 * dispatch, emotes, held items, name tags, sprays, particles, the MD5 flush, the beam glow, the menus). Nested entries
 * do nothing. Render thread only; allocation-free.
 *
 * <p>Cost (no per-player {@code glGet}): the inherited state is read once per pass ({@link #pass}: the frame, the world's
 * camera setup, the entity pass, the world's last pass, the GUI after the world), at the pass's first entry: 26 reads
 * ({@link #READS}). Every later entry in that pass trusts that read: it writes the clean value only where the read found
 * another value, and writes the read value back on exit. Where the read found the clean state (the usual case, every
 * driver, no misbehaving mod), an entry costs nothing but a counter. If another mod changes this state between two
 * players of one pass, the later entry acts on the earlier read; that is the price of not reading per player.
 */
public final class GlGuard {
  private GlGuard() {}

  /** GL reads per snapshot: program, vertex array, two buffers, two units, matrix and polygon mode, texture matrix, 5 client and 12 generic arrays. */
  public static final int READS = 26;
  /** Generic arrays checked: 0-11 (the aliased 0/2/3/8/9 and every index the mod's programs use). */
  private static final int GENERIC = 12;
  private static final int GL_CURRENT_PROGRAM = 0x8B8D, GL_VERTEX_ARRAY_BINDING = 0x85B5, GL_ACTIVE_TEXTURE = 0x84E0,
      GL_CLIENT_ACTIVE_TEXTURE = 0x84E1, GL_POLYGON_MODE = 0x0B40, GL_FILL = 0x1B02, GL_VERTEX_ATTRIB_ARRAY_ENABLED = 0x8622;
  /** Client arrays by bit: position, normal, colour, unit 0's and unit 1's coordinates. */
  private static final int VERTEX = 1, NORMAL = 2, COLOR = 4, UV0 = 8, UV1 = 16;

  private static int depth;
  /** The current pass, and the pass the snapshot below was read in. */
  private static long pass = 1, read;

  // the inherited state, as read at the pass's first entry
  private static int program, vertexArray, arrayBuffer, elementBuffer, unit, clientUnit, matrixMode, polygonMode;
  private static int clientArrays, genericArrays;
  private static boolean textureMatrix;
  /** Anything above other than the clean state: the entries of this pass have something to set and put back. */
  private static boolean dirty;
  private static final FloatBuffer TEXTURE_MATRIX = BufferUtils.createFloatBuffer(16);
  /** glGetInteger into a buffer: GL_POLYGON_MODE returns two values (front, back). */
  private static final IntBuffer INTS = BufferUtils.createIntBuffer(16);

  /** -1 unknown, 0 none, 1 GL 3.0 / ARB, 2 APPLE_vertex_array_object. */
  private static int vertexArrays = -1;
  private static Boolean shaders;

  /** A new pass starts: the next entry reads the inherited state again (the mixins call this; see the class comment). */
  public static void pass() {
    pass++;
  }

  /**
   * Starts a guarded path (see the class comment). First, an entity capture's deferred modelview reaches GL
   * ({@link DeferredModelview}, stage 23): the path's draws read GL's matrix, not GlStateManager's calls.
   */
  public static void enter() {
    if (depth++ != 0) return;
    DeferredModelview.load();
    if (read != pass) snapshot();
    else if (dirty) clean();
  }

  /** Ends a guarded path: what {@link #enter} changed goes back. */
  public static void exit() {
    if (--depth != 0) return;
    if (dirty) restore();
  }

  private static void snapshot() {
    read = pass;
    // Each read below that depends on other state (the element buffer is the bound vertex array's, the texture matrix
    // and coordinate array the active unit's) is taken after that state is made clean; clean() then does the rest.
    program = GL11.glGetInteger(GL_CURRENT_PROGRAM);
    vertexArray = vertexArrays() != 0 ? GL11.glGetInteger(GL_VERTEX_ARRAY_BINDING) : 0;
    if (vertexArray != 0) bindVertexArray(0);
    arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
    elementBuffer = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
    unit = GL11.glGetInteger(GL_ACTIVE_TEXTURE);
    if (unit != GL13.GL_TEXTURE0) GL13.glActiveTexture(GL13.GL_TEXTURE0);
    clientUnit = GL11.glGetInteger(GL_CLIENT_ACTIVE_TEXTURE);
    matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
    INTS.clear();
    GL11.glGetInteger(GL_POLYGON_MODE, INTS);
    polygonMode = INTS.get(0);
    TEXTURE_MATRIX.clear();
    GL11.glGetFloat(GL11.GL_TEXTURE_MATRIX, TEXTURE_MATRIX);
    textureMatrix = !identity(TEXTURE_MATRIX);
    int arrays = 0;
    if (GL11.glIsEnabled(GL11.GL_VERTEX_ARRAY)) arrays |= VERTEX;
    if (GL11.glIsEnabled(GL11.GL_NORMAL_ARRAY)) arrays |= NORMAL;
    if (GL11.glIsEnabled(GL11.GL_COLOR_ARRAY)) arrays |= COLOR;
    if (clientUnit != GL13.GL_TEXTURE0) GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
    if (GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY)) arrays |= UV0;
    GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
    if (GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY)) arrays |= UV1;
    GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
    clientArrays = arrays;
    int generic = 0;
    if (shaders())
      for (int i = 0; i < GENERIC; i++) if (GL20.glGetVertexAttribi(i, GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0) generic |= 1 << i;
    genericArrays = generic;
    dirty = program != 0 || vertexArray != 0 || arrayBuffer != 0 || elementBuffer != 0 || unit != GL13.GL_TEXTURE0
        || clientUnit != GL13.GL_TEXTURE0 || matrixMode != GL11.GL_MODELVIEW || polygonMode != GL_FILL || textureMatrix
        || clientArrays != 0 || genericArrays != 0;
    if (dirty) clean();
  }

  /** Writes the clean value of everything the snapshot found otherwise (no reads). */
  private static void clean() {
    if (program != 0) GL20.glUseProgram(0);
    if (vertexArray != 0) bindVertexArray(0);
    if (arrayBuffer != 0) GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    if (elementBuffer != 0) GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    if (unit != GL13.GL_TEXTURE0) {
      GL13.glActiveTexture(GL13.GL_TEXTURE0); // raw: GlStateManager skips it when its cache already (wrongly) says 0
      GlStateManager.activeTexture(GL13.GL_TEXTURE0); // and its cache in step
    }
    if (matrixMode != GL11.GL_MODELVIEW) GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    if (polygonMode != GL_FILL) GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL_FILL);
    if (textureMatrix) {
      GlStateManager.matrixMode(GL11.GL_TEXTURE);
      GlStateManager.loadIdentity();
      GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    }
    if (clientUnit != GL13.GL_TEXTURE0 || (clientArrays & UV1) != 0) {
      if ((clientArrays & UV1) != 0) {
        GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
      }
      GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
    }
    if ((clientArrays & VERTEX) != 0) GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
    if ((clientArrays & NORMAL) != 0) GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
    if ((clientArrays & COLOR) != 0) GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
    if ((clientArrays & UV0) != 0) GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
    for (int i = 0; genericArrays >>> i != 0; i++) if ((genericArrays & 1 << i) != 0) GL20.glDisableVertexAttribArray(i);
  }

  /** Writes back what {@link #clean} changed, in reverse (the default vertex array's arrays and element buffer first). */
  private static void restore() {
    for (int i = 0; genericArrays >>> i != 0; i++) if ((genericArrays & 1 << i) != 0) GL20.glEnableVertexAttribArray(i);
    if (clientArrays != 0 || clientUnit != GL13.GL_TEXTURE0) {
      GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
      if ((clientArrays & VERTEX) != 0) GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
      if ((clientArrays & NORMAL) != 0) GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
      if ((clientArrays & COLOR) != 0) GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
      if ((clientArrays & UV0) != 0) GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
      if ((clientArrays & UV1) != 0) {
        GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
      }
      GL13.glClientActiveTexture(clientUnit);
    }
    if (textureMatrix) {
      GlStateManager.activeTexture(GL13.GL_TEXTURE0); // the paths end on unit 0; the matrix is unit 0's
      GlStateManager.matrixMode(GL11.GL_TEXTURE);
      TEXTURE_MATRIX.rewind();
      GL11.glLoadMatrix(TEXTURE_MATRIX);
      GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    }
    if (polygonMode != GL_FILL) GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, polygonMode);
    if (matrixMode != GL11.GL_MODELVIEW) GlStateManager.matrixMode(matrixMode);
    if (unit != GL13.GL_TEXTURE0) GlStateManager.activeTexture(unit);
    if (elementBuffer != 0) GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, elementBuffer);
    if (vertexArray != 0) bindVertexArray(vertexArray);
    if (arrayBuffer != 0) GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
    if (program != 0) GL20.glUseProgram(program);
  }

  private static boolean identity(FloatBuffer m) {
    for (int i = 0; i < 16; i++) if (m.get(i) != (i % 5 == 0 ? 1.0f : 0.0f)) return false;
    return true;
  }

  /** Which vertex-array-object entry point this context has (GL 3.0 or ARB_vertex_array_object, else Apple's). */
  private static int vertexArrays() {
    if (vertexArrays < 0) {
      org.lwjgl.opengl.ContextCapabilities caps = org.lwjgl.opengl.GLContext.getCapabilities();
      vertexArrays = caps.OpenGL30 || caps.GL_ARB_vertex_array_object ? 1 : caps.GL_APPLE_vertex_array_object ? 2 : 0;
    }
    return vertexArrays;
  }

  /** Binds vertex array {@code id} through the context's entry point (0: the default one). */
  public static void bindVertexArray(int id) {
    if (vertexArrays() == 1) org.lwjgl.opengl.GL30.glBindVertexArray(id);
    else org.lwjgl.opengl.APPLEVertexArrayObject.glBindVertexArrayAPPLE(id);
  }

  /** Whether generic attribute arrays exist to check (GL 2.0). */
  private static boolean shaders() {
    if (shaders == null) shaders = org.lwjgl.opengl.GLContext.getCapabilities().OpenGL20;
    return shaders;
  }

  /** Harness hook (badlionDiff): a fresh context (capabilities read again) and no pass read. */
  public static void resetForTest() {
    vertexArrays = -1;
    shaders = null;
    depth = 0;
    pass++;
  }
}
