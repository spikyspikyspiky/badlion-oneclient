package blcosmetics.diff;

import java.nio.*;
import java.util.*;

/**
 * The fixed-function GL the harness's fake LWJGL 2 classes ({@code src/badlionDiff/java/org/lwjgl/opengl}) draw into:
 * matrix stacks (column-major doubles), the state cosmetic paths set, display lists, client arrays, and every draw as
 * its vertices with the modelview and state it happened under. Shared with Badlion's class loader ({@link DiffBadlion}),
 * so the mod (through Feather's GlStateManager) and Badlion (through its notch-named one and its {@code VZ} wrapper)
 * record into one instance. Single-threaded, like a GL context.
 */
public final class GlRecorder {
  private GlRecorder() {}

  public static final int MODELVIEW = 0x1700, PROJECTION = 0x1701, TEXTURE = 0x1702;

  /** The state a draw sees. */
  public static final class State {
    public final TreeSet<Integer> enabled = new TreeSet<>();
    public int cullFace = 0x0405, frontFace = 0x0901, depthFunc = 0x0201, shadeModel = 0x1D01;
    public int blendSrc = 1, blendDst = 0, blendSrcA = 1, blendDstA = 0, alphaFunc = 0x0207;
    public float alphaRef;
    public boolean depthMask = true;
    public float[] color = {1, 1, 1, 1};
    /** Unit 1's current texture coordinate: the lightmap coordinate immediate draws use. */
    public float[] lightmap = {0, 0};
    public int activeTexture = 0x84C0;
    /** The bound program (0: fixed function). */
    public int program;
    /** Uniform values set so far, "program name/uniform" → value (programs by their GLSL, see {@link #programName}). */
    public final TreeMap<String, String> uniforms = new TreeMap<>();
    /** Bound texture per unit (0x84C0 + n). */
    public final TreeMap<Integer, Integer> textures = new TreeMap<>();
    /** Units with GL_TEXTURE_2D on (unit 1 is the lightmap). */
    public final TreeSet<Integer> textured = new TreeSet<>(Set.of(0x84C0));

    State copy() {
      State s = new State();
      s.enabled.addAll(enabled);
      s.cullFace = cullFace; s.frontFace = frontFace; s.depthFunc = depthFunc; s.shadeModel = shadeModel;
      s.blendSrc = blendSrc; s.blendDst = blendDst; s.blendSrcA = blendSrcA; s.blendDstA = blendDstA;
      s.alphaFunc = alphaFunc; s.alphaRef = alphaRef; s.depthMask = depthMask;
      s.color = color.clone(); s.lightmap = lightmap.clone(); s.activeTexture = activeTexture; s.program = program;
      s.textures.putAll(textures);
      s.uniforms.putAll(uniforms);
      s.textured.clear();
      s.textured.addAll(textured);
      return s;
    }
  }

  /**
   * One vertex as drawn: object-space position, texture coordinate, normal, colour (RGBA 0..1) and lightmap coordinate.
   * Attributes a draw doesn't supply take the current immediate-mode values, as GL does.
   */
  public record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, float[] rgba, float lu, float lv) {}

  /** A draw: primitive mode, matrices and state at the time, and its vertices in submission order. */
  public record Draw(int mode, double[] modelview, double[] projection, double[] texture, State state, List<Vertex> vertices) {}

  // ---- matrices ----

  /**
   * The matrix stacks: modelview, projection, and one texture stack per texture unit (GL keeps a texture matrix per unit;
   * {@code glMatrixMode(GL_TEXTURE)} works on the active unit's). {@link #top}/{@link #depth} of {@link #TEXTURE} are unit
   * 0's, the one a cosmetic's texture coordinates go through.
   */
  private static final Map<Integer, Deque<double[]>> stacks = new HashMap<>();
  private static int mode = MODELVIEW;

  public static double[] identity() {
    double[] m = new double[16];
    m[0] = m[5] = m[10] = m[15] = 1;
    return m;
  }

  /** The stack {@code which} names now: the texture mode's is the active unit's. */
  private static Deque<double[]> stack(int which) {
    int key = which == TEXTURE ? TEXTURE << 4 | state.activeTexture - 0x84C0 : which;
    return stacks.computeIfAbsent(key, k -> new ArrayDeque<>(List.of(identity())));
  }

  /** Unit {@code unit}'s texture stack (0x84C0 + n). */
  private static Deque<double[]> textureStack(int unit) {
    return stacks.computeIfAbsent(TEXTURE << 4 | unit - 0x84C0, k -> new ArrayDeque<>(List.of(identity())));
  }

  private static double[] current() { return stack(mode).peek(); }

  private static void replace(double[] m) {
    Deque<double[]> s = stack(mode);
    s.pop();
    s.push(m);
  }

  public static double[] top(int which) { return (which == TEXTURE ? textureStack(0x84C0) : stack(which)).peek().clone(); }

  public static int depth(int which) { return (which == TEXTURE ? textureStack(0x84C0) : stack(which)).size(); }

  public static int matrixMode() { return mode; }

  public static void matrixMode(int m) { op(() -> mode = m); }

  public static void push() { op(() -> stack(mode).push(current().clone())); }

  public static void pop() {
    op(() -> {
      if (stack(mode).size() <= 1) throw new IllegalStateException("GL matrix stack underflow");
      stack(mode).pop();
    });
  }

  public static void loadIdentity() { op(() -> replace(identity())); }

  public static void load(double[] m) { double[] c = m.clone(); op(() -> replace(c.clone())); }

  public static void multiply(double[] m) { double[] c = m.clone(); op(() -> replace(multiply(current(), c))); }

  public static double[] multiply(double[] a, double[] b) {
    double[] r = new double[16];
    for (int c = 0; c < 4; c++)
      for (int row = 0; row < 4; row++) {
        double s = 0;
        for (int k = 0; k < 4; k++) s += a[k * 4 + row] * b[c * 4 + k];
        r[c * 4 + row] = s;
      }
    return r;
  }

  public static void translate(double x, double y, double z) {
    double[] m = identity();
    m[12] = x; m[13] = y; m[14] = z;
    multiply(m);
  }

  public static void scale(double x, double y, double z) {
    double[] m = identity();
    m[0] = x; m[5] = y; m[10] = z;
    multiply(m);
  }

  /** glRotate: degrees about (x, y, z), normalised, in float as drivers compute it. */
  public static void rotate(double angle, double x, double y, double z) {
    double len = Math.sqrt(x * x + y * y + z * z);
    if (len == 0) return;
    x /= len; y /= len; z /= len;
    double r = Math.toRadians(angle), c = Math.cos(r), s = Math.sin(r), t = 1 - c;
    double[] m = identity();
    m[0] = x * x * t + c;     m[4] = x * y * t - z * s; m[8] = x * z * t + y * s;
    m[1] = y * x * t + z * s; m[5] = y * y * t + c;     m[9] = y * z * t - x * s;
    m[2] = x * z * t - y * s; m[6] = y * z * t + x * s; m[10] = z * z * t + c;
    multiply(m);
  }

  public static void ortho(double l, double r, double b, double t, double n, double f) {
    double[] m = identity();
    m[0] = 2 / (r - l); m[5] = 2 / (t - b); m[10] = -2 / (f - n);
    m[12] = -(r + l) / (r - l); m[13] = -(t + b) / (t - b); m[14] = -(f + n) / (f - n);
    multiply(m);
  }

  public static void multiply(FloatBuffer b) {
    double[] m = new double[16];
    for (int i = 0; i < 16; i++) m[i] = b.get(b.position() + i);
    multiply(m);
  }

  public static void multiply(DoubleBuffer b) {
    double[] m = new double[16];
    for (int i = 0; i < 16; i++) m[i] = b.get(b.position() + i);
    multiply(m);
  }

  public static void loadMatrix(FloatBuffer b) {
    double[] m = new double[16];
    for (int i = 0; i < 16; i++) m[i] = b.get(b.position() + i);
    load(m);
  }

  /** glGetFloat for the matrices and the current colour; anything else reads 0. */
  public static void getFloat(int pname, FloatBuffer out) {
    if (pname == 0x0B00) { // GL_CURRENT_COLOR
      for (int i = 0; i < 4; i++) out.put(out.position() + i, state.color[i]);
      return;
    }
    double[] m = switch (pname) {
      case 0x0BA6 -> top(MODELVIEW);
      case 0x0BA7 -> top(PROJECTION);
      case 0x0BA8 -> stack(TEXTURE).peek().clone(); // the active unit's
      default -> null;
    };
    if (m == null) {
      out.put(out.position(), 0);
      return;
    }
    for (int i = 0; i < 16; i++) out.put(out.position() + i, (float) m[i]);
  }

  /**
   * glGetInteger for the state the stage 19 GPU MD5 path reads back at each draw (program, shade model, cull face, blend
   * factors, alpha and depth functions, buffer bindings, vertex uniform room); anything else reads 0.
   */
  public static int getInteger(int pname) {
    return switch (pname) {
      case 0x8B8D -> state.program;
      case 0x0B54 -> state.shadeModel;
      case 0x0B45 -> state.cullFace;
      case 0x80C9 -> state.blendSrc;
      case 0x80C8 -> state.blendDst;
      case 0x80CB -> state.blendSrcA;
      case 0x80CA -> state.blendDstA;
      case 0x0BC1 -> state.alphaFunc;
      case 0x0B74 -> state.depthFunc;
      case 0x8894 -> org.lwjgl.opengl.GL15.binding(pname);
      case 0x8895 -> vao.elementBuffer;
      case 0x85B5 -> vertexArray; // GL_VERTEX_ARRAY_BINDING (= _APPLE)
      case 0x0B40 -> polygonMode;
      case 0x84E0 -> state.activeTexture;
      case 0x84E1 -> clientActive;
      case 0x0BA5 -> stack(TEXTURE).size(); // GL_TEXTURE_STACK_DEPTH, the active unit's
      case 0x0B46 -> state.frontFace;
      case 0x8B4A -> 4096; // GL_MAX_VERTEX_UNIFORM_COMPONENTS, as on the Air
      default -> 0;
    };
  }

  // ---- state ----

  public static State state = new State();
  private record Pushed(int mask, State state) {}
  private static final Deque<Pushed> attribs = new ArrayDeque<>();

  public static void enable(int cap) { op(() -> setCap(cap, true)); }

  public static void disable(int cap) { op(() -> setCap(cap, false)); }

  private static void setCap(int cap, boolean on) {
    if (cap == 0x0DE1) { // GL_TEXTURE_2D is per unit
      if (on) state.textured.add(state.activeTexture);
      else state.textured.remove(state.activeTexture);
    } else if (on) state.enabled.add(cap);
    else state.enabled.remove(cap);
  }

  public static boolean isEnabled(int cap) {
    if (cap >= 0x8074 && cap <= 0x8078) return clientEnabled(cap); // client arrays
    return cap == 0x0DE1 ? state.textured.contains(state.activeTexture) : state.enabled.contains(cap);
  }

  /** Any state change, recorded into a display list when one is compiling. */
  public static void set(java.util.function.Consumer<State> change) { op(() -> change.accept(state)); }

  public static void color(float r, float g, float b, float a) { op(() -> state.color = new float[] {r, g, b, a}); }

  public static void normal(float x, float y, float z) { op(() -> normal = new float[] {x, y, z}); }

  public static void texCoord(float s, float t) { op(() -> uv = new float[] {s, t}); }

  /** glMultiTexCoord: unit 1 is the lightmap coordinate; unit 0 the texture coordinate. */
  public static void multiTexCoord(int unit, float s, float t) {
    op(() -> {
      if (unit == 0x84C1) state.lightmap = new float[] {s, t};
      else if (unit == 0x84C0) uv = new float[] {s, t};
    });
  }

  public static void activeTexture(int unit) { op(() -> state.activeTexture = unit); }

  public static void bindTexture(int target, int name) { op(() -> state.textures.put(state.activeTexture, name)); }

  /**
   * glPushAttrib: what the cosmetic paths push. {@code GL_ENABLE_BIT} (caps), {@code GL_CURRENT_BIT} (colour,
   * normal, coordinates), {@code GL_COLOR_BUFFER_BIT} (blend, alpha test), {@code GL_DEPTH_BUFFER_BIT},
   * {@code GL_POLYGON_BIT} (cull, front face), {@code GL_LIGHTING_BIT} (shade model), {@code GL_TEXTURE_BIT}
   * (bindings) and {@code GL_ALL_ATTRIB_BITS}.
   */
  public static void pushAttrib(int mask) { op(() -> attribs.push(new Pushed(mask, state.copy()))); }

  public static void popAttrib() {
    op(() -> {
      Pushed p = attribs.pop();
      State s = p.state, now = state;
      int m = p.mask;
      if ((m & 0x2000) != 0) { // ENABLE
        now.enabled.clear();
        now.enabled.addAll(s.enabled);
        now.textured.clear();
        now.textured.addAll(s.textured);
      }
      if ((m & 0x0001) != 0) now.color = s.color; // CURRENT
      if ((m & 0x4000) != 0) { // COLOR_BUFFER
        now.blendSrc = s.blendSrc; now.blendDst = s.blendDst; now.blendSrcA = s.blendSrcA; now.blendDstA = s.blendDstA;
        now.alphaFunc = s.alphaFunc; now.alphaRef = s.alphaRef;
        setFlag(now, s, 0x0BE2);
        setFlag(now, s, 0x0BC0);
      }
      if ((m & 0x0100) != 0) { now.depthMask = s.depthMask; now.depthFunc = s.depthFunc; setFlag(now, s, 0x0B71); }
      if ((m & 0x0008) != 0) { now.cullFace = s.cullFace; now.frontFace = s.frontFace; setFlag(now, s, 0x0B44); }
      if ((m & 0x0040) != 0) { now.shadeModel = s.shadeModel; setFlag(now, s, 0x0B50); setFlag(now, s, 0x0B57); }
      if ((m & 0x40000) != 0) { now.textures.clear(); now.textures.putAll(s.textures); now.activeTexture = s.activeTexture; }
    });
  }

  private static void setFlag(State now, State old, int cap) {
    if (old.enabled.contains(cap)) now.enabled.add(cap);
    else now.enabled.remove(cap);
  }

  // ---- textures ----

  private static int nextTexture = 1;
  /** Texture parameters by texture name: param → value (min/mag filter, wrap). */
  public static final Map<Integer, Map<Integer, Integer>> textureParams = new HashMap<>();

  public static int genTexture() { return nextTexture++; }

  /** Texture names the comparisons give meaning to (a cosmetic file and frame), so both sides' binds compare. */
  public static final Map<Integer, String> names = new HashMap<>();
  private static final Map<String, Integer> byName = new HashMap<>();

  /** The texture id standing for {@code name} (the same id on both sides). */
  public static int named(String name) {
    return byName.computeIfAbsent(name, n -> {
      int id = nextTexture++;
      names.put(id, n);
      return id;
    });
  }

  /** Gives a texture a side made itself (glGenTextures) a name, so its binds compare with the other side's. */
  public static void name(int id, String name) {
    names.put(id, name);
  }

  public static String name(int id) {
    return names.getOrDefault(id, id == 0 ? "none" : "#" + id);
  }

  public static void texParameter(int pname, int value) {
    op(() -> textureParams.computeIfAbsent(state.textures.getOrDefault(state.activeTexture, 0), k -> new TreeMap<>()).put(pname, value));
  }

  // ---- draws ----

  public static final List<Draw> draws = new ArrayList<>();
  private static float[] normal = {0, 0, 1}, uv = {0, 0};
  private static int begun = -1;
  private static List<Vertex> immediate;

  public static void begin(int primitive) {
    op(() -> {
      begun = primitive;
      immediate = new ArrayList<>();
    });
  }

  public static void vertex(float x, float y, float z) {
    op(() -> immediate.add(new Vertex(x, y, z, uv[0], uv[1], normal[0], normal[1], normal[2], state.color.clone(),
        state.lightmap[0], state.lightmap[1])));
  }

  public static void end() {
    op(() -> {
      emit(begun, immediate);
      begun = -1;
    });
  }

  private static void emit(int primitive, List<Vertex> vertices) {
    emit(primitive, vertices, "immediate");
  }

  private static void emit(int primitive, List<Vertex> vertices, String kind) {
    add(new Draw(primitive, top(MODELVIEW), top(PROJECTION), top(TEXTURE), state.copy(), List.copyOf(vertices)), null, kind);
  }

  // ---- stage 20: what a draw depends on without setting it (the dirty-state fuzz, DiffGlState) ----

  /** {@link #env} at each draw and the generic values of program draws (null otherwise), parallel to {@link #draws}. */
  public static final List<Map<String, Object>> drawEnvs = new ArrayList<>();
  public static final List<float[]> drawAttribs = new ArrayList<>();

  /** A draw with its {@link #env} and {@code kind}: "immediate" (glBegin/glEnd), "array" (client arrays) or "program". */
  private static void add(Draw d, float[] attribs, String kind) {
    draws.add(d);
    Map<String, Object> e = env();
    e.put("kind", kind);
    drawEnvs.add(e);
    drawAttribs.add(attribs);
  }

  /**
   * That state now: the program, array and element buffers, vertex array, polygon mode, matrix mode, the active and
   * client-active units, the enabled client and generic arrays, whether a list is compiling, unit 0's and unit 1's texture
   * matrices, the front face, the stack depths, and every other vertex array object's contents (another mod's, which a path
   * mustn't write into).
   */
  public static Map<String, Object> env() {
    Map<String, Object> e = new LinkedHashMap<>();
    e.put("program", state.program);
    e.put("arrayBuffer", org.lwjgl.opengl.GL15.binding(0x8894));
    e.put("elementBuffer", vao.elementBuffer);
    e.put("vertexArray", vertexArray);
    e.put("polygonMode", Integer.toHexString(polygonMode));
    e.put("matrixMode", Integer.toHexString(mode));
    e.put("activeTexture", state.activeTexture - 0x84C0);
    e.put("clientActiveTexture", clientActive - 0x84C0);
    e.put("clientArrays", new TreeSet<>(clientOn));
    e.put("genericArrays", new TreeSet<>(attribOn));
    e.put("compilingList", compiling != null);
    e.put("normalize", state.enabled.contains(0x0BA1));
    e.put("textureMatrix", Arrays.toString(top(TEXTURE)));
    e.put("textureMatrix1", Arrays.toString(textureStack(0x84C1).peek()));
    e.put("frontFace", Integer.toHexString(state.frontFace));
    e.put("stackDepths", depth(MODELVIEW) + "/" + depth(PROJECTION) + "/" + depth(TEXTURE) + "/" + textureStack(0x84C1).size());
    e.put("modelview", Arrays.toString(top(MODELVIEW))); // stage 23: a path (or a deferred capture) must leave GL's matrix as it was
    for (Map.Entry<Integer, Vao> v : new TreeMap<>(vaos).entrySet())
      if (v.getKey() != 0 && v.getKey() != vertexArray) e.put("vertexArray " + v.getKey(), v.getValue().describe());
    return e;
  }

  /** Whether client array {@code cap} (GL_VERTEX_ARRAY...) is on, for the client-active unit's coordinates. */
  public static boolean clientEnabled(int cap) {
    return clientOn.contains(clientName(cap));
  }

  public static boolean attribEnabled(int index) {
    return attribOn.contains(index);
  }

  // ---- client arrays ----

  /**
   * A client array: components, GL type, stride (0 = tight), its buffer at the array's start, and where it points
   * ({@code "buffer N +offset"} or {@code "client"}), for the dirty-state fuzz's comparisons.
   */
  record Pointer(int size, int type, int stride, ByteBuffer data, String source) {
    int width() { return size * switch (type) { case 0x1400, 0x1401 -> 1; case 0x1402, 0x1403 -> 2; case 0x140A -> 8; default -> 4; }; }

    float get(int vertex, int c) {
      int base = data.position() + vertex * (stride == 0 ? width() : stride);
      return switch (type) {
        case 0x1400 -> data.get(base + c); // byte (normals: raw, normalised below)
        case 0x1401 -> (data.get(base + c) & 0xFF) / 255f;
        case 0x1402 -> data.getShort(base + 2 * c);
        case 0x140A -> (float) data.getDouble(base + 8 * c);
        default -> data.getFloat(base + 4 * c);
      };
    }
  }

  /**
   * A vertex array object's state (GL 3.0 / APPLE_vertex_array_object): the client arrays and their pointers, the generic
   * arrays, their pointers and divisors, and the element buffer. Name 0 is the default one. A path that sets pointers
   * while another mod's vertex array is bound writes into that mod's object, which the fuzz sees in {@link #env}.
   */
  static final class Vao {
    final Set<String> clientOn = new TreeSet<>();
    final Map<String, Pointer> pointers = new HashMap<>();
    final Set<Integer> attribOn = new TreeSet<>();
    final Map<Integer, Attrib> attribPointers = new HashMap<>();
    final Map<Integer, Integer> divisors = new TreeMap<>();
    int elementBuffer;

    String describe() {
      return "client " + clientOn + " " + new TreeMap<>(pointers).values().stream().map(Pointer::source).toList() + " generic " + attribOn + " "
          + new TreeMap<>(attribPointers).values().stream().map(Attrib::source).toList() + " divisors " + divisors + " elements " + elementBuffer;
    }
  }

  private static final Map<Integer, Vao> vaos = new HashMap<>();
  private static Vao vao;
  /** The bound vertex array object (0: the default). */
  public static int vertexArray;
  private static Set<String> clientOn;
  private static Map<String, Pointer> pointers;
  private static int clientActive = 0x84C0;

  public static void bindVertexArray(int id) {
    vertexArray = id;
    vao = vaos.computeIfAbsent(id, k -> new Vao());
    clientOn = vao.clientOn;
    pointers = vao.pointers;
    attribOn = vao.attribOn;
    attribPointers = vao.attribPointers;
  }

  public static int elementBuffer() { return vao.elementBuffer; }

  public static void elementBuffer(int id) { vao.elementBuffer = id; }

  /** The fill mode set by glPolygonMode (front and back alike; 0x1B02 GL_FILL). */
  public static int polygonMode = 0x1B02;

  // Client array state isn't compiled into display lists (GL executes it at once), so these never go through op().
  public static void clientActive(int unit) { clientActive = unit; }

  private static String clientName(int cap) {
    return switch (cap) {
      case 0x8074 -> "pos";
      case 0x8075 -> "normal";
      case 0x8076 -> "color";
      case 0x8078 -> clientActive == 0x84C1 ? "light" : clientActive == 0x84C0 ? "uv" : "uv" + (clientActive - 0x84C0);
      default -> "other";
    };
  }

  /** Prints client-array changes and array draws (debugging a comparison; -PbadlionDiff.trace=true). */
  public static boolean trace = Boolean.getBoolean("badlionDiff.trace");

  public static void clientState(int cap, boolean on) {
    if (trace) System.out.println("    gl clientState " + Integer.toHexString(cap) + " " + on + " (unit " + Integer.toHexString(clientActive) + ")");
    if (on) clientOn.add(clientName(cap));
    else clientOn.remove(clientName(cap));
  }

  /**
   * A client-memory pointer. LWJGL 2 refuses one while an array buffer is bound ("Cannot use Buffers when Array Buffer
   * Object is enabled"), as here.
   */
  public static void pointer(String which, int size, int type, int stride, Buffer data) {
    int buffer = org.lwjgl.opengl.GL15.binding(0x8894);
    if (buffer != 0) throw new IllegalStateException(which + " pointer into client memory with array buffer " + buffer + " bound");
    pointer(which, size, type, stride, data, "client");
  }

  /** A pointer from {@code source} (client memory, or a buffer at an offset: GL15.pointer). */
  public static void pointer(String which, int size, int type, int stride, Buffer data, String source) {
    ByteBuffer bytes = asBytes(data);
    String name = which.equals("uv") ? clientActive == 0x84C1 ? "light" : clientActive == 0x84C0 ? "uv" : "uv" + (clientActive - 0x84C0) : which;
    pointers.put(name, new Pointer(size, type, stride, bytes, name + "=" + source));
  }

  private static ByteBuffer asBytes(Buffer data) {
    ByteBuffer b;
    if (data instanceof ByteBuffer bb) b = bb.duplicate().order(bb.order());
    else if (data instanceof FloatBuffer fb) {
      b = ByteBuffer.allocate(fb.remaining() * 4).order(ByteOrder.nativeOrder());
      for (int i = fb.position(); i < fb.limit(); i++) b.putFloat(fb.get(i));
      b.flip();
    } else if (data instanceof IntBuffer ib) {
      b = ByteBuffer.allocate(ib.remaining() * 4).order(ByteOrder.nativeOrder());
      for (int i = ib.position(); i < ib.limit(); i++) b.putInt(ib.get(i));
      b.flip();
    } else if (data instanceof ShortBuffer sb) {
      b = ByteBuffer.allocate(sb.remaining() * 2).order(ByteOrder.nativeOrder());
      for (int i = sb.position(); i < sb.limit(); i++) b.putShort(sb.get(i));
      b.flip();
    } else throw new IllegalArgumentException("buffer " + data);
    return b;
  }

  /** glDrawArrays / glDrawElements: the enabled arrays' values at each index (snapshotted, as a display list would). */
  public static void drawArrays(int primitive, int first, int count) {
    int[] idx = new int[count];
    for (int i = 0; i < count; i++) idx[i] = first + i;
    drawIndexed(primitive, idx);
  }

  /**
   * The enabled arrays' values at each index are read now (GL dereferences client arrays when the call is made, also into
   * a display list); attributes without an array take the current value when the draw executes.
   */
  public static void drawIndexed(int primitive, int[] indices) {
    if (state.program != 0 && skinProgram(state.program)) {
      skinDraw(primitive, indices);
      return;
    }
    if (state.program != 0 && !clientOn.contains("pos")) { // a vertex program fed by generic arrays only
      programDraw(primitive, indices, 1);
      return;
    }
    // An enabled array GL reads without a pointer set reads whatever memory it last pointed at (another mod's).
    for (String a : clientOn)
      if (!pointers.containsKey(a)) throw new IllegalStateException("array draw reads the " + a + " array, enabled with no pointer set");
    if (trace) System.out.println("    gl draw " + primitive + " x" + indices.length + " arrays " + clientOn + " pointers " + pointers.keySet() + " colour " + Arrays.toString(state.color));
    Pointer pos = clientOn.contains("pos") ? pointers.get("pos") : null;
    if (pos == null) throw new IllegalStateException("array draw without a vertex array");
    Pointer t = clientOn.contains("uv") ? pointers.get("uv") : null, n = clientOn.contains("normal") ? pointers.get("normal") : null;
    Pointer c = clientOn.contains("color") ? pointers.get("color") : null, l = clientOn.contains("light") ? pointers.get("light") : null;
    int count = indices.length;
    float[][] p = new float[count][], uvs = t == null ? null : new float[count][], ns = n == null ? null : new float[count][];
    float[][] cs = c == null ? null : new float[count][], ls = l == null ? null : new float[count][];
    for (int k = 0; k < count; k++) {
      int i = indices[k];
      float w = pos.size > 3 ? pos.get(i, 3) : 1;
      p[k] = new float[] {pos.get(i, 0) / w, pos.get(i, 1) / w, pos.size > 2 ? pos.get(i, 2) / w : 0};
      if (uvs != null) uvs[k] = new float[] {t.get(i, 0), t.get(i, 1)};
      if (ns != null) {
        float s = n.type == 0x1400 ? 127f : 1f;
        ns[k] = new float[] {n.get(i, 0) / s, n.get(i, 1) / s, n.get(i, 2) / s};
      }
      if (cs != null) cs[k] = new float[] {c.get(i, 0), c.get(i, 1), c.get(i, 2), c.size > 3 ? c.get(i, 3) : 1};
      if (ls != null) ls[k] = new float[] {l.get(i, 0), l.get(i, 1)};
    }
    op(() -> {
      List<Vertex> vs = new ArrayList<>(count);
      for (int k = 0; k < count; k++) {
        float[] q = p[k], u = uvs == null ? uv : uvs[k], nn = ns == null ? normal : ns[k];
        float[] rgba = cs == null ? state.color.clone() : cs[k], lm = ls == null ? state.lightmap : ls[k];
        vs.add(new Vertex(q[0], q[1], q[2], u[0], u[1], nn[0], nn[1], nn[2], rgba, lm[0], lm[1]));
      }
      emit(primitive, vs, "array");
    });
  }

  /** Set while GL15 draws from the element buffer (its indices come in as a Buffer too). */
  public static boolean fromElementBuffer;

  public static void drawElements(int primitive, Buffer indices) {
    if (vao.elementBuffer != 0 && !fromElementBuffer)
      throw new IllegalStateException("glDrawElements from client memory with element buffer " + vao.elementBuffer + " bound");
    int[] idx;
    if (indices instanceof IntBuffer ib) {
      idx = new int[ib.remaining()];
      for (int i = 0; i < idx.length; i++) idx[i] = ib.get(ib.position() + i);
    } else if (indices instanceof ShortBuffer sb) {
      idx = new int[sb.remaining()];
      for (int i = 0; i < idx.length; i++) idx[i] = sb.get(sb.position() + i) & 0xFFFF;
    } else if (indices instanceof ByteBuffer bb) {
      idx = new int[bb.remaining()];
      for (int i = 0; i < idx.length; i++) idx[i] = bb.get(bb.position() + i) & 0xFF;
    } else throw new IllegalArgumentException("indices " + indices);
    drawIndexed(primitive, idx);
  }

  // ---- stage 19: the GPU MD5 path's program draws ----

  /** Generic attribute arrays: per index its pointer (into a buffer snapshot) and whether it's enabled. */
  record Attrib(int size, int type, boolean normalized, int stride, ByteBuffer data, String source) {
    float get(int vertex, int c) {
      int width = size * (type == 0x1406 ? 4 : type == 0x1402 ? 2 : 1);
      int base = data.position() + vertex * (stride == 0 ? width : stride);
      return switch (type) {
        case 0x1401 -> normalized ? (data.get(base + c) & 0xFF) / 255f : data.get(base + c) & 0xFF;
        case 0x1402 -> data.getShort(base + 2 * c);
        default -> data.getFloat(base + 4 * c);
      };
    }
  }

  private static Map<Integer, Attrib> attribPointers;
  private static Set<Integer> attribOn;
  private static final Map<Integer, Map<String, Integer>> attribLocations = new HashMap<>();
  /** Raw uniform values per program and location (the comparisons keep the formatted ones in the state). */
  private static final Map<Integer, Map<Integer, float[]>> rawUniforms = new HashMap<>();
  private static final Map<Integer, blcosmetics.render.Glsl> glsl = new HashMap<>();
  /** Vertices run through the skinning program's GLSL source, as a check on the Java evaluation below. */
  public static long glslChecked;

  /**
   * glGetAttribLocation: a location bound with glBindAttribLocation, else the next free one for an attribute the program's
   * source declares (as a driver assigns them), else -1.
   */
  public static int attribLocation(int program, String name) {
    Map<String, Integer> at = attribLocations.computeIfAbsent(program, k -> new HashMap<>());
    Integer bound = at.get(name);
    if (bound != null) return bound;
    if (!java.util.regex.Pattern.compile("attribute\\s+\\w+\\s+" + name + "\\s*;").matcher(source(program)).find()) return -1;
    int free = 0;
    while (at.containsValue(free)) free++;
    at.put(name, free);
    return free;
  }

  public static void bindAttrib(int program, int index, String name) {
    attribLocations.computeIfAbsent(program, k -> new HashMap<>()).put(name, index);
  }

  public static void attribArray(int index, boolean on) {
    if (on) attribOn.add(index);
    else attribOn.remove(index);
  }

  public static void attribPointer(int index, int size, int type, boolean normalized, int stride, ByteBuffer data, String source) {
    attribPointers.put(index, new Attrib(size, type, normalized, stride, data, index + "=" + source));
  }

  /** glVertexAttribPointer into client memory: refused while an array buffer is bound, as LWJGL 2 does. */
  public static void attribPointer(int index, int size, int type, boolean normalized, int stride, Buffer data) {
    int buffer = org.lwjgl.opengl.GL15.binding(0x8894);
    if (buffer != 0) throw new IllegalStateException("attribute " + index + " pointer into client memory with array buffer " + buffer + " bound");
    attribPointer(index, size, type, normalized, stride, asBytes(data), "client");
  }

  public static void attribDivisor(int index, int divisor) {
    if (divisor == 0) vao.divisors.remove(index);
    else vao.divisors.put(index, divisor);
  }

  /**
   * A draw through a vertex program fed by generic arrays (the stage 19 particles, the emote meshes, the glow's quad):
   * recorded as the values of every enabled generic array at each index of each instance ({@link #drawAttribs}), no
   * fixed-function vertices. An enabled array without a pointer is reported, as for client arrays.
   */
  static void programDraw(int primitive, int[] indices, int instances) {
    List<Float> values = new ArrayList<>();
    for (int i : attribOn) if (!attribPointers.containsKey(i)) throw new IllegalStateException("program draw reads generic array " + i + ", enabled with no pointer set");
    for (int inst = 0; inst < instances; inst++)
      for (int idx : indices)
        for (int i : attribOn) {
          Attrib a = attribPointers.get(i);
          int d = vao.divisors.getOrDefault(i, 0), at = d == 0 ? idx : inst / d;
          for (int c = 0; c < a.size(); c++) values.add(a.get(at, c));
        }
    float[] out = new float[values.size()];
    for (int k = 0; k < out.length; k++) out[k] = values.get(k);
    op(() -> add(new Draw(primitive, top(MODELVIEW), top(PROJECTION), top(TEXTURE), state.copy(), List.of()), out, "program"));
  }

  /** glDrawElementsInstanced from the bound element buffer. */
  public static void drawElementsInstanced(int primitive, int[] indices, int instances) {
    if (state.program == 0) throw new IllegalStateException("instanced draw without a program");
    programDraw(primitive, indices, instances);
  }

  public static void raw(int location, float[] v) {
    if (state.program != 0) rawUniforms.computeIfAbsent(state.program, k -> new HashMap<>()).put(location, v);
  }

  private static String source(int program) {
    StringBuilder b = new StringBuilder();
    for (int s : attached.getOrDefault(program, List.of())) b.append(shaderSource.getOrDefault(s, ""));
    return b.toString();
  }

  /** The mod's MD5 skinning program ({@code Md5Gpu}): a vertex-only program with the bones array and weight attributes. */
  private static boolean skinProgram(int program) {
    String src = source(program);
    return src.contains("uniform vec4 bones[") && src.contains("attribute vec4 ja;");
  }

  /**
   * One draw of the skinning program, recorded as the fixed-function draw it stands for: each vertex skinned here from
   * the attribute arrays and the bones uniform (written from the shader's GLSL, independently of the mod's code: the
   * weights in order, {@code (pos + R w) * bias} and {@code R awk * bias} summed), its colour and lightmap coordinate the
   * {@code color} and {@code light} uniforms, the state without the program. Every 37th vertex also runs the GLSL source
   * itself ({@code blcosmetics.render.Glsl}, identity matrices, unlit), which must place it where this does.
   */
  private static void skinDraw(int primitive, int[] indices) {
    int program = state.program;
    Map<String, Integer> at = attribLocations.getOrDefault(program, Map.of());
    Map<Integer, float[]> u = rawUniforms.getOrDefault(program, Map.of());
    Map<Integer, String> names = uniformNames.getOrDefault(program, Map.of());
    java.util.function.Function<String, float[]> uniform = n -> {
      for (Map.Entry<Integer, String> e : names.entrySet()) if (e.getValue().equals(n)) return u.get(e.getKey());
      return null;
    };
    float[] bones = uniform.apply("bones"), color = uniform.apply("color"), light = uniform.apply("light");
    if (bones == null || color == null || light == null) throw new IllegalStateException("skinning draw without its uniforms");
    java.util.function.Function<String, Attrib> attrib = n -> {
      Integer i = at.get(n);
      if (i == null || !attribOn.contains(i)) throw new IllegalStateException("skinning draw without attribute " + n);
      return attribPointers.get(i);
    };
    Attrib[] w = new Attrib[8];
    for (int k = 0; k < 8; k++) w[k] = attrib.apply("w" + k);
    Attrib ja = attrib.apply("ja"), jb = attrib.apply("jb"), awk = attrib.apply("awk"), uv = attrib.apply("uv");
    List<Vertex> vs = new ArrayList<>(indices.length);
    for (int idx : indices) {
      float px = 0, py = 0, pz = 0, nx = 0, ny = 0, nz = 0;
      float ax = awk.get(idx, 0), ay = awk.get(idx, 1), az = awk.get(idx, 2);
      for (int k = 0; k < 8; k++) {
        float j = (k < 4 ? ja : jb).get(idx, k % 4);
        if (j < 0) continue;
        int b = (int) (j + 0.5f) * 12;
        float x = w[k].get(idx, 0), y = w[k].get(idx, 1), z = w[k].get(idx, 2), f = w[k].get(idx, 3);
        px += (bones[b + 3] + (bones[b] * x + bones[b + 1] * y + bones[b + 2] * z)) * f;
        py += (bones[b + 7] + (bones[b + 4] * x + bones[b + 5] * y + bones[b + 6] * z)) * f;
        pz += (bones[b + 11] + (bones[b + 8] * x + bones[b + 9] * y + bones[b + 10] * z)) * f;
        nx += (bones[b] * ax + bones[b + 1] * ay + bones[b + 2] * az) * f;
        ny += (bones[b + 4] * ax + bones[b + 5] * ay + bones[b + 6] * az) * f;
        nz += (bones[b + 8] * ax + bones[b + 9] * ay + bones[b + 10] * az) * f;
      }
      if (idx % 37 == 0) checkGlsl(program, idx, w, ja, jb, awk, uv, bones, color, light, px, py, pz);
      vs.add(new Vertex(px, py, pz, uv.get(idx, 0), uv.get(idx, 1), nx, ny, nz, color.clone(), light[0], light[1]));
    }
    State s = state.copy();
    s.program = 0;
    s.uniforms.keySet().removeIf(k -> k.startsWith(programName(program) + "/"));
    add(new Draw(primitive, top(MODELVIEW), top(PROJECTION), top(TEXTURE), s, vs), null, "program");
  }

  private static void checkGlsl(int program, int idx, Attrib[] w, Attrib ja, Attrib jb, Attrib awk, Attrib uv, float[] bones,
                                float[] color, float[] light, float px, float py, float pz) {
    blcosmetics.render.Glsl g = glsl.computeIfAbsent(program, p -> new blcosmetics.render.Glsl(source(p)));
    Map<String, float[]> v = new HashMap<>();
    for (int k = 0; k < 8; k++) v.put("w" + k, new float[] {w[k].get(idx, 0), w[k].get(idx, 1), w[k].get(idx, 2), w[k].get(idx, 3)});
    v.put("ja", new float[] {ja.get(idx, 0), ja.get(idx, 1), ja.get(idx, 2), ja.get(idx, 3)});
    v.put("jb", new float[] {jb.get(idx, 0), jb.get(idx, 1), jb.get(idx, 2), jb.get(idx, 3)});
    v.put("awk", new float[] {awk.get(idx, 0), awk.get(idx, 1), awk.get(idx, 2)});
    v.put("uv", new float[] {uv.get(idx, 0), uv.get(idx, 1)});
    v.put("bones", bones.clone()); // the joints uploaded: the shader only reads those
    v.put("color", color.clone());
    v.put("light", light.clone());
    v.put("lit", new float[4]);
    v.put("normals", new float[] {1, 0});
    v.put("p", new float[3]);
    v.put("n", new float[3]);
    double[] id = identity();
    float[] idf = new float[16];
    for (int i = 0; i < 16; i++) idf[i] = (float) id[i];
    for (String m : new String[] {"gl_ModelViewMatrix", "gl_ProjectionMatrix", "gl_TextureMatrix_0", "gl_TextureMatrix_1"}) v.put(m, idf.clone());
    v.put("gl_NormalMatrix", new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1});
    for (String o : new String[] {"gl_Position", "gl_FrontColor", "gl_BackColor", "gl_TexCoord_0", "gl_TexCoord_1"}) v.put(o, new float[4]);
    v.put("gl_FogFragCoord", new float[1]);
    g.run(v, null);
    float[] q = v.get("gl_Position");
    float[] want = {px, py, pz};
    for (int k = 0; k < 3; k++)
      if (Math.abs(q[k] - want[k]) > 1e-5f * Math.max(1, Math.abs(want[k])))
        throw new IllegalStateException("skinning GLSL places vertex " + idx + " at " + Arrays.toString(q) + ", the evaluation at " + Arrays.toString(want));
    float[] c = v.get("gl_FrontColor");
    for (int k = 0; k < 4; k++)
      if (c[k] != Math.max(0, Math.min(1, color[k]))) throw new IllegalStateException("skinning GLSL colour " + Arrays.toString(c) + " vs " + Arrays.toString(color));
    glslChecked++;
  }

  // ---- display lists ----

  private static final Map<Integer, List<Runnable>> lists = new HashMap<>();
  private static List<Runnable> compiling;
  private static int nextList = 1;

  /** Runs a GL operation now, or records it into the display list being compiled. */
  private static void op(Runnable r) {
    if (compiling != null) compiling.add(r);
    else r.run();
  }

  public static int genLists(int range) {
    int first = nextList;
    nextList += range;
    return first;
  }

  public static void newList(int list) {
    compiling = new ArrayList<>();
    lists.put(list, compiling);
  }

  public static void endList() { compiling = null; }

  public static void callList(int list) {
    op(() -> {
      for (Runnable r : lists.getOrDefault(list, List.of())) r.run();
    });
  }

  public static void deleteLists(int list, int range) {
    for (int i = list; i < list + range; i++) lists.remove(i);
  }

  public static boolean isCompiling() { return compiling != null; }

  // ---- reset ----

  /** Identity matrices, default state, no draws (display lists and textures survive, as in a GL context). */
  /**
   * The GL state a draw sequence leaves for whatever draws next (audit 6 H2): matrix mode, the three stack depths, the
   * texture matrix, every capability and function, the colour, the active unit, the texture bound on each unit (by
   * name), the textured units and the program.
   */
  public static String endState() {
    StringBuilder b = new StringBuilder();
    b.append("matrixMode=").append(Integer.toHexString(mode));
    b.append(" depths=").append(depth(MODELVIEW)).append('/').append(depth(PROJECTION)).append('/').append(depth(TEXTURE));
    double[] t = top(TEXTURE);
    b.append(" texMatrix=");
    for (double v : t) b.append(String.format("%.5f,", v));
    State st = state;
    b.append(" caps=").append(st.enabled).append(" cull=").append(Integer.toHexString(st.cullFace)).append('/').append(Integer.toHexString(st.frontFace));
    b.append(" blend=").append(st.blendSrc).append(',').append(st.blendDst).append(',').append(st.blendSrcA).append(',').append(st.blendDstA);
    b.append(" alpha=").append(Integer.toHexString(st.alphaFunc)).append('@').append(st.alphaRef);
    b.append(" depth=").append(Integer.toHexString(st.depthFunc)).append(" depthMask=").append(st.depthMask);
    b.append(" shade=").append(Integer.toHexString(st.shadeModel)).append(" program=").append(st.program);
    b.append(String.format(" color=%.4f,%.4f,%.4f,%.4f", st.color[0], st.color[1], st.color[2], st.color[3]));
    b.append(" active=").append(Integer.toHexString(st.activeTexture)).append(" textured=").append(st.textured);
    b.append(" textures={");
    for (java.util.Map.Entry<Integer, Integer> e : st.textures.entrySet()) b.append(Integer.toHexString(e.getKey())).append('=').append(name(e.getValue())).append(';');
    return b.append('}').toString();
  }

  // ---- shaders (audit 6 H4) ----

  /**
   * Programs: the cosmetic effect programs (cape 891's cloakFX, shield 250's and bandana 345's shieldFX/bandanaFX:
   * Badlion's {@code aDZ.buS}/{@code aDD.buS}, the mod's {@code FxShaders.cloak/item}) compile as on a Mac's legacy GL 2.1
   * context, a stage when its {@code #version} is 120 or lower, and so do the mod's stage 19 vertex programs
   * ({@code GpuPrograms.link}: MD5 skinning, evaluated as {@link #skinDraw}); every other program still fails to build
   * (the menus' shader renderer {@code gI}, Badlion's own {@code #version 150} GPU skinning), so those paths stay on the
   * fixed-function draws the other comparisons cover. A program is named by its stages' source text, so the same GLSL on
   * both sides is the same program.
   */
  private static final Map<Integer, String> shaderSource = new HashMap<>();
  private static final Map<Integer, List<Integer>> attached = new HashMap<>();
  private static final Map<Integer, String> programNames = new HashMap<>();
  private static final Map<Integer, Map<Integer, String>> uniformNames = new HashMap<>();
  private static int nextShader = 1;

  public static int createShader() { return nextShader++; }

  public static int createProgram() {
    int id = nextShader++;
    attached.put(id, new ArrayList<>());
    return id;
  }

  public static void shaderSource(int shader, CharSequence source) { shaderSource.put(shader, source.toString()); }

  /** The effect programs' builders, class#method: Badlion's {@code buS} getters, the mod's {@code FxShaders.cloak/item}. */
  private static final Set<String> FX_BUILDERS = Set.of("net.badlion.a.aDD#buS", "net.badlion.a.aDZ#buS",
      "blcosmetics.render.FxShaders#cloak", "blcosmetics.render.FxShaders#item", "blcosmetics.render.GpuPrograms#link");

  /**
   * Set by the dirty-state fuzz (DiffGlState): the emote program ({@code SkinShader}) and the beam glow's blur and combine
   * programs compile too, their draws recorded as program draws.
   */
  public static boolean fuzzPrograms;

  /** Whether an effect program's builder is on the stack (see the class comment above). */
  private static boolean fxBuilder() {
    return StackWalker.getInstance().walk(f -> f.anyMatch(x -> FX_BUILDERS.contains(x.getClassName() + "#" + x.getMethodName())
        || fuzzPrograms && (x.getClassName().equals("blcosmetics.emote.SkinShader") || x.getClassName().equals("blcosmetics.render.BeamGlow"))));
  }

  public static boolean compiles(int shader) {
    if (!fxBuilder()) return false;
    String src = shaderSource.getOrDefault(shader, "");
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("#version\\s+(\\d+)").matcher(src);
    return !m.find() || Integer.parseInt(m.group(1)) <= 120;
  }

  public static void attach(int program, int shader) { attached.computeIfAbsent(program, k -> new ArrayList<>()).add(shader); }

  public static boolean links(int program) {
    List<Integer> stages = attached.getOrDefault(program, List.of());
    if (stages.isEmpty()) return false;
    for (int s : stages) if (!compiles(s)) return false;
    List<String> src = new ArrayList<>();
    for (int s : stages) src.add(shaderSource.getOrDefault(s, ""));
    Collections.sort(src);
    programNames.put(program, "glsl#" + Integer.toHexString(String.join("\n----\n", src).hashCode()));
    return true;
  }

  /** A program's comparable name: its GLSL's hash, or "none"/"#id". */
  public static String programName(int program) {
    return program == 0 ? "none" : programNames.getOrDefault(program, "#" + program);
  }

  public static int uniformLocation(int program, CharSequence name) {
    Map<Integer, String> names = uniformNames.computeIfAbsent(program, k -> new HashMap<>());
    for (Map.Entry<Integer, String> e : names.entrySet()) if (e.getValue().contentEquals(name)) return e.getKey();
    int loc = names.size();
    names.put(loc, name.toString());
    return loc;
  }

  /** {@code glUniform*} on the bound program: recorded by the program's name and the uniform's. */
  public static void uniform(int location, String value) {
    op(() -> {
      if (location < 0 || state.program == 0) return;
      String u = uniformNames.getOrDefault(state.program, Map.of()).getOrDefault(location, "@" + location);
      state.uniforms.put(programName(state.program) + "/" + u, value);
    });
  }

  public static void reset() {
    stacks.clear();
    mode = MODELVIEW;
    state = new State();
    attribs.clear();
    draws.clear();
    vaos.clear();
    bindVertexArray(0);
    org.lwjgl.opengl.GL15.resetBinding();
    clientActive = 0x84C0;
    polygonMode = 0x1B02;
    drawEnvs.clear();
    drawAttribs.clear();
    begun = -1;
    normal = new float[] {0, 0, 1};
    uv = new float[] {0, 0};
    compiling = null;
  }

  static { reset(); }
}
