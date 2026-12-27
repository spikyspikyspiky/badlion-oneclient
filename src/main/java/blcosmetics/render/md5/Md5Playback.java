package blcosmetics.render.md5;

import blcosmetics.render.md5.Md5Mesh.Joint;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * One wearer's position in one MD5 animation and the joint poses there: {@code ahq_0}, ported whole
 * (research/src/net/badlion/a/ahq_0.java:17-254). {@code cAA} is the position in seconds; {@code cAB} the wrap length;
 * {@link #step} ({@code dW}) advances it by a signed time step and re-poses the joints. Field names keep Badlion's so
 * the port can be checked line by line.
 */
public final class Md5Playback {
  /**
   * How a driver plays an animation ({@code aDM.b}, aDM.java:189-221). Identity matters: Badlion compares specs with
   * {@code Object.equals}, which {@code aDM.b} doesn't override, so a driver keeps one instance per animation and a fresh
   * instance (the pets' {@code FRAME_CYCLE}) always counts as a different animation.
   */
  public static final class Spec {
    final String location;
    int cwe = -1;
    int cwf, cwg, cwh;
    boolean cwi = true;
    boolean cwj = false;

    /** {@code aDM.b(String)}: {@link #init} without ping-pong. */
    public Spec(String location) {
      this.location = location;
      this.cwj = true;
      this.cwi = false;
    }

    /** {@code aDM.b(String, int)}: {@link #u} with {@code cwe} extra frames, ping-pong. */
    public Spec(String location, int cwe) {
      this.location = location;
      this.cwe = cwe;
    }

    /** {@code aDM.b(String, int, boolean)}. */
    public Spec(String location, int cwe, boolean cwi) {
      this.location = location;
      this.cwe = cwe;
      this.cwi = cwi;
    }

    /** {@code aDM.b(String, int, int, int)}: {@link #ap}, the {@code dY} rest-and-loop playback. */
    public Spec(String location, int cwf, int cwg, int cwh) {
      this.location = location;
      this.cwf = cwf;
      this.cwg = cwg;
      this.cwh = cwh;
    }

    public String location() {
      return location;
    }
  }

  private final Joint[] cAx;
  private final Md5Anim cAy;
  private int cwe;
  private boolean cAz;
  private float cAA;
  private float cAB;
  private int cwf, cwg, cwh;
  private boolean cwi;
  private final Spec cAC;

  /** {@code aDM.a(aDK, c, ada, aCV)} (aDM.java:112-119): a new playback configured from its spec. */
  public static Md5Playback of(Md5Anim anim, Spec spec) {
    Md5Playback p = new Md5Playback(anim, spec);
    if (spec.cwe != -1) p.u(spec.cwe, spec.cwi);
    else if (spec.cwj) p.init(spec.cwi);
    else p.ap(spec.cwf, spec.cwg, spec.cwh);
    return p;
  }

  private Md5Playback(Md5Anim anim, Spec spec) {
    this.cAy = anim;
    this.cAC = spec;
    this.cAx = new Joint[anim.numJoints];
  }

  /** {@code init(boolean)}: {@code cwe} becomes the frame count, so the wrap covers twice the clip. */
  void init(boolean bl) {
    int n2 = cAy.numFrames, n3 = cAy.frameRate;
    cwe = n2;
    cAB = (float) (n2 + cwe) / (float) n3;
    cAA = cAB - 0.001f;
    cwg = n2;
    cwf = cwe;
    cwi = bl;
    byk();
  }

  /** {@code ap}: the {@code dY} playback (rest frames {@code cwf..cwg}, loop restart {@code cwh}). */
  void ap(int n2, int n3, int n4) {
    int n5 = cAy.numFrames, n6 = cAy.frameRate;
    cAB = (float) n5 / (float) n6;
    cAA = 0.0f;
    cwg = n3;
    cwf = n2;
    cwh = n4;
    cwi = true;
    byk();
  }

  /** {@code u}: the {@code dW} playback with {@code n2} extra frames. */
  void u(int n2, boolean bl) {
    int n3 = cAy.numFrames, n4 = cAy.frameRate;
    cwe = n2;
    cAB = (float) (n3 + cwe) / (float) n4;
    cAA = cAB - 0.001f;
    cwg = n3;
    cwf = cwe;
    cwi = bl;
    byk();
  }

  /** {@code byk}: reset the poses to frame 0. */
  private void byk() {
    Joint[] first = cAy.frames[0];
    for (int i = 0; i < cAy.numJoints; i++) cAx[i] = new Joint().copy(first[i]);
  }

  /**
   * {@code dX}: the MD5 cape's sneak tilt of its main mesh, {@code f2} degrees about X, eased off by how far the
   * position is outside the rest frames {@code cwf..cwg}. Badlion calls it with 30 before and -30 after the draw.
   */
  public void dX(float f2) {
    float f3 = 20.0f;
    float f4 = cAA * (float) cAy.frameRate;
    float f5 = f4 < (float) cwf ? (float) cwf - f4 : (f4 > (float) cwg ? (float) cwg - f4 : 0.0f);
    f5 = Math.min(f3, Math.abs(f5));
    GlStateManager.rotatef(f2 * (f3 - f5) / f3, 1.0f, 0.0f, 0.0f);
  }

  /** {@code dY}: the dynamic-curve cape playback (moving loops past {@code cwh}; standing rewinds to rest). */
  boolean dY(float f2) {
    int n2 = cAy.numFrames;
    int n3 = cAy.frameRate;
    float f3 = cAA;
    int n4 = cwh;
    int n5 = cwg + 1;
    float f4 = (float) cwg / (float) n3;
    if ((f2 = (float) ((double) f2 / 1.5)) > 0.0f || !cAz && cAA > (float) n4 / (float) n3 && cAA < (float) (cwg + 2) / (float) n3) {
      if (!cAz && cAA > f4 && cAA < (float) (cwg + 2) / (float) n3) {
        cAA -= (float) (cwg - cwf + 1) / (float) n3;
      } else if (cAz && cAA > f4) {
        cAA -= f2 * 2.0f;
        if (cAA < 0.0f) cAA = 0.0f;
        if (cAA < f4) cAz = false;
      }
      cAA += Math.abs(f2);
      cAA %= cAB;
    } else if (f2 <= 0.0f) {
      if (cAA < (float) (n4 / 2) / (float) n3) {
        if (cAA + f2 > 0.0f) {
          cAA += f2;
          cAz = true;
        } else {
          cAz = false;
        }
      } else if (cAA + -f2 < cAB) {
        if (cAA + -f2 > (float) (n4 + 1) / (float) n3 && cAA < (float) (n4 + 1) / (float) n3) {
          cAA += (float) (n5 - n4 - 1) / (float) n3;
        }
        cAA -= f2;
        if (cAA >= cAB) cAA = cAB - 0.001f;
        cAz = true;
      } else {
        cAz = false;
      }
    }
    int n6 = (int) (cAA * (float) n3);
    float f5 = cAA % (1.0f / (float) n3) * (float) n3;
    if (cAz && n6 == n4) i(n4, n5, f5);
    else i(n6 % n2, (n6 + 1) % n2, f5);
    return f3 != cAA;
  }

  /** {@code dW}: advance by {@code f2} seconds (negative rewinds); true when the position moved. */
  public boolean step(float f2) {
    if (cwe == 0) return dY(f2);
    int n2 = cAy.numFrames;
    if (n2 < 1) return false;
    int n3 = cAy.frameRate;
    float f3 = cAA;
    if (f2 < 0.0f) {
      if (cAA > cAB / 2.0f) {
        if (cAA + -f2 < cAB) cAA += -f2;
        cAz = cAA + -f2 < cAB;
      } else {
        if (cAA + f2 > 0.0f) cAA += f2;
        cAz = cAA + f2 > 0.0f;
      }
    } else if (f2 > 0.0f) {
      if (!cAz && cAA > (float) n2 / (float) n3) {
        if (cwi) {
          if (cAA < (float) (n2 + cwe - 2) / (float) n3) cAA -= (float) (n2 - cwe) / (float) n3;
        } else {
          cAA -= (float) n2 / (float) n3;
        }
      } else if (cAz && cAA > cAB / 2.0f) {
        cAA = cAB - cAA;
      }
      cAz = false;
      cAA += f2;
      cAA %= cAB;
    }
    int n4 = (int) Math.floor(cAA * (float) n3);
    float f4 = cAA * (float) n3 % 1.0f;
    int n5 = hX(n4) % n2;
    int n6 = hX(n4 + 1) % n2;
    i(n5, n6, f4);
    return f3 != cAA;
  }

  /** {@code i}: blend frames {@code n2} and {@code n3} into the current poses. */
  void i(int n2, int n3, float f2) {
    Joint[] a = cAy.frames[n2], b = cAy.frames[n3];
    for (int k = 0; k < cAy.numJoints; k++) Joint.blend(a[k], b[k], f2, cAx[k]);
  }

  /** {@code hX}: map an extended frame index onto the clip, mirrored when ping-ponging ({@code cwi}). */
  private int hX(int n2) {
    int n3 = cAy.numFrames;
    if ((n2 %= n3 + cwe) >= n3) n2 = cwi ? n3 + cwe - n2 : n2 - n3;
    return n2;
  }

  /** {@code byc}: back to the start. */
  void reset() {
    cAA = 0.0f;
  }

  /** {@code bye}: the position in seconds. */
  public float position() {
    return cAA;
  }

  /** {@code byd}: the current poses (updated in place). */
  Joint[] poses() {
    return cAx;
  }

  /** {@code bym}. */
  public Spec spec() {
    return cAC;
  }

  /** {@code byn().byg()}. */
  public int frameRate() {
    return cAy.frameRate;
  }
}
