package blcosmetics.emote;

import java.util.Random;

/**
 * {@link EmoteLayers#angles}: a part's angles recovered from a bone transform must rebuild it the way
 * {@code ModelPart.transform} applies them ({@code rotZ · rotY · rotX}), or other mods' cosmetics sit off the emote.
 * {@link EmoteLayers#relative}: a part relative to the (rigid) body frame, put back on that frame, is the part again.
 */
public final class EmoteLayersTest {
  public static void main(String[] args) {
    Random r = new Random(7);
    for (int i = 0; i < 1000; i++) {
      float x = (float) (r.nextDouble() * 2 * Math.PI - Math.PI), y = (float) (r.nextDouble() * 3.0 - 1.5),
          z = (float) (r.nextDouble() * 2 * Math.PI - Math.PI), s = 0.5f + r.nextFloat();
      float[] m = scaled(zyx(x, y, z), s);
      float[] a = EmoteLayers.angles(m);
      float[] back = zyx(a[0], a[1], a[2]);
      float[] want = zyx(x, y, z);
      for (int k = 0; k < 16; k++)
        if (Math.abs(back[k] - want[k]) > 1e-4) throw new AssertionError("angles " + x + "," + y + "," + z + " came back " + a[0] + "," + a[1] + "," + a[2]);
    }
    for (int i = 0; i < 1000; i++) {
      float[] body = scaled(zyx(r.nextFloat() * 6 - 3, r.nextFloat() * 3 - 1.5f, r.nextFloat() * 6 - 3), 0.9f + r.nextFloat() * 0.2f);
      float[] part = scaled(zyx(r.nextFloat() * 6 - 3, r.nextFloat() * 3 - 1.5f, r.nextFloat() * 6 - 3), 0.9f + r.nextFloat() * 0.2f);
      for (int k = 12; k < 15; k++) { body[k] = r.nextFloat() * 4 - 2; part[k] = r.nextFloat() * 4 - 2; }
      EmoteLayers.rigid(body);
      float[] rel = new float[16];
      EmoteLayers.relative(body, part, rel);
      float[] back = mul(body, rel);
      for (int k = 0; k < 16; k++)
        if (Math.abs(back[k] - part[k]) > 1e-4) throw new AssertionError("body · relative != part at " + k + ": " + back[k] + " vs " + part[k]);
    }
    System.out.println("EmoteLayersTest ok");
  }

  /** Column-major {@code Rz(z) · Ry(y) · Rx(x)}, as GL composes {@code glRotate} z, then y, then x. */
  private static float[] zyx(float x, float y, float z) {
    return mul(mul(rot(z, 2), rot(y, 1)), rot(x, 0));
  }

  private static float[] rot(float a, int axis) {
    float c = (float) Math.cos(a), s = (float) Math.sin(a);
    float[] m = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    int i = (axis + 1) % 3, j = (axis + 2) % 3; // the rotated plane: (y, z) for x, (z, x) for y, (x, y) for z
    m[i * 4 + i] = c; m[j * 4 + j] = c;
    m[i * 4 + j] = s; m[j * 4 + i] = -s; // column i gets +sin in row j
    return m;
  }

  private static float[] mul(float[] a, float[] b) {
    float[] o = new float[16];
    for (int c = 0; c < 4; c++)
      for (int row = 0; row < 4; row++) {
        float v = 0;
        for (int k = 0; k < 4; k++) v += a[k * 4 + row] * b[c * 4 + k];
        o[c * 4 + row] = v;
      }
    return o;
  }

  private static float[] scaled(float[] m, float s) {
    float[] o = m.clone();
    for (int c = 0; c < 3; c++) for (int row = 0; row < 3; row++) o[c * 4 + row] *= s;
    return o;
  }
}
