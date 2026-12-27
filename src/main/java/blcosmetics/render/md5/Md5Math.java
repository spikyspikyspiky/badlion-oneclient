package blcosmetics.render.md5;

/**
 * The vector/quaternion math MD5 skinning needs, copied from the JOML build Badlion ships ({@code org.joml:joml-jdk8:1.9.25},
 * per BLClient.json). JOML's {@code Math.fma} is a plain {@code a * b + c} unless {@code -Djoml.useMathFma} is set, which
 * Badlion doesn't set, so the formulas below use plain multiply-add. Kept in-mod so the module adds no runtime dependency.
 */
final class Md5Math {
  private Md5Math() {}

  /** A mutable 3-vector ({@code org.joml.Vector3f}). */
  static final class Vec3 {
    float x, y, z;

    Vec3() {}

    Vec3(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
    }

    Vec3 set(Vec3 o) {
      x = o.x; y = o.y; z = o.z;
      return this;
    }

    Vec3 zero() {
      x = y = z = 0;
      return this;
    }

    /** {@code this += o}. */
    Vec3 add(Vec3 o) {
      x += o.x; y += o.y; z += o.z;
      return this;
    }

    /** {@code dst = this + o}. */
    Vec3 add(Vec3 o, Vec3 dst) {
      dst.x = x + o.x; dst.y = y + o.y; dst.z = z + o.z;
      return dst;
    }

    /** {@code dst = this - o}. */
    Vec3 sub(Vec3 o, Vec3 dst) {
      dst.x = x - o.x; dst.y = y - o.y; dst.z = z - o.z;
      return dst;
    }

    /** {@code this *= s}. */
    Vec3 mul(float s) {
      x *= s; y *= s; z *= s;
      return this;
    }

    /** {@code dst = this x o} ({@code Vector3f.cross}). */
    Vec3 cross(Vec3 o, Vec3 dst) {
      float rx = y * o.z + -z * o.y;
      float ry = z * o.x + -x * o.z;
      float rz = x * o.y + -y * o.x;
      dst.x = rx; dst.y = ry; dst.z = rz;
      return dst;
    }

    /** {@code dst = this / |this|} ({@code Vector3f.normalize}; a zero vector gives NaN, as in JOML). */
    Vec3 normalize(Vec3 dst) {
      float inv = 1.0f / (float) Math.sqrt(x * x + (y * y + z * z));
      dst.x = x * inv; dst.y = y * inv; dst.z = z * inv;
      return dst;
    }

    /** {@code dst = lerp(this, o, t)} ({@code Vector3f.lerp}). */
    Vec3 lerp(Vec3 o, float t, Vec3 dst) {
      dst.x = (o.x - x) * t + x;
      dst.y = (o.y - y) * t + y;
      dst.z = (o.z - z) * t + z;
      return dst;
    }
  }

  /** A quaternion ({@code org.joml.Quaternionf}), x,y,z,w. */
  static final class Quat {
    float x, y, z, w;

    Quat() {
      w = 1;
    }

    Quat(float x, float y, float z, float w) {
      this.x = x; this.y = y; this.z = z; this.w = w;
    }

    Quat set(Quat o) {
      x = o.x; y = o.y; z = o.z; w = o.w;
      return this;
    }

    /** {@code dst = this * o} ({@code Quaternionf.mul(Quaternionfc, Quaternionf)}). */
    Quat mul(Quat o, Quat dst) {
      float nx = w * o.x + (x * o.w + (y * o.z + -z * o.y));
      float ny = w * o.y + (-x * o.z + (y * o.w + z * o.x));
      float nz = w * o.z + (x * o.y + (-y * o.x + z * o.w));
      float nw = w * o.w + (-x * o.x + (-y * o.y + -z * o.z));
      dst.x = nx; dst.y = ny; dst.z = nz; dst.w = nw;
      return dst;
    }

    /** {@code Quaternionf.normalize()}: unconditional, so a zero quaternion gives NaN as in JOML. */
    Quat normalize() {
      float inv = 1.0f / (float) Math.sqrt(x * x + (y * y + (z * z + w * w)));
      x *= inv; y *= inv; z *= inv; w *= inv;
      return this;
    }

    /**
     * {@code dst = this . v}: {@code Vector3f.rotate(Quaternionfc, dest)}, which is {@code Quaternionf.transform}. It
     * divides by {@code |q|^2}, so a non-unit quaternion (an MD5 joint whose {@code |xyz|^2 > 1} gets {@code w = 0})
     * rotates without scaling.
     */
    Vec3 rotate(Vec3 v, Vec3 dst) {
      float xx = x * x, yy = y * y, zz = z * z, ww = w * w;
      float xy = x * y, xz = x * z, yz = y * z, xw = x * w;
      float zw = z * w, yw = y * w;
      float k = 1.0f / (xx + yy + zz + ww);
      float vx = v.x, vy = v.y, vz = v.z;
      dst.x = (xx - yy - zz + ww) * k * vx + (2.0f * (xy - zw) * k * vy + 2.0f * (xz + yw) * k * vz);
      dst.y = 2.0f * (xy + zw) * k * vx + ((yy - xx - zz + ww) * k * vy + 2.0f * (yz - xw) * k * vz);
      dst.z = 2.0f * (xz - yw) * k * vx + (2.0f * (yz + xw) * k * vy + (zz - xx - yy + ww) * k * vz);
      return dst;
    }

    /**
     * The nine factors {@link #rotate} multiplies a vector's components by, computed as it computes them, into
     * {@code f[at..at+8]} (row-major): {@code rotate(v).x == f[0] * v.x + (f[1] * v.y + f[2] * v.z)}, bit for bit, and
     * likewise for y and z. For skinning many vertices by one joint.
     */
    void factors(float[] f, int at) {
      float xx = x * x, yy = y * y, zz = z * z, ww = w * w;
      float xy = x * y, xz = x * z, yz = y * z, xw = x * w;
      float zw = z * w, yw = y * w;
      float k = 1.0f / (xx + yy + zz + ww);
      f[at] = (xx - yy - zz + ww) * k;
      f[at + 1] = 2.0f * (xy - zw) * k;
      f[at + 2] = 2.0f * (xz + yw) * k;
      f[at + 3] = 2.0f * (xy + zw) * k;
      f[at + 4] = (yy - xx - zz + ww) * k;
      f[at + 5] = 2.0f * (yz - xw) * k;
      f[at + 6] = 2.0f * (xz - yw) * k;
      f[at + 7] = 2.0f * (yz + xw) * k;
      f[at + 8] = (zz - xx - yy + ww) * k;
    }

    /** {@code dst = slerp(this, o, alpha)} ({@code Quaternionf.slerp(Quaternionfc, float, Quaternionf)}, 1.9.25). */
    Quat slerp(Quat o, float alpha, Quat dst) {
      float cosom = x * o.x + (y * o.y + (z * o.z + w * o.w));
      float absCosom = Math.abs(cosom);
      float scale0, scale1;
      if (1.0f - absCosom > 1.0e-6f) {
        float sinSqr = 1.0f - absCosom * absCosom;
        float sinom = 1.0f / (float) Math.sqrt(sinSqr);
        float omega = (float) Math.atan2(sinSqr * sinom, absCosom);
        scale0 = (float) (Math.sin((1.0 - (double) alpha) * (double) omega) * (double) sinom);
        scale1 = (float) Math.sin(alpha * omega) * sinom;
      } else {
        scale0 = 1.0f - alpha;
        scale1 = alpha;
      }
      scale1 = cosom >= 0.0f ? scale1 : -scale1;
      float nx = scale0 * x + scale1 * o.x;
      float ny = scale0 * y + scale1 * o.y;
      float nz = scale0 * z + scale1 * o.z;
      float nw = scale0 * w + scale1 * o.w;
      dst.x = nx; dst.y = ny; dst.z = nz; dst.w = nw;
      return dst;
    }
  }
}
