package blcosmetics;

import blcosmetics.render.CapeGeometry;
import blcosmetics.render.ObjMesh;
import java.nio.file.Files;
import java.nio.file.Path;

/** OBJ parsing (aDF/aEE) and the cape strips (aed_0.bvw, aDZ.d) against Badlion's formulas. */
public final class GeometryTest {
  public static void main(String[] args) throws Exception {
    byte[] obj = Files.readAllBytes(Path.of("tests/fixtures/triangle.obj"));
    ObjMesh mesh = ObjMesh.parse(obj, false);
    check(mesh.vertexCount() == 6, "two faces, only the first three corners each: " + mesh.vertexCount());
    ObjMesh flipped = ObjMesh.parse(obj, true);
    float[] v = vertices(mesh), f = vertices(flipped);
    check(v[2 * 8 + 4] == 0.25f && f[2 * 8 + 4] == 0.75f, "flipUVs turns v into 1 - v");
    check(v[8] == 1 && v[16 + 1] == 1 && v[24] == 1 && v[24 + 1] == 0, "positions by 1-based index");

    // RECTANGLE (n = 1): 8 (n + 1) + 10 vertices; first is the Bezier start at the bottom (1, -16, 5) with uv (1/22, 17/23).
    float[] rect = CapeGeometry.rectangle(1, 0, 0);
    check(rect.length == (8 * 2 + 10) * 5, "rectangle vertex count");
    near(rect[0], 1, "x0");
    near(rect[1], -16, "y0");
    near(rect[2], 5, "z0");
    near(rect[3], 1f / 22, "u0");
    near(rect[4], 17f / 23, "v0");
    // The second strip ends at the top edge: vertex 3 of the first loop with n = 1 is (1, 0, -5).
    near(rect[3 * 5], 1, "top x");
    near(rect[3 * 5 + 1], 0, "top y");
    // CURVED (n = 6, shift 5): the mid point at t = 0.5 is the Bezier (1-t)^2 * 6 + 2(1-t)t * 0 + t^2 * 1 = 1.75.
    float[] curved = CapeGeometry.rectangle(6, 5, 0);
    check(curved.length == (8 * 7 + 10) * 5, "curved vertex count");
    near(curved[6 * 5], 1.75f, "curved Bezier x at t = 0.5");
    near(curved[6 * 5 + 1], -9f, "curved Bezier y at t = 0.5 (0.25 * -16 + 0.5 * -10 + 0.25 * 0)");

    // DYNAMIC: with amplitude 0 the front strip is flat at x = 1 + 0 (pinned), and has 98 vertices.
    float[] flat = CapeGeometry.dynamic(1.234f, 0);
    check(flat.length == 98 * 5, "dynamic vertex count");
    near(flat[0], 1, "flat front x");
    // With amplitude a and phase p, front x(t) = sin(1.5 pi t + p) a + 1 - sin(1.5 pi + p) a; at t = 1 it's pinned to 1.
    float a = 0.8f, p = 0.3f;
    float[] wave = CapeGeometry.dynamic(p, a);
    float x0 = (float) Math.sin(p) * a + 1 - (float) Math.sin(Math.PI * 1.5 + p) * a;
    near(wave[0], x0, "front x at the bottom");
    near(wave[20 * 5], 1, "front x at the top is pinned");

    System.out.println("GeometryTest ok");
  }

  static float[] vertices(ObjMesh m) throws Exception {
    java.lang.reflect.Field f = ObjMesh.class.getDeclaredField("vertices");
    f.setAccessible(true);
    return (float[]) f.get(m);
  }

  static void near(float a, float b, String what) {
    if (Math.abs(a - b) > 1e-5) throw new AssertionError(what + ": " + a + " vs " + b);
  }

  static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
