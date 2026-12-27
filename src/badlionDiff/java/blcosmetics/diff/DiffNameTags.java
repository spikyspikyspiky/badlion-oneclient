package blcosmetics.diff;

import java.util.*;

/**
 * The name tag border: Badlion's {@code LH.a(x0, x1, y0, y1, aCM)} (LH.java:62-139, with the see-through alpha of
 * {@code LH.bC}) against the mod's {@code NameTagBorder}, for several border styles (Badlion's default; one colour;
 * striped and gradient, circular and diagonal; a chroma colour; a disabled colour), name tag boxes and clock times. Both
 * read the same style JSON (Badlion through Gson into {@code aCM}, as {@code aCV} reads {@code borderStyle}).
 */
final class DiffNameTags implements BadlionDiff.Comparison {
  @Override public String name() { return "Name tag borders"; }

  private static String colour(int argb, String mode, boolean enabled) {
    return String.format("{\"enabled\":%s,\"color\":{\"red\":%d,\"green\":%d,\"blue\":%d,\"alpha\":%d},\"mode\":\"%s\",\"colorModeSpeed\":0.6}",
        enabled, (byte) (argb >> 16), (byte) (argb >> 8), (byte) argb, (byte) (argb >> 24), mode);
  }

  private static final String[] STYLES = {
      null,
      "{\"mode\":\"MOD_COLOR\",\"modColors\":[" + colour(0xFF20C0FF, "STATIC", true) + "]}",
      "{\"mode\":\"STRIPED\",\"segmentWidth\":20,\"animationSpeed\":7,\"motionDirection\":\"CIRCULAR\",\"modColors\":["
          + colour(0xFFFF0000, "STATIC", true) + "," + colour(0xFF00FF00, "STATIC", true) + "," + colour(0xFF0000FF, "STATIC", true) + "," + colour(0x80FFFFFF, "STATIC", true) + "]}",
      "{\"mode\":\"GRADIENT\",\"segmentWidth\":6,\"animationSpeed\":13,\"motionDirection\":\"DIAGONAL\",\"modColors\":["
          + colour(0xFFFFAA00, "STATIC", true) + "," + colour(0xFF5500FF, "CHROMA", true) + "]}",
      "{\"mode\":\"STRIPED\",\"segmentWidth\":3,\"motionDirection\":\"DIAGONAL\",\"modColors\":["
          + colour(0xFF123456, "STATIC", false) + "," + colour(0xFFFFFFFF, "CHROMA", true) + "]}",
      "{\"mode\":\"GRADIENT\",\"segmentWidth\":45,\"animationSpeed\":2,\"modColors\":["
          + colour(0xFFFF00FF, "STATIC", true) + "," + colour(0xFF00FFFF, "STATIC", true) + "," + colour(0xFFFFFF00, "STATIC", true) + "]}"};

  private static final int[][] BOXES = {{-21, 21, -1, 8}, {-40, 40, -11, -2}, {0, 37, 0, 9}, {-6, 6, -1, 8}};

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`LH.a(x0, x1, y0, y1, aCM)`, `LH.bC`/`Mo`, `aCM`, `aCO.Z`", "`NameTagBorder.draw`, `Style`, `Colour.at`");
    DiffRender d = DiffRender.ready(env);
    Object profile = R.get(R.get(env.instance, "kQ"), "aRz");
    if (R.get(profile, "nameTags") == null) R.set(profile, "nameTags", R.allocate(env.type("afb"))); // off: borders shown
    Class<?> lh = env.type("LH"), acm = env.type("aCM");
    java.lang.reflect.Method draw = R.method(lh, "a", int.class, int.class, int.class, int.class, acm);
    Object gson = R.construct(env.bl.type("com.google.gson.Gson"), new Class<?>[0]);
    java.lang.reflect.Method fromJson = R.method(gson.getClass(), "fromJson", String.class, Class.class);
    java.lang.reflect.Method style = R.method(Class.forName("blcosmetics.render.NameTagBorder"), "style", blcosmetics.Equipped.class);
    java.lang.reflect.Method modDraw = R.method(Class.forName("blcosmetics.render.NameTagBorder"), "draw", int.class, int.class, int.class, int.class,
        Class.forName("blcosmetics.render.NameTagBorder$Style"));
    long base = Hooks.millis;
    for (int si = 0; si < STYLES.length; si++)
      for (int[] box : BOXES)
        for (boolean seeThrough : new boolean[] {false, true})
          for (long t : new long[] {0, 333, 1717, 4096}) {
            String where = "style " + si + " box " + Arrays.toString(box) + (seeThrough ? " see-through" : "") + " at " + t + " ms";
            Hooks.millis = base + t;
            Object bl = STYLES[si] == null ? R.construct(acm, new Class<?>[0]) : R.invoke(fromJson, gson, STYLES[si], acm);
            com.google.gson.JsonObject data = new com.google.gson.JsonObject();
            if (STYLES[si] != null) data.addProperty("borderStyle", STYLES[si]);
            Object mod = R.invoke(style, null, new blcosmetics.Equipped(1, blcosmetics.CosmeticType.INSIDER_NAMETAG_BORDER, data, new com.google.gson.JsonObject()));
            d.guiPass();
            if (seeThrough) R.callStatic(lh, "bC", 0.125f);
            R.invoke(draw, null, box[0], box[1], box[2], box[3], bl);
            if (seeThrough) R.callStatic(lh, "Mo");
            List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
            d.guiPass();
            if (seeThrough) R.callStatic(Class.forName("blcosmetics.render.NameTagBorder"), "lineWidth", 0.125f);
            R.invoke(modDraw, null, box[0], box[1], box[2], box[3], mod);
            if (seeThrough) R.callStatic(Class.forName("blcosmetics.render.NameTagBorder"), "resetLineWidth");
            List<GlRecorder.Draw> md = new ArrayList<>(GlRecorder.draws);
            r.count("triangles", Draws.compare(r, "border", where, bd, md, Draws.Options.ALL));
            r.count("borders");
          }
    Hooks.millis = base;
  }
}
