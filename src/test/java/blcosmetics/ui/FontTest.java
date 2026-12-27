package blcosmetics.ui;

import blcosmetics.asset.LocalBadlionAssets;
import java.nio.file.Files;
import java.util.Optional;

/**
 * The bundled FreeType loads and is 2.13.2; with a local Badlion install, glyphs and widths match what Badlion's own
 * libfreetype-jni produces for the same font and size (expected values taken from that library), the pixel size is the
 * truncated float size, and ascent comes from the chain's last face (Kurinto Sans for Roboto).
 */
public final class FontTest {
  public static void main(String[] args) throws Exception {
    Optional<FreeType> ft = FreeType.load(Files.createTempDirectory("blnatives"));
    check(ft.isPresent(), "bundled FreeType loads on this platform");
    check(ft.get().version().equals("2.13.2"), "FreeType 2.13.2, got " + ft.get().version());
    Optional<LocalBadlionAssets> found = LocalBadlionAssets.find();
    if (found.isEmpty()) {
      System.out.println("FontTest: glyph checks skipped (no Badlion install)");
      return;
    }
    try (LocalBadlionAssets assets = found.get()) {
      FreeType.Face roboto = ft.get().newFace(assets.read("assets/minecraft/blc/font/ttf/roboto/Roboto-Regular.ttf").orElseThrow());
      roboto.setPixelSizes(0, 18);
      FreeType.Glyph y = roboto.load(roboto.charIndex('Y'), FreeType.LOAD_RENDER);
      check(y.width() == 11 && y.rows() == 13 && y.left() == 0 && y.top() == 13 && y.advance26_6() == 704,
          "Roboto 'Y' at 18 px as Badlion's FreeType renders it: " + y);

      Fonts.init(assets, Files.createTempDirectory("blnatives"));
      check(Fonts.width(Fonts.Face.ROBOTO_REGULAR, 18f, "Your Cosmetics") == 126, "Roboto 18 'Your Cosmetics' is 126 px");
      check(Fonts.width(Fonts.Face.ROBOTO_REGULAR, 18.9f, "Your Cosmetics") == 126, "18.9 px is drawn at 18 px (fcvtzu)");
      check(Fonts.width(Fonts.Face.OPEN_SANS_SEMIBOLD, 13f, "Equipped") == 58, "Open Sans SemiBold 13 'Equipped' is 58 px");
      // Kurinto Sans Rg (2048 upem, ascender 2048, descender -768) is the metrics face, not Roboto (1900/-500).
      check(Fonts.ascent(Fonts.Face.ROBOTO_REGULAR, 18f) == 18f, "Roboto ascent at 18 comes from Kurinto Sans");
      check(Fonts.descent(Fonts.Face.ROBOTO_REGULAR, 18f) == -6.75f, "Roboto descent at 18 comes from Kurinto Sans");
    }
    System.out.println("FontTest passed");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
