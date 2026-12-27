package blcosmetics.render;

import java.util.*;
import java.util.function.BiFunction;

/**
 * Copied from the Dawn mod's dawnDiff ({@code dawncosmetics.diff.shared.Glsl}) for the stage 19 GPU tests and
 * badlionDiff's skinning check; changed only in the package and one added built-in ({@code floor}). Its original description: a small GLSL 1.20 interpreter for {@code Raster}: enough of the language for Dawn's full-screen post shaders
 * ({@code feather_blit}, {@code feather_thumbnail_*}, {@code feather_dual_blur_*} after {@code qD.tn.lw}'s macros):
 * the preprocessor's {@code #define} (object- and function-like), globals ({@code uniform}/{@code attribute}/
 * {@code varying}), user functions with by-value parameters, {@code if}/{@code else}, {@code return}, declarations,
 * (compound) assignment to variables and swizzles, arithmetic with scalar broadcast, comparisons, swizzles, vector
 * constructors and a few built-ins. Values are float vectors (ints and bools as floats, samplers as their unit). Anything
 * else throws, so an unsupported shader fails loudly instead of being misread.
 */
public final class Glsl {
  /** {@code texture2D}: sampler unit and coordinate to RGBA. */
  public interface Sampler {
    float[] sample(int unit, float u, float v);
  }

  private final Map<String, Fn> functions = new HashMap<>();
  /** Global declarations: name → declared type. */
  public final Map<String, String> globals = new LinkedHashMap<>();
  /** Globals' qualifiers: name → uniform/attribute/varying. */
  public final Map<String, String> qualifiers = new HashMap<>();

  private record Fn(String type, List<String> params, Stmt body) {}

  public Glsl(String source) {
    tokens = preprocess(source);
    while (pos < tokens.size()) topLevel();
  }

  /** Runs {@code main} with these globals (inputs in, outputs read back from the same map). */
  public void run(Map<String, float[]> vars, Sampler sampler) {
    Ctx c = new Ctx(vars, sampler);
    call(c, "main", List.of());
  }

  // ---- preprocessor and tokens ----

  private final List<String> tokens;
  private int pos;

  private static List<String> preprocess(String src) {
    src = src.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\n]*", "");
    // Fixed-function built-ins as plain names: gl_LightSource[0].diffuse -> gl_LightSource_0_diffuse,
    // gl_FrontMaterial.ambient -> gl_FrontMaterial_ambient, gl_TextureMatrix[1] -> gl_TextureMatrix_1, gl_TexCoord[0] -> ...
    src = src.replaceAll("\\b(gl_LightSource)\\[(\\d)\\]\\.(\\w+)", "$1_$2_$3")
        .replaceAll("\\b(gl_FrontMaterial|gl_LightModel)\\.(\\w+)", "$1_$2")
        .replaceAll("\\b(gl_TextureMatrix|gl_TexCoord)\\[(\\d)\\]", "$1_$2");
    Map<String, List<String>> params = new HashMap<>();
    Map<String, List<String>> bodies = new HashMap<>();
    List<String> out = new ArrayList<>();
    for (String line : src.split("\n")) {
      String t = line.trim();
      if (t.startsWith("#")) {
        if (t.startsWith("#version")) continue;
        if (!t.startsWith("#define")) throw new IllegalArgumentException("glsl: directive " + t);
        String rest = t.substring(7).trim();
        int i = 0;
        while (i < rest.length() && (Character.isLetterOrDigit(rest.charAt(i)) || rest.charAt(i) == '_')) i++;
        String name = rest.substring(0, i);
        List<String> ps = null;
        if (i < rest.length() && rest.charAt(i) == '(') {
          int close = rest.indexOf(')', i);
          ps = new ArrayList<>();
          for (String p : rest.substring(i + 1, close).split(",")) if (!p.isBlank()) ps.add(p.trim());
          i = close + 1;
        }
        params.put(name, ps);
        bodies.put(name, lex(rest.substring(i)));
        continue;
      }
      out.addAll(lex(line));
    }
    return expand(out, params, bodies, 0);
  }

  private static List<String> expand(List<String> in, Map<String, List<String>> params, Map<String, List<String>> bodies, int depth) {
    if (depth > 16) throw new IllegalArgumentException("glsl: macro recursion");
    List<String> out = new ArrayList<>();
    boolean changed = false;
    for (int i = 0; i < in.size(); i++) {
      String t = in.get(i);
      if (!bodies.containsKey(t)) {
        out.add(t);
        continue;
      }
      changed = true;
      List<String> ps = params.get(t);
      if (ps == null) {
        out.addAll(bodies.get(t));
        continue;
      }
      if (i + 1 >= in.size() || !in.get(i + 1).equals("(")) throw new IllegalArgumentException("glsl: macro " + t + " without arguments");
      List<List<String>> args = new ArrayList<>();
      List<String> cur = new ArrayList<>();
      int d = 0, j = i + 2;
      for (; ; j++) {
        String a = in.get(j);
        if (a.equals("(")) d++;
        if (a.equals(")") && d-- == 0) break;
        if (a.equals(",") && d == 0) {
          args.add(cur);
          cur = new ArrayList<>();
        } else cur.add(a);
      }
      if (!cur.isEmpty() || !args.isEmpty()) args.add(cur);
      for (String b : bodies.get(t)) {
        int k = ps.indexOf(b);
        if (k >= 0) out.addAll(args.get(k));
        else out.add(b);
      }
      i = j;
    }
    return changed ? expand(out, params, bodies, depth + 1) : out;
  }

  private static List<String> lex(String s) {
    List<String> out = new ArrayList<>();
    int i = 0;
    while (i < s.length()) {
      char c = s.charAt(i);
      if (Character.isWhitespace(c)) {
        i++;
      } else if (Character.isLetter(c) || c == '_') {
        int j = i;
        while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_')) j++;
        out.add(s.substring(i, j));
        i = j;
      } else if (Character.isDigit(c) || c == '.' && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1))) {
        int j = i;
        while (j < s.length() && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.' || s.charAt(j) == 'e'
            || (s.charAt(j) == '-' || s.charAt(j) == '+') && s.charAt(j - 1) == 'e')) j++;
        out.add(s.substring(i, j));
        i = j;
      } else {
        String two = i + 1 < s.length() ? s.substring(i, i + 2) : "";
        if (List.of("+=", "-=", "*=", "/=", "==", "!=", "<=", ">=", "&&", "||").contains(two)) {
          out.add(two);
          i += 2;
        } else {
          out.add(String.valueOf(c));
          i++;
        }
      }
    }
    return out;
  }

  private String peek() {
    return pos < tokens.size() ? tokens.get(pos) : "";
  }

  private String next() {
    return tokens.get(pos++);
  }

  private void expect(String t) {
    if (!next().equals(t)) throw new IllegalArgumentException("glsl: expected " + t + " near token " + (pos - 1) + ": " + tokens.subList(Math.max(0, pos - 5), Math.min(tokens.size(), pos + 5)));
  }

  private static final Set<String> TYPES = Set.of("void", "float", "int", "bool", "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4", "sampler2D",
      "mat3", "mat4");

  /** Global arrays (uniform vec4 u[N]): name → element size. Indexing one yields that element. */
  public final Map<String, Integer> arrays = new HashMap<>();

  private static int size(String type) {
    return switch (type) {
      case "vec2", "ivec2" -> 2;
      case "vec3", "ivec3" -> 3;
      case "vec4", "ivec4" -> 4;
      case "float", "int", "bool", "sampler2D" -> 1;
      case "mat3" -> 9;
      case "mat4" -> 16;
      default -> throw new IllegalArgumentException("glsl: type " + type);
    };
  }

  // ---- parser ----

  private void topLevel() {
    String q = null;
    if (Set.of("uniform", "attribute", "varying", "const").contains(peek())) q = next();
    String type = next();
    if (!TYPES.contains(type)) throw new IllegalArgumentException("glsl: type " + type);
    String name = next();
    if (q == null && peek().equals("(")) {
      next();
      List<String> ps = new ArrayList<>();
      while (!peek().equals(")")) {
        if (Set.of("out", "inout").contains(peek())) throw new IllegalArgumentException("glsl: out parameters");
        if (peek().equals("in")) next();
        if (peek().equals("void")) {
          next();
          continue;
        }
        next(); // type
        ps.add(next());
        if (peek().equals(",")) next();
      }
      expect(")");
      functions.put(name, new Fn(type, ps, block()));
      return;
    }
    if (peek().equals("=")) throw new IllegalArgumentException("glsl: initialised global " + name);
    if (peek().equals("[")) { // a global array: its size is the element count times the element's
      next();
      int n = Integer.parseInt(next());
      expect("]");
      arrays.put(name, size(type));
      globals.put(name, type + "[" + n + "]");
      if (q != null) qualifiers.put(name, q);
      expect(";");
      return;
    }
    expect(";");
    globals.put(name, type);
    if (q != null) qualifiers.put(name, q);
  }

  /** A statement; returns normally, or throws {@link Return}. */
  private interface Stmt {
    void run(Ctx c);
  }

  private interface Expr {
    float[] eval(Ctx c);
  }

  private static final class Return extends RuntimeException {
    final float[] value;

    Return(float[] value) {
      super(null, null, false, false);
      this.value = value;
    }
  }

  private Stmt block() {
    expect("{");
    List<Stmt> body = new ArrayList<>();
    while (!peek().equals("}")) body.add(statement());
    expect("}");
    return c -> {
      c.scopes.push(new HashMap<>());
      try {
        for (Stmt s : body) s.run(c);
      } finally {
        c.scopes.pop();
      }
    };
  }

  private Stmt statement() {
    String t = peek();
    if (t.equals("{")) return block();
    if (t.equals("if")) {
      next();
      expect("(");
      Expr cond = expr();
      expect(")");
      Stmt then = statement(), otherwise = null;
      if (peek().equals("else")) {
        next();
        otherwise = statement();
      }
      Stmt e = otherwise;
      return c -> {
        if (cond.eval(c)[0] != 0) then.run(c);
        else if (e != null) e.run(c);
      };
    }
    if (t.equals("return")) {
      next();
      Expr v = peek().equals(";") ? null : expr();
      expect(";");
      return c -> {
        throw new Return(v == null ? null : v.eval(c));
      };
    }
    if (TYPES.contains(t) || t.equals("const")) {
      if (t.equals("const")) next();
      String type = next();
      List<Stmt> decls = new ArrayList<>();
      do {
        if (peek().equals(",")) next();
        String name = next();
        Expr init = null;
        if (peek().equals("=")) {
          next();
          init = expr();
        }
        Expr i = init;
        int n = size(type);
        decls.add(c -> c.scopes.peek().put(name, i == null ? new float[n] : resize(i.eval(c), n)));
      } while (peek().equals(","));
      expect(";");
      return c -> decls.forEach(d -> d.run(c));
    }
    if (Set.of("for", "while", "do", "discard", "break", "continue").contains(t)) throw new IllegalArgumentException("glsl: " + t);
    Expr e = expr();
    expect(";");
    return e::eval;
  }

  private Expr expr() {
    int start = pos;
    Expr lhs = or();
    String op = peek();
    if (!Set.of("=", "+=", "-=", "*=", "/=").contains(op)) return lhs;
    next();
    Expr rhs = expr();
    // The target: a name, optionally one swizzle.
    String name = tokens.get(start);
    String swizzle = pos > start + 2 && tokens.get(start + 1).equals(".") ? tokens.get(start + 2) : null;
    char o = op.charAt(0);
    return c -> {
      float[] v = rhs.eval(c);
      float[] cur = c.get(name);
      int[] idx = swizzle == null ? range(cur.length) : swizzleIndices(swizzle);
      float[] old = new float[idx.length];
      for (int k = 0; k < idx.length; k++) old[k] = cur[idx[k]];
      float[] nv = o == '=' ? resize(v, idx.length) : binary(o, old, v);
      for (int k = 0; k < idx.length; k++) cur[idx[k]] = nv[k];
      return nv;
    };
  }

  private Expr or() {
    Expr l = and();
    while (peek().equals("||")) {
      next();
      Expr a = l, b = and();
      l = c -> new float[] {a.eval(c)[0] != 0 || b.eval(c)[0] != 0 ? 1 : 0};
    }
    return l;
  }

  private Expr and() {
    Expr l = equality();
    while (peek().equals("&&")) {
      next();
      Expr a = l, b = equality();
      l = c -> new float[] {a.eval(c)[0] != 0 && b.eval(c)[0] != 0 ? 1 : 0};
    }
    return l;
  }

  private Expr equality() {
    Expr l = relational();
    while (peek().equals("==") || peek().equals("!=")) {
      boolean eq = next().equals("==");
      Expr a = l, b = relational();
      l = c -> new float[] {Arrays.equals(a.eval(c), b.eval(c)) == eq ? 1 : 0};
    }
    return l;
  }

  private Expr relational() {
    Expr l = additive();
    while (Set.of("<", ">", "<=", ">=").contains(peek())) {
      String op = next();
      Expr a = l, b = additive();
      l = c -> {
        float x = a.eval(c)[0], y = b.eval(c)[0];
        boolean r = switch (op) {
          case "<" -> x < y;
          case ">" -> x > y;
          case "<=" -> x <= y;
          default -> x >= y;
        };
        return new float[] {r ? 1 : 0};
      };
    }
    return l;
  }

  private Expr additive() {
    Expr l = multiplicative();
    while (peek().equals("+") || peek().equals("-")) {
      char op = next().charAt(0);
      Expr a = l, b = multiplicative();
      l = c -> binary(op, a.eval(c), b.eval(c));
    }
    return l;
  }

  private Expr multiplicative() {
    Expr l = unary();
    while (peek().equals("*") || peek().equals("/")) {
      char op = next().charAt(0);
      Expr a = l, b = unary();
      l = c -> binary(op, a.eval(c), b.eval(c));
    }
    return l;
  }

  private Expr unary() {
    if (peek().equals("-")) {
      next();
      Expr e = unary();
      return c -> {
        float[] v = e.eval(c).clone();
        for (int i = 0; i < v.length; i++) v[i] = -v[i];
        return v;
      };
    }
    if (peek().equals("!")) {
      next();
      Expr e = unary();
      return c -> new float[] {e.eval(c)[0] == 0 ? 1 : 0};
    }
    if (peek().equals("+")) next();
    return postfix();
  }

  private Expr postfix() {
    String first = peek();
    Expr e = primary();
    while (peek().equals(".") || peek().equals("[")) {
      if (next().equals("[")) { // an array element, or a matrix column
        Expr index = expr();
        expect("]");
        Expr base = e;
        Integer element = arrays.get(first);
        e = c -> {
          float[] v = base.eval(c);
          int n = element != null ? element : v.length == 16 ? 4 : v.length == 9 ? 3 : 1;
          int i = (int) index.eval(c)[0];
          if (i < 0 || (i + 1) * n > v.length) throw new IllegalArgumentException("glsl: index " + i + " out of range");
          return Arrays.copyOfRange(v, i * n, (i + 1) * n);
        };
        first = null;
        continue;
      }
      int[] idx = swizzleIndices(next());
      Expr base = e;
      e = c -> {
        float[] v = base.eval(c), r = new float[idx.length];
        for (int i = 0; i < idx.length; i++) r[i] = v[idx[i]];
        return r;
      };
    }
    return e;
  }

  private Expr primary() {
    String t = next();
    if (t.equals("(")) {
      Expr e = expr();
      expect(")");
      return e;
    }
    if (Character.isDigit(t.charAt(0)) || t.charAt(0) == '.') {
      float[] v = {Float.parseFloat(t)};
      return c -> v;
    }
    if (t.equals("true") || t.equals("false")) {
      float[] v = {t.equals("true") ? 1 : 0};
      return c -> v;
    }
    if (peek().equals("(")) {
      next();
      List<Expr> args = new ArrayList<>();
      while (!peek().equals(")")) {
        args.add(expr());
        if (peek().equals(",")) next();
      }
      expect(")");
      return c -> {
        List<float[]> vs = new ArrayList<>(args.size());
        for (Expr a : args) vs.add(a.eval(c));
        return call(c, t, vs);
      };
    }
    return c -> c.get(t);
  }

  // ---- evaluation ----

  private static final class Ctx {
    final Map<String, float[]> globals;
    final Glsl.Sampler sampler;
    final Deque<Map<String, float[]>> scopes = new ArrayDeque<>();

    Ctx(Map<String, float[]> globals, Glsl.Sampler sampler) {
      this.globals = globals;
      this.sampler = sampler;
    }

    float[] get(String name) {
      for (Map<String, float[]> s : scopes) {
        float[] v = s.get(name);
        if (v != null) return v;
      }
      float[] v = globals.get(name);
      if (v == null) throw new IllegalArgumentException("glsl: unknown variable " + name);
      return v;
    }
  }

  private float[] call(Ctx c, String name, List<float[]> args) {
    Fn f = functions.get(name);
    if (f != null) {
      Map<String, float[]> frame = new HashMap<>();
      for (int i = 0; i < f.params.size(); i++) frame.put(f.params.get(i), args.get(i).clone());
      Deque<Map<String, float[]>> saved = new ArrayDeque<>(c.scopes);
      c.scopes.clear();
      c.scopes.push(frame);
      try {
        f.body.run(c);
        return null;
      } catch (Return r) {
        return r.value;
      } finally {
        c.scopes.clear();
        c.scopes.addAll(saved);
      }
    }
    return switch (name) {
      case "texture2D" -> c.sampler.sample((int) args.get(0)[0], args.get(1)[0], args.get(1)[1]);
      case "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4", "float", "int", "bool" -> construct(name, args);
      case "max" -> zip(args.get(0), args.get(1), Math::max);
      case "min" -> zip(args.get(0), args.get(1), Math::min);
      case "abs" -> zip(args.get(0), args.get(0), (x, y) -> Math.abs(x));
      case "floor" -> zip(args.get(0), args.get(0), (x, y) -> (float) Math.floor(x)); // added for the particle shader
      case "sqrt" -> zip(args.get(0), args.get(0), (x, y) -> (float) Math.sqrt(x));
      case "pow" -> zip(args.get(0), args.get(1), (x, y) -> (float) Math.pow(x, y));
      case "clamp" -> zip(zip(args.get(0), args.get(1), Math::max), args.get(2), Math::min);
      case "length" -> {
        float s = 0;
        for (float x : args.get(0)) s += x * x;
        yield new float[] {(float) Math.sqrt(s)};
      }
      case "normalize" -> {
        float s = 0;
        for (float x : args.get(0)) s += x * x;
        float l = (float) Math.sqrt(s);
        float[] r = args.get(0).clone();
        for (int i = 0; i < r.length; i++) r[i] /= l;
        yield r;
      }
      case "dot" -> {
        float s = 0;
        for (int i = 0; i < args.get(0).length; i++) s += args.get(0)[i] * args.get(1)[i];
        yield new float[] {s};
      }
      default -> throw new IllegalArgumentException("glsl: function " + name);
    };
  }

  private static float[] construct(String type, List<float[]> args) {
    int n = size(type);
    List<Float> flat = new ArrayList<>();
    for (float[] a : args) for (float x : a) flat.add(x);
    float[] r = new float[n];
    for (int i = 0; i < n; i++) r[i] = flat.size() == 1 ? flat.get(0) : flat.get(i);
    if (type.startsWith("i") || type.equals("int")) for (int i = 0; i < n; i++) r[i] = (int) r[i];
    return r;
  }

  private static float[] zip(float[] a, float[] b, BiFunction<Float, Float, Float> f) {
    int n = Math.max(a.length, b.length);
    float[] r = new float[n];
    for (int i = 0; i < n; i++) r[i] = f.apply(a[a.length == 1 ? 0 : i], b[b.length == 1 ? 0 : i]);
    return r;
  }

  private static float[] binary(char op, float[] a, float[] b) {
    if (op == '*' && (a.length == 16 && b.length == 4 || a.length == 9 && b.length == 3)) { // column-major matrix * vector
      int n = b.length;
      float[] r = new float[n];
      for (int row = 0; row < n; row++) {
        float sum = 0;
        for (int col = 0; col < n; col++) sum += a[col * n + row] * b[col];
        r[row] = sum;
      }
      return r;
    }
    if (a.length != b.length && a.length != 1 && b.length != 1) throw new IllegalArgumentException("glsl: operand sizes " + a.length + ", " + b.length);
    int n = Math.max(a.length, b.length);
    float[] r = new float[n];
    for (int i = 0; i < n; i++) {
      float x = a[a.length == 1 ? 0 : i], y = b[b.length == 1 ? 0 : i];
      r[i] = switch (op) {
        case '+' -> x + y;
        case '-' -> x - y;
        case '*' -> x * y;
        default -> x / y;
      };
    }
    return r;
  }

  private static float[] resize(float[] v, int n) {
    if (v.length == n) return v.clone();
    if (v.length == 1) {
      float[] r = new float[n];
      Arrays.fill(r, v[0]);
      return r;
    }
    throw new IllegalArgumentException("glsl: assigning " + v.length + " components to " + n);
  }

  private static int[] range(int n) {
    int[] r = new int[n];
    for (int i = 0; i < n; i++) r[i] = i;
    return r;
  }

  private static int[] swizzleIndices(String s) {
    int[] r = new int[s.length()];
    for (int i = 0; i < s.length(); i++) {
      char ch = s.charAt(i);
      r[i] = "xyzw".indexOf(ch) >= 0 ? "xyzw".indexOf(ch) : "rgba".indexOf(ch) >= 0 ? "rgba".indexOf(ch) : "stpq".indexOf(ch);
      if (r[i] < 0) throw new IllegalArgumentException("glsl: swizzle " + s);
    }
    return r;
  }
}
