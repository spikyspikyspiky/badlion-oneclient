package blcosmetics.spray;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * One placed spray, {@code aFL} (research/src/net/badlion/a/aFL.java): the hit point on the block face, the face, the
 * block it sits on and the spray's id. The JSON fields are Badlion's (it sends and receives this object through Gson
 * as a {@code playCosmetic} / Track message's {@code extraData}); {@code index} and {@code ticksToLive} are transient.
 */
public final class Spray {
  final double x, y, z;
  final Face side;
  final int blockX, blockY, blockZ;
  final int sprayId;
  /** {@code aFL.ticksToLive}. ({@code aFL.index}/{@code nextId} only feed aFN's unused depth, see SprayRenderer.Quad.) */
  long ticksToLive = 200L;

  public Spray(double x, double y, double z, Face side, int blockX, int blockY, int blockZ, int sprayId) {
    this.x = x;
    this.y = y;
    this.z = z;
    this.side = side;
    this.blockX = blockX;
    this.blockY = blockY;
    this.blockZ = blockZ;
    this.sprayId = sprayId;
  }

  /** Badlion's Gson form ({@code db_2.iR.toJsonTree(aFL)}): declared fields in order, transient ones left out. */
  public JsonObject json() {
    JsonObject o = new JsonObject();
    o.addProperty("xCoord", x);
    o.addProperty("yCoord", y);
    o.addProperty("zCoord", z);
    o.addProperty("sideOfBlock", side.name());
    o.addProperty("centerBlockX", blockX);
    o.addProperty("centerBlockY", blockY);
    o.addProperty("centerBlockZ", blockZ);
    o.addProperty("sprayId", sprayId);
    return o;
  }

  /**
   * {@code db_2.iR.fromJson(extraData, aFL.class)} followed by {@code aFL.isComplete()}: null when a field is missing
   * or of the wrong kind (aBF.java:74-86 logs "Got incomplete spray data." and drops it).
   */
  static Spray parse(JsonElement e) {
    if (!(e instanceof JsonObject o)) return null;
    try {
      Double x = num(o, "xCoord"), y = num(o, "yCoord"), z = num(o, "zCoord");
      Double bx = num(o, "centerBlockX"), by = num(o, "centerBlockY"), bz = num(o, "centerBlockZ"), id = num(o, "sprayId");
      Face side = o.get("sideOfBlock") instanceof JsonPrimitive p && p.isString() ? Face.valueOf(p.getAsString()) : null;
      if (x == null || y == null || z == null || bx == null || by == null || bz == null || id == null || side == null) return null;
      return new Spray(x, y, z, side, integral(bx), integral(by), integral(bz), integral(id));
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }

  private static Double num(JsonObject o, String key) {
    return o.get(key) instanceof JsonPrimitive p && p.isNumber() ? p.getAsDouble() : null;
  }

  /** Gson's {@code Integer} adapter takes 12.0 as 12 and refuses 12.5. */
  private static int integral(double v) {
    if (v != Math.rint(v)) throw new IllegalArgumentException("not an integer");
    return (int) v;
  }

  /**
   * Badlion's facing enum {@code Xf} (decoded.jar; CFR's {@code xf_0}): vanilla's order, so a hit result's face maps
   * by ordinal ({@code ar_2.java:41}).
   */
  public enum Face {
    DOWN(Axis.Y), UP(Axis.Y), NORTH(Axis.Z), SOUTH(Axis.Z), WEST(Axis.X), EAST(Axis.X);

    final Axis axis;

    Face(Axis axis) {
      this.axis = axis;
    }

    /** {@code aFN}/{@code aFI}'s "positive" faces, whose UVs run the other way. */
    boolean flipped() {
      return this == UP || this == NORTH || this == EAST;
    }
  }

  enum Axis { X, Y, Z }
}
