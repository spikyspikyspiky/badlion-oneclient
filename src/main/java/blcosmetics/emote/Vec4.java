package blcosmetics.emote;

/** The JOML 1.9.25 {@code Vector4f} operations Badlion's emote classes use; mutable, like JOML's. */
public final class Vec4 {
  public float x, y, z, w;

  public Vec4() {}

  public Vec4(float x, float y, float z, float w) {
    set(x, y, z, w);
  }

  public Vec4(Vec4 o) {
    set(o);
  }

  public Vec4 set(float x, float y, float z, float w) {
    this.x = x;
    this.y = y;
    this.z = z;
    this.w = w;
    return this;
  }

  public Vec4 set(Vec4 o) {
    return set(o.x, o.y, o.z, o.w);
  }

  public Vec4 add(float x, float y, float z, float w) {
    return set(this.x + x, this.y + y, this.z + z, this.w + w);
  }

  public Vec4 add(Vec4 o) {
    return add(o.x, o.y, o.z, o.w);
  }

  public Vec4 sub(float x, float y, float z, float w) {
    return set(this.x - x, this.y - y, this.z - z, this.w - w);
  }

  public Vec4 mul(float s) {
    return set(x * s, y * s, z * s, w * s);
  }
}
