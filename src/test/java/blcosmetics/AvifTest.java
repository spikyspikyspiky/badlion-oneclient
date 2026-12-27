package blcosmetics;

import blcosmetics.asset.LocalBadlionAssets;
import blcosmetics.avif.AvifDecoder;
import blcosmetics.avif.Dav1dDecoder;
import blcosmetics.avif.ImageIoDecoder;
import java.nio.file.Files;
import java.util.Optional;

/**
 * AVIF decoding against the local Badlion install's files (skipped without one): a still image decodes the same with
 * dav1d and macOS ImageIO (within rounding of the YUV conversion), and an image sequence ImageIO can't open decodes to
 * cosmetics.json's frame count with dav1d.
 */
public final class AvifTest {
  public static void main(String[] args) throws Exception {
    Optional<LocalBadlionAssets> found = LocalBadlionAssets.find();
    Optional<Dav1dDecoder> dav1d = Dav1dDecoder.load(Files.createTempDirectory("blnatives"));
    if (found.isEmpty() || dav1d.isEmpty()) {
      System.out.println("AvifTest skipped (no Badlion install or dav1d)");
      return;
    }
    try (LocalBadlionAssets assets = found.get()) {
      String root = "assets/minecraft/blc/textures/cosmetics/";
      byte[] still = assets.read(root + "cloak/cloak_2.avif").orElseThrow();
      AvifDecoder.Image a = dav1d.get().decode(still);
      check(a.width() == 704 && a.height() == 736 && a.frames().size() == 1, "cape 2 is one 704 x 736 frame");
      Optional<ImageIoDecoder> imageIo = ImageIoDecoder.load();
      if (imageIo.isPresent()) {
        AvifDecoder.Image b = imageIo.get().decode(still);
        int max = 0;
        for (int i = 0; i < a.frames().get(0).length; i++) {
          int x = a.frames().get(0)[i], y = b.frames().get(0)[i];
          for (int s = 0; s < 32; s += 8) max = Math.max(max, Math.abs((x >>> s & 255) - (y >>> s & 255)));
        }
        check(max <= 3, "dav1d and ImageIO agree within 3 levels, got " + max);
      }
      byte[] sequence = assets.read(root + "cloak/147/cloak_147.avif").orElseThrow();
      AvifDecoder.Image seq = dav1d.get().decode(sequence);
      check(seq.frames().size() == 15, "cape 147 has cosmetics.json's 15 frames, got " + seq.frames().size());
      boolean differ = false;
      for (int i = 0; i < seq.frames().get(0).length && !differ; i++) differ = seq.frames().get(0)[i] != seq.frames().get(14)[i];
      check(differ, "frames differ");
    }
    System.out.println("AvifTest ok");
  }

  static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
