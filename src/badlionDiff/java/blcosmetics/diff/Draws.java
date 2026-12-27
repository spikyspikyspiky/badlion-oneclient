package blcosmetics.diff;

import blcosmetics.diff.GlRecorder.Draw;
import blcosmetics.diff.GlRecorder.State;
import blcosmetics.diff.GlRecorder.Vertex;
import java.util.*;

/**
 * Compares what two sides drew. Each draw becomes triangles (quads split 0-1-2 / 0-2-3, strips, fans and quad strips
 * unrolled with GL's winding; points and lines become degenerate triangles of their kind, so a side drawing lines never
 * equals a side drawing nothing, audit 6 H5), each corner in eye space (the draw's modelview applied; normals through
 * its inverse transpose) with its texture coordinate through the draw's texture matrix (glint scrolls, audit 6 H3),
 * colour and lightmap coordinate, and each triangle carries the draw's state and projection. The two triangle sequences
 * are compared in order: how a side splits its geometry into draws doesn't matter, its order does (it decides
 * blending). Degenerate triangles are kept: dropping exact duplicates would let float noise change the count.
 */
final class Draws {
  private Draws() {}

  /**
   * One triangle in eye space: 3 corners × {x, y, z, u, v, nx, ny, nz, r, g, b, a, lu, lv}, its kind ('P' point, 'L'
   * line, 'T' filled), its state and projection.
   */
  record Tri(float[][] c, char kind, State state, double[] projection, int draw) {}

  /** What to compare beyond positions. */
  record Options(double posTol, boolean uv, boolean normals, boolean color, boolean light, boolean state, boolean cull) {
    static final Options ALL = new Options(1e-4, true, true, true, true, true, true);
    Options positionsOnly() { return new Options(posTol, false, false, false, false, false, false); }
    Options withoutState() { return new Options(posTol, uv, normals, color, light, false, false); }
    /** The state without face culling (the mod turns it off after a player's cosmetics: stage 2 L1). */
    Options withoutCull() { return new Options(posTol, uv, normals, color, light, state, false); }
  }

  static List<Tri> triangles(List<Draw> draws) {
    List<Tri> out = new ArrayList<>();
    for (int d = 0; d < draws.size(); d++) {
      Draw draw = draws.get(d);
      double[] m = draw.modelview();
      double[] n = normalMatrix(m);
      List<float[]> v = new ArrayList<>(draw.vertices().size());
      for (Vertex x : draw.vertices()) v.add(eye(x, m, n, draw.texture()));
      int count = v.size();
      int[][] idx = switch (draw.mode()) {
        case 0 -> range(count, i -> new int[] {i, i, i});
        case 1 -> range(count / 2, i -> new int[] {2 * i, 2 * i + 1, 2 * i + 1});
        case 2 -> range(count < 2 ? 0 : count, i -> new int[] {i, (i + 1) % count, (i + 1) % count});
        case 3 -> range(Math.max(0, count - 1), i -> new int[] {i, i + 1, i + 1});
        case 4 -> range(count / 3, i -> new int[] {3 * i, 3 * i + 1, 3 * i + 2});
        case 7 -> quads(count / 4);
        case 5 -> range(Math.max(0, count - 2), i -> i % 2 == 0 ? new int[] {i, i + 1, i + 2} : new int[] {i + 1, i, i + 2});
        case 6, 9 -> range(Math.max(0, count - 2), i -> new int[] {0, i + 1, i + 2});
        case 8 -> quadStrip(count);
        default -> new int[0][];
      };
      char kind = draw.mode() == 0 ? 'P' : draw.mode() <= 3 ? 'L' : 'T';
      for (int[] t : idx) out.add(new Tri(new float[][] {v.get(t[0]), v.get(t[1]), v.get(t[2])}, kind, draw.state(), draw.projection(), d));
    }
    return out;
  }

  private static int[][] quads(int n) {
    int[][] r = new int[2 * n][];
    for (int i = 0; i < n; i++) {
      r[2 * i] = new int[] {4 * i, 4 * i + 1, 4 * i + 2};
      r[2 * i + 1] = new int[] {4 * i, 4 * i + 2, 4 * i + 3};
    }
    return r;
  }

  /** GL_QUAD_STRIP: quad i is (2i, 2i+1, 2i+3, 2i+2), split as GL_QUADS splits. */
  private static int[][] quadStrip(int count) {
    int n = Math.max(0, count / 2 - 1);
    int[][] r = new int[2 * n][];
    for (int i = 0; i < n; i++) {
      int a = 2 * i, b = 2 * i + 1, c = 2 * i + 3, d = 2 * i + 2;
      r[2 * i] = new int[] {a, b, c};
      r[2 * i + 1] = new int[] {a, c, d};
    }
    return r;
  }

  private static int[][] range(int n, java.util.function.IntFunction<int[]> f) {
    int[][] r = new int[n][];
    for (int i = 0; i < n; i++) r[i] = f.apply(i);
    return r;
  }

  static float[] eye(Vertex x, double[] m, double[] n) {
    return eye(x, m, n, null);
  }

  /** As {@link #eye(Vertex, double[], double[])}, the texture coordinate through {@code t} (null: as given). */
  static float[] eye(Vertex x, double[] m, double[] n, double[] t) {
    double px = m[0] * x.x() + m[4] * x.y() + m[8] * x.z() + m[12];
    double py = m[1] * x.x() + m[5] * x.y() + m[9] * x.z() + m[13];
    double pz = m[2] * x.x() + m[6] * x.y() + m[10] * x.z() + m[14];
    double nx = n[0] * x.nx() + n[3] * x.ny() + n[6] * x.nz();
    double ny = n[1] * x.nx() + n[4] * x.ny() + n[7] * x.nz();
    double nz = n[2] * x.nx() + n[5] * x.ny() + n[8] * x.nz();
    double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
    if (len > 0) { nx /= len; ny /= len; nz /= len; }
    float[] c = x.rgba();
    float u = x.u(), v = x.v();
    if (t != null) { // (s, t, 0, 1) through the texture matrix, divided by q
      double s = t[0] * u + t[4] * v + t[12], tt = t[1] * u + t[5] * v + t[13], q = t[3] * u + t[7] * v + t[15];
      if (q == 0) q = 1;
      u = (float) (s / q);
      v = (float) (tt / q);
    }
    return new float[] {(float) px, (float) py, (float) pz, u, v, (float) nx, (float) ny, (float) nz, c[0], c[1], c[2], c[3], x.lu(), x.lv()};
  }

  /** One line per draw: primitive, vertex count, texture, colour, first eye-space vertex and state (for -PbadlionDiff.dump). */
  static String dump(String side, List<Draw> draws) {
    StringBuilder b = new StringBuilder();
    for (Draw d : draws) {
      float[] v = d.vertices().isEmpty() ? new float[3] : eye(d.vertices().get(0), d.modelview(), normalMatrix(d.modelview()));
      b.append(String.format("    %s: mode %d, %d vertices, first (%.4f, %.4f, %.4f) uv (%.4f, %.4f) rgba (%.3f %.3f %.3f %.3f) {%s}%n", side, d.mode(),
          d.vertices().size(), v[0], v[1], v[2], v.length > 3 ? v[3] : 0, v.length > 4 ? v[4] : 0, v.length > 8 ? v[8] : 0, v.length > 9 ? v[9] : 0,
          v.length > 10 ? v[10] : 0, v.length > 11 ? v[11] : 0, signature(d.state())));
    }
    return b.toString();
  }

  /** The upper 3×3's inverse transpose (column-major 3×3). */
  static double[] normalMatrix(double[] m) {
    double a = m[0], b = m[4], c = m[8], d = m[1], e = m[5], f = m[9], g = m[2], h = m[6], i = m[10];
    double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
    if (det == 0) det = 1;
    // inverse transpose = cofactor matrix / det
    return new double[] {
        (e * i - f * h) / det, -(b * i - c * h) / det, (b * f - c * e) / det,
        -(d * i - f * g) / det, (a * i - c * g) / det, -(a * f - c * d) / det,
        (d * h - e * g) / det, -(a * h - b * g) / det, (a * e - b * d) / det};
  }

  /** The state a triangle is drawn under, as a comparable string (only what reaches pixels). */
  static String signature(State s) {
    StringBuilder b = new StringBuilder();
    b.append("caps=").append(s.enabled).append(" tex2d=").append(s.textured);
    if (s.enabled.contains(0x0B44)) b.append(" cull=").append(Integer.toHexString(s.cullFace)).append('/').append(Integer.toHexString(s.frontFace));
    if (s.enabled.contains(0x0BE2)) b.append(" blend=").append(s.blendSrc).append(',').append(s.blendDst).append(',').append(s.blendSrcA).append(',').append(s.blendDstA);
    if (s.enabled.contains(0x0BC0)) b.append(" alpha=").append(Integer.toHexString(s.alphaFunc)).append('@').append(s.alphaRef);
    if (s.enabled.contains(0x0B71)) b.append(" depth=").append(Integer.toHexString(s.depthFunc));
    b.append(" depthMask=").append(s.depthMask);
    if (s.enabled.contains(0x0B50)) b.append(" shade=").append(Integer.toHexString(s.shadeModel));
    b.append(" program=").append(GlRecorder.programName(s.program));
    if (s.program != 0) { // the bound program's uniforms (iTime, fog, the fx flags)
      String prefix = GlRecorder.programName(s.program) + "/";
      for (Map.Entry<String, String> u : s.uniforms.entrySet()) if (u.getKey().startsWith(prefix)) b.append(' ').append(u.getKey().substring(prefix.length())).append('=').append(u.getValue());
    }
    b.append(" texture=").append(GlRecorder.name(s.textures.getOrDefault(0x84C0, 0)));
    return b.toString();
  }

  /**
   * Compares two triangle sequences; differences go to {@code r} under {@code kind}. Returns the number of
   * triangles compared. The bound texture isn't compared here (texture names differ per side; callers map them).
   */
  static long compare(Report r, String kind, String where, List<Draw> badlion, List<Draw> mod, Options o) {
    List<Tri> b = triangles(badlion), m = triangles(mod);
    if (b.size() != m.size()) {
      r.diff(kind + ": triangle count", where + ": Badlion " + b.size() + ", mod " + m.size()
          + " (draws " + badlion.size() + " vs " + mod.size() + ")" + (Report.DUMP ? "\n" + dump("Badlion", badlion) + dump("mod", mod) : ""));
      return 0;
    }
    for (int t = 0; t < b.size(); t++) {
      Tri x = b.get(t), y = m.get(t);
      if (x.kind() != y.kind()) {
        r.diff(kind + ": primitive", where + " tri " + t + ": Badlion " + x.kind() + ", mod " + y.kind());
        return t;
      }
      if (o.state()) { // the projection each draw sees (menu ortho, preview and world perspective; audit 6 H3)
        double dp = 0;
        for (int i = 0; i < 16; i++) dp = Math.max(dp, Math.abs(x.projection()[i] - y.projection()[i]) / Math.max(1, Math.abs(x.projection()[i])));
        if (!r.close(kind + ": projection", where + " tri " + t, 0, dp, 1e-5)) return t;
      }
      for (int k = 0; k < 3; k++) {
        float[] p = x.c()[k], q = y.c()[k];
        String at = where + " tri " + t + " corner " + k;
        double dp = Math.max(Math.abs(p[0] - q[0]), Math.max(Math.abs(p[1] - q[1]), Math.abs(p[2] - q[2])));
        if (!r.close(kind + ": position", at + String.format(" (B %.5f,%.5f,%.5f M %.5f,%.5f,%.5f)", p[0], p[1], p[2], q[0], q[1], q[2]), 0, dp, o.posTol())) {
          if (Report.DUMP) // the next few triangles, to tell a moved part from a moved corner
            for (int u = t; u < Math.min(b.size(), t + 12); u++)
              for (int kk = 0; kk < 3; kk++) {
                float[] pp = b.get(u).c()[kk], qq = m.get(u).c()[kk];
                System.out.printf("    tri %d.%d B %.4f,%.4f,%.4f uv %.4f,%.4f M %.4f,%.4f,%.4f uv %.4f,%.4f%n", u, kk,
                    pp[0], pp[1], pp[2], pp[3], pp[4], qq[0], qq[1], qq[2], qq[3], qq[4]);
              }
          return t;
        }
        if (o.uv() && !(r.close(kind + ": uv", at, p[3], q[3], 1e-5) && r.close(kind + ": uv", at, p[4], q[4], 1e-5))) return t;
        // Normals reach pixels only through fixed-function lighting (no shader programs on these paths).
        boolean lit = x.state().enabled.contains(0x0B50) || y.state().enabled.contains(0x0B50);
        if (o.normals() && lit && !(r.close(kind + ": normal", at, p[5], q[5], 1e-3) && r.close(kind + ": normal", at, p[6], q[6], 1e-3)
            && r.close(kind + ": normal", at, p[7], q[7], 1e-3))) return t;
        if (o.color()) for (int c = 8; c < 12; c++)
          if (!r.close(kind + ": colour", at + " channel " + (c - 8) + (Report.DUMP ? "\n" + dump("Badlion", badlion) + dump("mod", mod) : ""), p[c], q[c], 1.5 / 255)) return t;
        if (o.light() && !(r.close(kind + ": lightmap", at, p[12], q[12], 0.5) && r.close(kind + ": lightmap", at, p[13], q[13], 0.5))) return t;
      }
      if (o.state()) {
        String sb = signature(x.state()), sm = signature(y.state());
        if (!o.cull()) {
          sb = sb.replaceAll("2884(, )?", "").replaceAll(" cull=[0-9a-f]+/[0-9a-f]+", "");
          sm = sm.replaceAll("2884(, )?", "").replaceAll(" cull=[0-9a-f]+/[0-9a-f]+", "");
        }
        if (!sb.equals(sm)) {
          r.diff(kind + ": GL state", where + " tri " + t + ": Badlion {" + sb + "} mod {" + sm + "}");
          return t;
        }
      }
    }
    return b.size();
  }
}
