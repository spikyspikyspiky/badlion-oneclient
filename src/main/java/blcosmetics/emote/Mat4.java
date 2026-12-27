package blcosmetics.emote;

import java.nio.FloatBuffer;

/**
 * The JOML 1.9.25 {@code Matrix4f} operations Badlion's emote code uses (Badlion's BLClient.json loads joml-jdk8 1.9.25),
 * column-major like JOML ({@code mCR} = column C, row R), every operation post-multiplying. Ported expression for
 * expression so the floats round as Badlion's do (badlionDiff "Emotes" compares them bit for bit):
 * <ul>
 *   <li>JOML's property flags pick the code path (identity, translation, affine, orthonormal), as in JOML;</li>
 *   <li>its sums are nested {@code fma(a, b, fma(c, d, ...))}, and without {@code -Djoml.useMathFma} (Badlion's launcher
 *       sets none) {@code fma(a, b, c)} is {@code a * b + c}, so the sums associate right to left;</li>
 *   <li>rotations take {@code cos} from {@code sin} ({@code Math.cosFromSin}), not {@code Math.cos}.</li>
 * </ul>
 */
public final class Mat4 {
  public float m00 = 1, m01, m02, m03, m10, m11 = 1, m12, m13, m20, m21, m22 = 1, m23, m30, m31, m32, m33 = 1;
  /** JOML's {@code properties}: 1 perspective, 2 affine, 4 identity, 8 translation, 16 orthonormal. */
  private int properties = 30;

  private static float fma(float a, float b, float c) {
    return a * b + c;
  }

  /** {@code org.joml.Math.cosFromSin(sin, angle)} without fast math. */
  private static float cosFromSin(float sin, float angle) {
    float cos = (float) Math.sqrt(1.0f - sin * sin);
    float a = angle + 1.5707964f;
    float b = a - (float) ((int) (a / ((float) Math.PI * 2))) * ((float) Math.PI * 2);
    if ((double) b < 0.0) b = (float) Math.PI * 2 + b;
    return b >= (float) Math.PI ? -cos : cos;
  }

  public Mat4 identity() {
    if ((properties & 4) != 0) return this;
    setIdentity();
    properties = 30;
    return this;
  }

  private void setIdentity() {
    m00 = 1; m01 = 0; m02 = 0; m03 = 0;
    m10 = 0; m11 = 1; m12 = 0; m13 = 0;
    m20 = 0; m21 = 0; m22 = 1; m23 = 0;
    m30 = 0; m31 = 0; m32 = 0; m33 = 1;
  }

  public Mat4 set(Mat4 o) {
    m00 = o.m00; m01 = o.m01; m02 = o.m02; m03 = o.m03;
    m10 = o.m10; m11 = o.m11; m12 = o.m12; m13 = o.m13;
    m20 = o.m20; m21 = o.m21; m22 = o.m22; m23 = o.m23;
    m30 = o.m30; m31 = o.m31; m32 = o.m32; m33 = o.m33;
    properties = o.properties;
    return this;
  }

  /** {@code set(float[])}: column-major array, then {@code determineProperties()}. */
  public Mat4 set(float[] a) {
    m00 = a[0]; m01 = a[1]; m02 = a[2]; m03 = a[3];
    m10 = a[4]; m11 = a[5]; m12 = a[6]; m13 = a[7];
    m20 = a[8]; m21 = a[9]; m22 = a[10]; m23 = a[11];
    m30 = a[12]; m31 = a[13]; m32 = a[14]; m33 = a[15];
    return determineProperties();
  }

  private Mat4 determineProperties() {
    int p = 0;
    if (m03 == 0.0f && m13 == 0.0f) {
      if (m23 == 0.0f && m33 == 1.0f) {
        p |= 2;
        if (m00 == 1.0f && m01 == 0.0f && m02 == 0.0f && m10 == 0.0f && m11 == 1.0f && m12 == 0.0f && m20 == 0.0f && m21 == 0.0f && m22 == 1.0f) {
          p |= 0x18;
          if (m30 == 0.0f && m31 == 0.0f && m32 == 0.0f) p |= 4;
        }
      } else if (m01 == 0.0f && m02 == 0.0f && m10 == 0.0f && m12 == 0.0f && m20 == 0.0f && m21 == 0.0f && m30 == 0.0f && m31 == 0.0f && m33 == 0.0f) {
        p |= 1;
      }
    }
    properties = p;
    return this;
  }

  /** {@code transpose()} (in place: {@code transposeThisGeneric}). */
  public Mat4 transpose() {
    if ((properties & 4) != 0) return identity();
    float t;
    t = m01; m01 = m10; m10 = t;
    t = m02; m02 = m20; m20 = t;
    t = m03; m03 = m30; m30 = t;
    t = m12; m12 = m21; m21 = t;
    t = m13; m13 = m31; m31 = t;
    t = m23; m23 = m32; m32 = t;
    properties = 0;
    return this;
  }

  /** {@code mul(Matrix4fc)}: {@code this = this * r}, through JOML's property dispatch. */
  public Mat4 mul(Mat4 r) {
    if ((properties & 4) != 0) return set(r);
    if ((r.properties & 4) != 0) return this;
    if ((properties & 8) != 0 && (r.properties & 2) != 0) return mulTranslationAffine(r);
    if ((properties & 2) != 0 && (r.properties & 2) != 0) return mulAffine(r);
    if ((properties & 1) != 0 && (r.properties & 2) != 0) throw new UnsupportedOperationException("perspective matrix");
    if ((r.properties & 2) != 0) return mulAffineR(r);
    return mul0(r);
  }

  private Mat4 mulTranslationAffine(Mat4 r) {
    float n30 = r.m30 + m30, n31 = r.m31 + m31, n32 = r.m32 + m32;
    m00 = r.m00; m01 = r.m01; m02 = r.m02;
    m10 = r.m10; m11 = r.m11; m12 = r.m12;
    m20 = r.m20; m21 = r.m21; m22 = r.m22;
    m30 = n30; m31 = n31; m32 = n32;
    properties = 2 | r.properties & 0x10;
    return this;
  }

  private Mat4 mulAffine(Mat4 r) {
    float a00 = m00, a01 = m01, a02 = m02, a10 = m10, a11 = m11, a12 = m12, a20 = m20, a21 = m21, a22 = m22;
    float n00 = fma(a00, r.m00, fma(a10, r.m01, a20 * r.m02));
    float n01 = fma(a01, r.m00, fma(a11, r.m01, a21 * r.m02));
    float n02 = fma(a02, r.m00, fma(a12, r.m01, a22 * r.m02));
    float n10 = fma(a00, r.m10, fma(a10, r.m11, a20 * r.m12));
    float n11 = fma(a01, r.m10, fma(a11, r.m11, a21 * r.m12));
    float n12 = fma(a02, r.m10, fma(a12, r.m11, a22 * r.m12));
    float n20 = fma(a00, r.m20, fma(a10, r.m21, a20 * r.m22));
    float n21 = fma(a01, r.m20, fma(a11, r.m21, a21 * r.m22));
    float n22 = fma(a02, r.m20, fma(a12, r.m21, a22 * r.m22));
    float n30 = fma(a00, r.m30, fma(a10, r.m31, fma(a20, r.m32, m30)));
    float n31 = fma(a01, r.m30, fma(a11, r.m31, fma(a21, r.m32, m31)));
    float n32 = fma(a02, r.m30, fma(a12, r.m31, fma(a22, r.m32, m32)));
    m00 = n00; m01 = n01; m02 = n02;
    m10 = n10; m11 = n11; m12 = n12;
    m20 = n20; m21 = n21; m22 = n22;
    m30 = n30; m31 = n31; m32 = n32;
    properties = 2 | properties & r.properties & 0x10;
    return this;
  }

  private Mat4 mulAffineR(Mat4 r) {
    float n00 = fma(m00, r.m00, fma(m10, r.m01, m20 * r.m02));
    float n01 = fma(m01, r.m00, fma(m11, r.m01, m21 * r.m02));
    float n02 = fma(m02, r.m00, fma(m12, r.m01, m22 * r.m02));
    float n03 = fma(m03, r.m00, fma(m13, r.m01, m23 * r.m02));
    float n10 = fma(m00, r.m10, fma(m10, r.m11, m20 * r.m12));
    float n11 = fma(m01, r.m10, fma(m11, r.m11, m21 * r.m12));
    float n12 = fma(m02, r.m10, fma(m12, r.m11, m22 * r.m12));
    float n13 = fma(m03, r.m10, fma(m13, r.m11, m23 * r.m12));
    float n20 = fma(m00, r.m20, fma(m10, r.m21, m20 * r.m22));
    float n21 = fma(m01, r.m20, fma(m11, r.m21, m21 * r.m22));
    float n22 = fma(m02, r.m20, fma(m12, r.m21, m22 * r.m22));
    float n23 = fma(m03, r.m20, fma(m13, r.m21, m23 * r.m22));
    float n30 = fma(m00, r.m30, fma(m10, r.m31, fma(m20, r.m32, m30)));
    float n31 = fma(m01, r.m30, fma(m11, r.m31, fma(m21, r.m32, m31)));
    float n32 = fma(m02, r.m30, fma(m12, r.m31, fma(m22, r.m32, m32)));
    float n33 = fma(m03, r.m30, fma(m13, r.m31, fma(m23, r.m32, m33)));
    assign(n00, n01, n02, n03, n10, n11, n12, n13, n20, n21, n22, n23, n30, n31, n32, n33);
    properties &= 0xFFFFFFE2;
    return this;
  }

  private Mat4 mul0(Mat4 r) {
    float n00 = fma(m00, r.m00, fma(m10, r.m01, fma(m20, r.m02, m30 * r.m03)));
    float n01 = fma(m01, r.m00, fma(m11, r.m01, fma(m21, r.m02, m31 * r.m03)));
    float n02 = fma(m02, r.m00, fma(m12, r.m01, fma(m22, r.m02, m32 * r.m03)));
    float n03 = fma(m03, r.m00, fma(m13, r.m01, fma(m23, r.m02, m33 * r.m03)));
    float n10 = fma(m00, r.m10, fma(m10, r.m11, fma(m20, r.m12, m30 * r.m13)));
    float n11 = fma(m01, r.m10, fma(m11, r.m11, fma(m21, r.m12, m31 * r.m13)));
    float n12 = fma(m02, r.m10, fma(m12, r.m11, fma(m22, r.m12, m32 * r.m13)));
    float n13 = fma(m03, r.m10, fma(m13, r.m11, fma(m23, r.m12, m33 * r.m13)));
    float n20 = fma(m00, r.m20, fma(m10, r.m21, fma(m20, r.m22, m30 * r.m23)));
    float n21 = fma(m01, r.m20, fma(m11, r.m21, fma(m21, r.m22, m31 * r.m23)));
    float n22 = fma(m02, r.m20, fma(m12, r.m21, fma(m22, r.m22, m32 * r.m23)));
    float n23 = fma(m03, r.m20, fma(m13, r.m21, fma(m23, r.m22, m33 * r.m23)));
    float n30 = fma(m00, r.m30, fma(m10, r.m31, fma(m20, r.m32, m30 * r.m33)));
    float n31 = fma(m01, r.m30, fma(m11, r.m31, fma(m21, r.m32, m31 * r.m33)));
    float n32 = fma(m02, r.m30, fma(m12, r.m31, fma(m22, r.m32, m32 * r.m33)));
    float n33 = fma(m03, r.m30, fma(m13, r.m31, fma(m23, r.m32, m33 * r.m33)));
    assign(n00, n01, n02, n03, n10, n11, n12, n13, n20, n21, n22, n23, n30, n31, n32, n33);
    properties = 0;
    return this;
  }

  private void assign(float n00, float n01, float n02, float n03, float n10, float n11, float n12, float n13,
                      float n20, float n21, float n22, float n23, float n30, float n31, float n32, float n33) {
    m00 = n00; m01 = n01; m02 = n02; m03 = n03;
    m10 = n10; m11 = n11; m12 = n12; m13 = n13;
    m20 = n20; m21 = n21; m22 = n22; m23 = n23;
    m30 = n30; m31 = n31; m32 = n32; m33 = n33;
  }

  /** {@code translate(x, y, z)}: {@code this = this * T(x, y, z)}. */
  public Mat4 translate(float x, float y, float z) {
    if ((properties & 4) != 0) {
      setIdentity();
      m30 = x; m31 = y; m32 = z;
      properties = 26;
      return this;
    }
    m30 = fma(m00, x, fma(m10, y, fma(m20, z, m30)));
    m31 = fma(m01, x, fma(m11, y, fma(m21, z, m31)));
    m32 = fma(m02, x, fma(m12, y, fma(m22, z, m32)));
    m33 = fma(m03, x, fma(m13, y, fma(m23, z, m33)));
    properties &= 0xFFFFFFFA;
    return this;
  }

  private static boolean absEqualsOne(float r) {
    return (Float.floatToRawIntBits(r) & Integer.MAX_VALUE) == 1065353216;
  }

  /** {@code scale(x, y, z)}: {@code this = this * S(x, y, z)}. */
  public Mat4 scale(float x, float y, float z) {
    boolean one = absEqualsOne(x) && absEqualsOne(y) && absEqualsOne(z);
    if ((properties & 4) != 0) {
      setIdentity();
      m00 = x; m11 = y; m22 = z;
      properties = 2 | (one ? 16 : 0);
      return this;
    }
    m00 *= x; m01 *= x; m02 *= x; m03 *= x;
    m10 *= y; m11 *= y; m12 *= y; m13 *= y;
    m20 *= z; m21 *= z; m22 *= z; m23 *= z;
    properties &= ~(0xD | (one ? 0 : 16));
    return this;
  }

  /** {@code rotateX(ang)}; from identity or a translation, {@code rotationX} (then the translation put back). */
  public Mat4 rotateX(float ang) {
    float s = (float) Math.sin(ang), c = cosFromSin(s, ang);
    if ((properties & 0xC) != 0) return rotation(0, s, c);
    float n10 = m10 * c + m20 * s, n11 = m11 * c + m21 * s, n12 = m12 * c + m22 * s, n13 = m13 * c + m23 * s;
    m20 = m10 * -s + m20 * c; m21 = m11 * -s + m21 * c; m22 = m12 * -s + m22 * c; m23 = m13 * -s + m23 * c;
    m10 = n10; m11 = n11; m12 = n12; m13 = n13;
    properties &= 0xFFFFFFF2;
    return this;
  }

  public Mat4 rotateY(float ang) {
    float s = (float) Math.sin(ang), c = cosFromSin(s, ang);
    if ((properties & 0xC) != 0) return rotation(1, s, c);
    float n00 = m00 * c + m20 * -s, n01 = m01 * c + m21 * -s, n02 = m02 * c + m22 * -s, n03 = m03 * c + m23 * -s;
    m20 = m00 * s + m20 * c; m21 = m01 * s + m21 * c; m22 = m02 * s + m22 * c; m23 = m03 * s + m23 * c;
    m00 = n00; m01 = n01; m02 = n02; m03 = n03;
    properties &= 0xFFFFFFF2;
    return this;
  }

  /** {@code rotateZ(ang)} = {@code rotateTowardsXY(sin, cos)}. */
  public Mat4 rotateZ(float ang) {
    float s = (float) Math.sin(ang), c = cosFromSin(s, ang);
    if ((properties & 0xC) != 0) return rotation(2, s, c);
    float n00 = m00 * c + m10 * s, n01 = m01 * c + m11 * s, n02 = m02 * c + m12 * s, n03 = m03 * c + m13 * s;
    m10 = m00 * -s + m10 * c; m11 = m01 * -s + m11 * c; m12 = m02 * -s + m12 * c; m13 = m03 * -s + m13 * c;
    m00 = n00; m01 = n01; m02 = n02; m03 = n03;
    properties &= 0xFFFFFFF2;
    return this;
  }

  /** {@code rotationX/Y/Z(ang)}, keeping the translation when this was a translation ({@code setTranslation}). */
  private Mat4 rotation(int axis, float s, float c) {
    float x = m30, y = m31, z = m32;
    boolean translation = (properties & 4) == 0;
    setIdentity();
    switch (axis) {
      case 0 -> { m11 = c; m12 = s; m21 = -s; m22 = c; }
      case 1 -> { m00 = c; m02 = -s; m20 = s; m22 = c; }
      default -> { m00 = c; m01 = s; m10 = -s; m11 = c; }
    }
    properties = 18;
    if (translation) {
      m30 = x; m31 = y; m32 = z;
      properties &= 0xFFFFFFFA;
    }
    return this;
  }

  /** {@code invert()}, through JOML's property dispatch. */
  public Mat4 invert() {
    if ((properties & 4) != 0) return identity();
    if ((properties & 8) != 0) {
      m30 = -m30; m31 = -m31; m32 = -m32;
      properties = 26;
      return this;
    }
    if ((properties & 0x10) != 0) return invertOrthonormal();
    if ((properties & 2) != 0) return invertAffine();
    if ((properties & 1) != 0) throw new UnsupportedOperationException("perspective matrix");
    return invertGeneric();
  }

  private Mat4 invertOrthonormal() {
    float n30 = -(m00 * m30 + m01 * m31 + m02 * m32);
    float n31 = -(m10 * m30 + m11 * m31 + m12 * m32);
    float n32 = -(m20 * m30 + m21 * m31 + m22 * m32);
    assign(m00, m10, m20, 0, m01, m11, m21, 0, m02, m12, m22, 0, n30, n31, n32, 1);
    properties = 18;
    return this;
  }

  private Mat4 invertAffine() {
    float m11m00 = m00 * m11, m10m01 = m01 * m10, m10m02 = m02 * m10, m12m00 = m00 * m12, m12m01 = m01 * m12, m11m02 = m02 * m11;
    float det = (m11m00 - m10m01) * m22 + (m10m02 - m12m00) * m21 + (m12m01 - m11m02) * m20;
    float s = 1.0f / det;
    float m10m22 = m10 * m22, m10m21 = m10 * m21, m11m22 = m11 * m22, m11m20 = m11 * m20, m12m21 = m12 * m21, m12m20 = m12 * m20;
    float m20m02 = m20 * m02, m20m01 = m20 * m01, m21m02 = m21 * m02, m21m00 = m21 * m00, m22m01 = m22 * m01, m22m00 = m22 * m00;
    float n31 = (m20m02 * m31 - m20m01 * m32 + m21m00 * m32 - m21m02 * m30 + m22m01 * m30 - m22m00 * m31) * s;
    float n32 = (m11m02 * m30 - m12m01 * m30 + m12m00 * m31 - m10m02 * m31 + m10m01 * m32 - m11m00 * m32) * s;
    float n30 = (m10m22 * m31 - m10m21 * m32 + m11m20 * m32 - m11m22 * m30 + m12m21 * m30 - m12m20 * m31) * s;
    assign((m11m22 - m12m21) * s, (m21m02 - m22m01) * s, (m12m01 - m11m02) * s, 0,
        (m12m20 - m10m22) * s, (m22m00 - m20m02) * s, (m10m02 - m12m00) * s, 0,
        (m10m21 - m11m20) * s, (m20m01 - m21m00) * s, (m11m00 - m10m01) * s, 0, n30, n31, n32, 1);
    properties = 2;
    return this;
  }

  /** {@code invertGenericThis}. */
  private Mat4 invertGeneric() {
    float a = m00 * m11 - m01 * m10, b = m00 * m12 - m02 * m10, c = m00 * m13 - m03 * m10;
    float d = m01 * m12 - m02 * m11, e = m01 * m13 - m03 * m11, f = m02 * m13 - m03 * m12;
    float g = m20 * m31 - m21 * m30, h = m20 * m32 - m22 * m30, i = m20 * m33 - m23 * m30;
    float j = m21 * m32 - m22 * m31, k = m21 * m33 - m23 * m31, l = m22 * m33 - m23 * m32;
    float det = a * l - b * k + c * j + d * i - e * h + f * g;
    det = 1.0f / det;
    assign(fma(m11, l, fma(-m12, k, m13 * j)) * det, fma(-m01, l, fma(m02, k, -m03 * j)) * det,
        fma(m31, f, fma(-m32, e, m33 * d)) * det, fma(-m21, f, fma(m22, e, -m23 * d)) * det,
        fma(-m10, l, fma(m12, i, -m13 * h)) * det, fma(m00, l, fma(-m02, i, m03 * h)) * det,
        fma(-m30, f, fma(m32, c, -m33 * b)) * det, fma(m20, f, fma(-m22, c, m23 * b)) * det,
        fma(m10, k, fma(-m11, i, m13 * g)) * det, fma(-m00, k, fma(m01, i, -m03 * g)) * det,
        fma(m30, e, fma(-m31, c, m33 * a)) * det, fma(-m20, e, fma(m21, c, -m23 * a)) * det,
        fma(-m10, j, fma(m11, h, -m12 * g)) * det, fma(m00, j, fma(-m01, h, m02 * g)) * det,
        fma(-m30, d, fma(m31, b, -m32 * a)) * det, fma(m20, d, fma(-m21, b, m22 * a)) * det);
    properties = 0;
    return this;
  }

  /** {@code get(int index, FloatBuffer)}: column-major at {@code index}. */
  public void get(int index, FloatBuffer buf) {
    buf.put(index, m00).put(index + 1, m01).put(index + 2, m02).put(index + 3, m03)
        .put(index + 4, m10).put(index + 5, m11).put(index + 6, m12).put(index + 7, m13)
        .put(index + 8, m20).put(index + 9, m21).put(index + 10, m22).put(index + 11, m23)
        .put(index + 12, m30).put(index + 13, m31).put(index + 14, m32).put(index + 15, m33);
  }

  /**
   * {@code Matrix4f.transform(Vector4f)} = {@code Vector4f.mul(Matrix4fc)}: the affine path when the matrix is affine
   * ({@code w} kept), else the generic one; nested {@code fma} as JOML 1.9.25.
   */
  public Vec4 transform(Vec4 v) {
    float x = v.x, y = v.y, z = v.z, w = v.w;
    float rx = fma(m00, x, fma(m10, y, fma(m20, z, m30 * w)));
    float ry = fma(m01, x, fma(m11, y, fma(m21, z, m31 * w)));
    float rz = fma(m02, x, fma(m12, y, fma(m22, z, m32 * w)));
    if ((properties & 2) != 0) return v.set(rx, ry, rz, w);
    float rw = fma(m03, x, fma(m13, y, fma(m23, z, m33 * w)));
    return v.set(rx, ry, rz, rw);
  }
}
