package blcosmetics.render.particle;

/**
 * The slice of JOML 1.9.25 ({@code org.joml}, MIT; the version Badlion's BLClient.json loads) that Badlion's particle
 * code uses, with JOML's formulas: {@code Vector3f}, {@code Vector4f}, {@code Quaternionf} and a column-major
 * {@code Matrix4f} whose operations post-multiply ({@code M = M * op}), as JOML's do. Mutable, like JOML: Badlion's
 * particles keep references to the owner's live bone vectors and quaternions, so sharing instances is part of the port.
 */
final class Vec {
  private Vec() {}

  static final class V3 {
    float x, y, z;

    V3() {}

    V3(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
    }

    V3(V3 o) {
      this(o.x, o.y, o.z);
    }

    V3 set(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
      return this;
    }

    V3 set(V3 o) {
      return set(o.x, o.y, o.z);
    }

    V3 add(V3 o) {
      return set(x + o.x, y + o.y, z + o.z);
    }

    V3 add(float ax, float ay, float az) {
      return set(x + ax, y + ay, z + az);
    }

    V3 mul(float s) {
      return set(x * s, y * s, z * s);
    }

    V3 mul(float sx, float sy, float sz) {
      return set(x * sx, y * sy, z * sz);
    }

    /** {@code Vector3f.mul(float, Vector3f dest)}. */
    V3 mul(float s, V3 dest) {
      return dest.set(x * s, y * s, z * s);
    }

    /** {@code Vector3f.sub(Vector3fc, Vector3f dest)}. */
    V3 sub(V3 o, V3 dest) {
      return dest.set(x - o.x, y - o.y, z - o.z);
    }

    V3 sub(V3 o) {
      return sub(o, this);
    }

    /** {@code Vector3f.lerp(other, t, dest)}: {@code fma(other - this, t, this)}. */
    V3 lerp(V3 o, float t, V3 dest) {
      return dest.set(Math.fma(o.x - x, t, x), Math.fma(o.y - y, t, y), Math.fma(o.z - z, t, z));
    }

    V3 lerp(V3 o, float t) {
      return lerp(o, t, this);
    }

    /** {@code Vector3f.normalize(dest)}. */
    V3 normalize(V3 dest) {
      float s = (float) (1.0 / Math.sqrt(Math.fma(x, x, Math.fma(y, y, z * z))));
      return dest.set(x * s, y * s, z * s);
    }

    /** {@code Vector3f.rotate(q)} = {@code q.transform(this)}. */
    V3 rotate(Quat q) {
      return q.transform(this);
    }
  }

  static final class V4 {
    float x, y, z, w;

    V4() {}

    V4(float x, float y, float z, float w) {
      set(x, y, z, w);
    }

    V4(V4 o) {
      set(o);
    }

    V4 set(float x, float y, float z, float w) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.w = w;
      return this;
    }

    V4 set(V4 o) {
      return set(o.x, o.y, o.z, o.w);
    }

    /** {@code Vector4f.set(float)}: every component. */
    V4 set(float v) {
      return set(v, v, v, v);
    }

    /** {@code Vector4f.set(Vector3fc, float w)}. */
    V4 set(V3 v, float w) {
      return set(v.x, v.y, v.z, w);
    }

    V4 lerp(V4 o, float t, V4 dest) {
      return dest.set(Math.fma(o.x - x, t, x), Math.fma(o.y - y, t, y), Math.fma(o.z - z, t, z), Math.fma(o.w - w, t, w));
    }

    V4 lerp(V4 o, float t) {
      return lerp(o, t, this);
    }
  }

  static final class Quat {
    float x, y, z, w = 1.0f;

    Quat() {}

    Quat(Quat o) {
      set(o);
    }

    Quat set(float x, float y, float z, float w) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.w = w;
      return this;
    }

    Quat set(Quat o) {
      return set(o.x, o.y, o.z, o.w);
    }

    /**
     * {@code setAngleAxis(angle, x, y, z)}: the axis is not normalized (JOML doesn't, and Badlion passes 16-long axes
     * in {@code aDa.a(f, f2, f3, 16, ...)}).
     */
    Quat setAngleAxis(float angle, float ax, float ay, float az) {
      float half = angle * 0.5f;
      if (Float.floatToRawIntBits(half) == 0) return set(ax * 0.0f, ay * 0.0f, az * 0.0f, 1.0f); // sin(+0) = +0, cos(+0) = 1
      float s = (float) Math.sin(half);
      return set(ax * s, ay * s, az * s, (float) Math.cos(half));
    }

    /** {@code new Quaternionf().set(new AxisAngle4f(angle, x, y, z))} ({@code bi.a(bi.H(...))}). */
    static Quat axisAngle(float angle, float ax, float ay, float az) {
      return new Quat().setAngleAxis(angle, ax, ay, az);
    }

    /** {@code mul(q)}: {@code this = this * q}. */
    Quat mul(Quat q) {
      return set(Math.fma(w, q.x, Math.fma(x, q.w, Math.fma(y, q.z, -z * q.y))),
          Math.fma(w, q.y, Math.fma(-x, q.z, Math.fma(y, q.w, z * q.x))),
          Math.fma(w, q.z, Math.fma(x, q.y, Math.fma(-y, q.x, z * q.w))),
          Math.fma(w, q.w, Math.fma(-x, q.x, Math.fma(-y, q.y, -z * q.z))));
    }

    /** {@code transform(v)}, with JOML's {@code 1 / |q|^2} factor (so non-unit quaternions still rotate). */
    V3 transform(V3 v) {
      float xx = x * x, yy = y * y, zz = z * z, ww = w * w;
      float xy = x * y, xz = x * z, yz = y * z, xw = x * w, zw = z * w, yw = y * w;
      float k = 1.0f / (xx + yy + zz + ww);
      float vx = v.x, vy = v.y, vz = v.z;
      return v.set(Math.fma((xx - yy - zz + ww) * k, vx, Math.fma(2.0f * (xy - zw) * k, vy, 2.0f * (xz + yw) * k * vz)),
          Math.fma(2.0f * (xy + zw) * k, vx, Math.fma((yy - xx - zz + ww) * k, vy, 2.0f * (yz - xw) * k * vz)),
          Math.fma(2.0f * (xz - yw) * k, vx, Math.fma(2.0f * (yz + xw) * k, vy, (zz - xx - yy + ww) * k * vz)));
    }

    /**
     * The nine factors {@link #transform} multiplies a vector's components by, computed as it computes them, so
     * {@link #transform(float[], V3)} with them gives the same floats; for one rotation applied to many vectors.
     */
    float[] factors(float[] f) {
      float xx = x * x, yy = y * y, zz = z * z, ww = w * w;
      float xy = x * y, xz = x * z, yz = y * z, xw = x * w, zw = z * w, yw = y * w;
      float k = 1.0f / (xx + yy + zz + ww);
      f[0] = (xx - yy - zz + ww) * k;
      f[1] = 2.0f * (xy - zw) * k;
      f[2] = 2.0f * (xz + yw) * k;
      f[3] = 2.0f * (xy + zw) * k;
      f[4] = (yy - xx - zz + ww) * k;
      f[5] = 2.0f * (yz - xw) * k;
      f[6] = 2.0f * (xz - yw) * k;
      f[7] = 2.0f * (yz + xw) * k;
      f[8] = (zz - xx - yy + ww) * k;
      return f;
    }

    /** {@link #transform(V3)} by the rotation whose {@link #factors} are {@code f}. */
    static V3 transform(float[] f, V3 v) {
      float vx = v.x, vy = v.y, vz = v.z;
      return v.set(Math.fma(f[0], vx, Math.fma(f[1], vy, f[2] * vz)), Math.fma(f[3], vx, Math.fma(f[4], vy, f[5] * vz)),
          Math.fma(f[6], vx, Math.fma(f[7], vy, f[8] * vz)));
    }

    /** {@code setFromNormalized(Matrix4fc)} (Quaternionf.java, JOML 1.9.25). */
    Quat setFromNormalized(Mat4 mat) {
      float[] m = mat.m;
      float m00 = m[0], m01 = m[1], m02 = m[2], m10 = m[4], m11 = m[5], m12 = m[6], m20 = m[8], m21 = m[9], m22 = m[10];
      float tr = m00 + m11 + m22;
      if (tr >= 0.0f) {
        float t = (float) Math.sqrt(tr + 1.0f);
        w = t * 0.5f;
        t = 0.5f / t;
        x = (m12 - m21) * t;
        y = (m20 - m02) * t;
        z = (m01 - m10) * t;
      } else if (m00 >= m11 && m00 >= m22) {
        float t = (float) Math.sqrt(m00 - (m11 + m22) + 1.0f);
        x = t * 0.5f;
        t = 0.5f / t;
        y = (m10 + m01) * t;
        z = (m02 + m20) * t;
        w = (m12 - m21) * t;
      } else if (m11 > m22) {
        float t = (float) Math.sqrt(m11 - (m22 + m00) + 1.0f);
        y = t * 0.5f;
        t = 0.5f / t;
        z = (m21 + m12) * t;
        x = (m10 + m01) * t;
        w = (m20 - m02) * t;
      } else {
        float t = (float) Math.sqrt(m22 - (m00 + m11) + 1.0f);
        z = t * 0.5f;
        t = 0.5f / t;
        x = (m02 + m20) * t;
        y = (m21 + m12) * t;
        w = (m01 - m10) * t;
      }
      return this;
    }
  }

  /** A column-major 4x4 matrix ({@code m[col * 4 + row]}, JOML's mColRow); every operation post-multiplies. */
  static final class Mat4 {
    final float[] m = new float[16];

    Mat4() {
      identity();
    }

    Mat4 identity() {
      java.util.Arrays.fill(m, 0);
      m[0] = m[5] = m[10] = m[15] = 1;
      return this;
    }

    /** Scratch for {@link #rotate} and {@link #mul} (stage 14: no allocation per call; a Mat4 is used on one thread). */
    private float[] rot, product;

    /** {@code this = this * o}. */
    Mat4 mul(Mat4 o) {
      return mul(o.m);
    }

    private Mat4 mul(float[] o) {
      float[] r = product;
      if (r == null) product = r = new float[16];
      for (int c = 0; c < 4; c++)
        for (int row = 0; row < 4; row++) {
          float s = 0;
          for (int k = 0; k < 4; k++) s += m[k * 4 + row] * o[c * 4 + k];
          r[c * 4 + row] = s;
        }
      System.arraycopy(r, 0, m, 0, 16);
      return this;
    }

    Mat4 translate(float tx, float ty, float tz) {
      for (int row = 0; row < 4; row++) m[12 + row] += m[row] * tx + m[4 + row] * ty + m[8 + row] * tz;
      return this;
    }

    Mat4 scale(float sx, float sy, float sz) {
      for (int row = 0; row < 4; row++) {
        m[row] *= sx;
        m[4 + row] *= sy;
        m[8 + row] *= sz;
      }
      return this;
    }

    /** {@code rotate(angle, x, y, z)}: JOML's {@code rotateGeneric} (the axis used as given). */
    Mat4 rotate(float ang, float ax, float ay, float az) {
      float s = (float) Math.sin(ang), c = (float) Math.cos(ang), cc = 1.0f - c;
      float xx = ax * ax, xy = ax * ay, xz = ax * az, yy = ay * ay, yz = ay * az, zz = az * az;
      float[] q = rot;
      if (q == null) rot = q = new float[16];
      java.util.Arrays.fill(q, 0); // the identity, then the rotation's 3 x 3
      q[15] = 1;
      q[0] = xx * cc + c;
      q[1] = xy * cc + az * s;
      q[2] = xz * cc - ay * s;
      q[4] = xy * cc - az * s;
      q[5] = yy * cc + c;
      q[6] = yz * cc + ax * s;
      q[8] = xz * cc + ay * s;
      q[9] = yz * cc - ax * s;
      q[10] = zz * cc + c;
      return mul(q);
    }

    Mat4 rotateX(float ang) {
      return rotate(ang, 1, 0, 0);
    }

    Mat4 rotateY(float ang) {
      return rotate(ang, 0, 1, 0);
    }

    Mat4 rotateZ(float ang) {
      return rotate(ang, 0, 0, 1);
    }

    /** {@code transformPosition(v)} / {@code transform(new Vector4f(v, 1))}. */
    V3 transformPosition(V3 v) {
      float vx = v.x, vy = v.y, vz = v.z;
      return v.set(m[0] * vx + m[4] * vy + m[8] * vz + m[12], m[1] * vx + m[5] * vy + m[9] * vz + m[13],
          m[2] * vx + m[6] * vy + m[10] * vz + m[14]);
    }
  }
}
