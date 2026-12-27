package blcosmetics.diff;

import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * HD skins' conversion: Badlion's {@code aak_0.l(image)} (1.8: {@code aak_0.m}, aak_0.java:96-170) against the mod's
 * {@code HdSkins.convert}, pixel for pixel, on seeded random skins at every size an HD skin comes in (2:1 legacy and
 * square, 64 to 1024 wide), with see-through pixels both present and absent in the overlay areas.
 */
final class DiffHdSkins implements BadlionDiff.Comparison {
  @Override public String name() { return "HD skins"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aak_0.l`/`m` (with `a`/`b` area passes)", "`HdSkins.convert`");
    Object bl = R.allocate(env.type("aAk"));
    java.lang.reflect.Method convert = R.method(Class.forName("blcosmetics.render.HdSkins"), "convert", BufferedImage.class);
    int[][] sizes = {{64, 32}, {64, 64}, {128, 64}, {128, 128}, {256, 256}, {512, 256}, {1024, 1024}};
    for (int[] size : sizes)
      for (boolean holes : new boolean[] {false, true}) {
        Random rnd = new Random(size[0] * 31L + size[1] + (holes ? 7 : 0));
        BufferedImage in = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size[1]; y++)
          for (int x = 0; x < size[0]; x++) in.setRGB(x, y, (holes ? rnd.nextInt() : rnd.nextInt() | 0xFF000000));
        BufferedImage b = (BufferedImage) R.call(bl, "l", copy(in));
        BufferedImage m = (BufferedImage) R.invoke(convert, null, copy(in));
        String where = size[0] + "x" + size[1] + (holes ? " with see-through pixels" : " opaque");
        if (b.getWidth() != m.getWidth() || b.getHeight() != m.getHeight()) {
          r.diff("size", where + ": Badlion " + b.getWidth() + "x" + b.getHeight() + ", mod " + m.getWidth() + "x" + m.getHeight());
          continue;
        }
        long bad = 0;
        for (int y = 0; y < b.getHeight(); y++)
          for (int x = 0; x < b.getWidth(); x++)
            if (b.getRGB(x, y) != m.getRGB(x, y) && bad++ == 0)
              r.diff("pixels", where + " at " + x + "," + y + ": Badlion " + Integer.toHexString(b.getRGB(x, y)) + ", mod " + Integer.toHexString(m.getRGB(x, y)));
        r.count("pixels", (long) b.getWidth() * b.getHeight());
        r.count("skins");
      }
  }

  private static BufferedImage copy(BufferedImage in) {
    BufferedImage c = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
    c.getGraphics().drawImage(in, 0, 0, null);
    return c;
  }
}
