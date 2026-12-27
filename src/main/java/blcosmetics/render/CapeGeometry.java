package blcosmetics.render;

/**
 * Badlion's cape meshes as interleaved {@code x, y, z, u, v} triangle strips, in pixels (10 wide on z, 1 thick on x,
 * 16 long down y) on the 22 x 23 cape texture grid.
 */
public final class CapeGeometry {
  private CapeGeometry() {}

  private static final float F7 = 1f / 23, F8 = 17f / 23, F9 = 1f / 22, F10 = 11f / 22, F11 = 12f / 22, F12 = 22f / 22,
      F13 = 21f / 22;

  /** Quadratic Bezier coordinate {@code (1-t)^2 a + 2(1-t)t b + t^2 c}. */
  static float bezier(float a, float b, float c, float t) {
    return (1 - t) * (1 - t) * a + 2 * (1 - t) * t * b + t * t * c;
  }

  /**
   * The RECTANGLE ({@code n = 1}) and CURVED_RECTANGLE ({@code n = 6, shiftX = 5}) strip: {@code aed_0.bvw()},
   * research/src/net/badlion/a/aed_0.java:236-375, vertex for vertex. Front and back follow the Bezier through
   * {@code (0,-10,-5)}; the bottom is shifted by {@code shiftX}, {@code shiftY}.
   */
  public static float[] rectangle(int n, float shiftX, float shiftY) {
    float[] out = new float[(10 + (n + 1) * 8) * 5]; // the vertices written (aed_0 allocates 2 more, unused)
    int[] p = {0};
    // v3f..v3f10 of aed_0
    float[] v1 = {0, 0, 5}, v2 = {shiftX, -16 + shiftY, 5}, v3 = {shiftX, -16 + shiftY, -5}, v4 = {0, 0, -5};
    float[] v5 = {1, 0, 5}, v6 = {1 + shiftX, -16 + shiftY, 5}, v7 = {1 + shiftX, -16 + shiftY, -5}, v8 = {1, 0, -5};
    float[] v9 = {0, -10, -5}, v10 = {0, -10, -5};
    for (int i = 0; i <= n; i++) {
      float t = (float) i / n;
      float x = bezier(v7[0], v9[0], v8[0], t), y = bezier(v7[1], v9[1], v8[1], t);
      put(out, p, x, y, v5[2], F9, F8 - (F8 - F7) * t);
      put(out, p, x, y, v8[2], F10, F8 - (F8 - F7) * t);
    }
    put(out, p, v5[0], v5[1], v5[2], F9, F7);
    put(out, p, v8[0], v8[1], v8[2], F10, F7);
    put(out, p, v1[0], v1[1], v1[2], F9, 0);
    put(out, p, v4[0], v4[1], v4[2], F10, 0);
    for (int i = 0; i <= n; i++) {
      float t = (float) i / n;
      put(out, p, bezier(v4[0], v10[0], v3[0], t), bezier(v4[1], v10[1], v3[1], t), v8[2], F11, F7 + (F8 - F7) * t);
      put(out, p, bezier(v8[0], v9[0], v7[0], t), bezier(v8[1], v9[1], v7[1], t), v8[2], F10, F7 + (F8 - F7) * t);
    }
    put(out, p, v7[0], v7[1], v7[2], F13, 0);
    put(out, p, v6[0], v6[1], v6[2], F10, 0);
    put(out, p, v3[0], v3[1], v3[2], F13, F7);
    put(out, p, v2[0], v2[1], v2[2], F10, F7);
    for (int i = 0; i <= n; i++) {
      float t = (float) i / n;
      float x = bezier(v3[0], v10[0], v4[0], t), y = bezier(v3[1], v10[1], v4[1], t);
      put(out, p, x, y, v8[2], F11, F8 - (F8 - F7) * t);
      put(out, p, x, y, v5[2], F12, F8 - (F8 - F7) * t);
    }
    for (int i = 0; i <= n; i++) {
      float t = (float) i / n;
      if (i == 0) {
        float x = bezier(v4[0], v10[0], v3[0], t), y = bezier(v4[1], v10[1], v3[1], t);
        put(out, p, x, y, v5[2], 0, F7 + (F8 - F7) * t);
        put(out, p, x, y, v5[2], 0, F7 + (F8 - F7) * t);
      }
      put(out, p, bezier(v8[0], v9[0], v7[0], t), bezier(v8[1], v9[1], v7[1], t), v5[2], F9, F7 + (F8 - F7) * t);
      put(out, p, bezier(v4[0], v10[0], v3[0], t), bezier(v4[1], v10[1], v3[1], t), v5[2], 0, F7 + (F8 - F7) * t);
    }
    return out;
  }

  /**
   * The DYNAMIC_CURVE strip for one frame: {@code aDZ.d(f2, f3, bl)}, research/src/net/badlion/a/aDZ.java:151-333.
   * {@code phase} is {@code cwG / 10} (the 60 Hz counter), {@code amplitude} is {@code min(f4 + f3, 90) / 55}. The front
   * strip's x is {@code sin(t * 1.5pi + phase) * amp + 1 - sin(1.5pi + phase) * amp}, pinned at the top. Texture
   * coordinates are the ones {@code aDZ} computes once at construction (they depend only on y).
   */
  public static float[] dynamic(float phase, float amplitude) {
    return dynamic(phase, amplitude, new float[DYNAMIC_FLOATS]);
  }

  /** Floats in a {@link #dynamic} strip. */
  static final int DYNAMIC_FLOATS = (11 * 2 + 4 + 11 * 2 + 4 + 11 * 2 + 2 + 11 * 2) * 5;

  /** {@link #dynamic(float, float)} written into {@code out} (every element), which it returns. */
  public static float[] dynamic(float phase, float amplitude, float[] out) {
    float f9 = phase, f10 = amplitude, f11 = 1.5f, f21 = 10;
    float[] v1 = {0, 0, 5}, v2 = {0, -16, 5}, v3 = {0, -16, -5}, v4 = {0, 0, -5};
    float[] v5 = {1, 0, 5}, v6 = {1, -16, 5}, v7 = {1, -16, -5}, v8 = {1, 0, -5};
    float[] v9 = {0, -10, -5}, v10 = {0, -10, -5};
    float cwP = (float) Math.sin(Math.PI * f11 + f9) * f10;
    float f22 = -cwP;
    int[] p = {0};
    for (int i = 0; i <= f21; i++) {
      float t = i / f21;
      float y = bezier(v7[1], v9[1], v8[1], t);
      float x = (float) Math.sin(t * Math.PI * f11 + f9) * f10 + 1 + f22;
      float tv = clamp01(1 - (v4[1] - y) / (v4[1] - v3[1]));
      put(out, p, x, y, v5[2], F9, F8 - (F8 - F7) * tv);
      put(out, p, x, y, v8[2], F10, F8 - (F8 - F7) * tv);
    }
    put(out, p, v5[0], v5[1], v5[2], 0.045454547f, 0.04347826f);
    put(out, p, v8[0], v8[1], v8[2], 0.5f, 0.04347826f);
    put(out, p, v1[0], v1[1], v1[2], 0.045454547f, 0);
    put(out, p, v4[0], v4[1], v4[2], 0.5f, 0);
    for (int i = 0; i <= f21; i++) {
      float t = i / f21;
      float y = bezier(v4[1], v10[1], v3[1], t);
      float x = (float) Math.sin((1 - t) * Math.PI * f11 + f9) * f10 + f22;
      float tv = clamp01((v4[1] - y) / (v4[1] - v3[1]));
      put(out, p, x, y, v8[2], F11, F7 + (F8 - F7) * tv);
      float y2 = bezier(v8[1], v9[1], v7[1], t);
      float x2 = (float) Math.sin((1 - t) * Math.PI * f11 + f9) * f10 + 1 + f22;
      put(out, p, x2, y2, v8[2], F10, F7 + (F8 - F7) * tv);
    }
    float f23 = (float) Math.sin(f9) * f10 + f22;
    put(out, p, v7[0] + f23, v7[1], v7[2], 0.95454544f, 0);
    put(out, p, v6[0] + f23, v6[1], v6[2], 0.5f, 0);
    put(out, p, v3[0] + f23, v3[1], v3[2], 0.95454544f, 0.04347826f);
    put(out, p, v2[0] + f23, v2[1], v2[2], 0.5f, 0.04347826f);
    for (int i = 0; i <= f21; i++) {
      float t = i / f21;
      float y = bezier(v3[1], v10[1], v4[1], t);
      float x = (float) Math.sin(t * Math.PI * f11 + f9) * f10 + f22;
      float tv = clamp01(1 - (v4[1] - y) / (v4[1] - v3[1]));
      put(out, p, x, y, v8[2], F11, F8 - (F8 - F7) * tv);
      put(out, p, x, y, v5[2], F12, F8 - (F8 - F7) * tv);
    }
    for (int i = 0; i <= f21; i++) {
      float t = i / f21;
      if (i == 0) {
        float x0 = bezier(v4[0], v10[0], v3[0], t), y0 = bezier(v4[1], v10[1], v3[1], t);
        float tv0 = clamp01((v4[1] - y0) / (v4[1] - v3[1]));
        put(out, p, x0, y0, v5[2], 0, F7 + (F8 - F7) * tv0);
        put(out, p, x0, y0, v5[2], 0, F7 + (F8 - F7) * tv0);
      }
      float y = bezier(v8[1], v9[1], v7[1], t);
      float x = (float) Math.sin((1 - t) * Math.PI * f11 + f9) * f10 + 1 + f22;
      float tv = clamp01((v4[1] - y) / (v4[1] - v3[1]));
      put(out, p, x, y, v5[2], F9, F7 + (F8 - F7) * tv);
      float y2 = bezier(v4[1], v10[1], v3[1], t);
      float x2 = (float) Math.sin((1 - t) * Math.PI * f11 + f9) * f10 + f22;
      float tv2 = clamp01((v4[1] - y2) / (v4[1] - v3[1]));
      put(out, p, x2, y2, v5[2], 0, F7 + (F8 - F7) * tv2);
    }
    return out;
  }

  private static float clamp01(float v) {
    return v < 0 ? 0 : v > 1 ? 1 : v;
  }

  private static void put(float[] out, int[] p, float x, float y, float z, float u, float v) {
    int i = p[0];
    out[i] = x;
    out[i + 1] = y;
    out[i + 2] = z;
    out[i + 3] = u;
    out[i + 4] = v;
    p[0] = i + 5;
  }
}
