package blcosmetics.asset;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Which assets build is used: the candidates are the version service's build, the launcher log's, cached indexes and
 * the baked one, newest (highest trailing id) first; a local install is used only when it is at least that new.
 */
public final class CdnBuildTest {
  static final String B1900 = "PRODUCTION3-v4.0.0-1111111-PRODUCTION3-1900", B2001 = "PRODUCTION3-v4.0.2-abcdef0-PRODUCTION3-2001",
      B2002 = "PRODUCTION3-v4.0.3-0fedcba-PRODUCTION3-2002";

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("blassets");
    Files.writeString(dir.resolve(B1900 + "-assets.json"), "{}");
    Path log = Files.createTempFile("launcher", ".log");
    Files.writeString(log, "[OK] [Utils::GetHosts] Found host: https://client-jars.badlion.net/common-assets-v2/" + B2001
        + "-assets.json\n[OK] [Utils::GetHosts] Found host: https://client-jars.badlion.net/common-assets-v2/\n");

    // candidates
    check(CdnAssets.builds(dir, List.of(log), null).equals(List.of(B2001, CdnAssets.BAKED, B1900)), "newest first");
    check(CdnAssets.builds(dir, List.of(log), B2002).get(0).equals(B2002), "the version service's newer build leads");
    check(CdnAssets.builds(dir, List.of(), null).get(0).equals(CdnAssets.BAKED), "an older cache loses to the baked build");
    Path newer = Files.createTempDirectory("blassets");
    Files.writeString(newer.resolve(B2001 + "-assets.json"), "{}");
    check(CdnAssets.builds(newer, List.of(), null).equals(List.of(B2001, CdnAssets.BAKED)), "a cached index newer than the baked build wins");
    check(CdnAssets.id(CdnAssets.BAKED) == 1986, "the build id is the trailing number");
    check(CdnAssets.buildOf("https://client-jars-cdn77.badlion.net/common-assets-v2/" + B2001 + "-assets.json").orElseThrow().equals(B2001),
        "the build in an index URL");

    // install vs CDN
    List<String> known = List.of(B2001, CdnAssets.BAKED);
    AssetSources.Choice older = AssetSources.choose(1986, known);
    check(!older.local() && older.newest().equals(B2001) && older.why().contains("1986"), "an older install loses to the CDN: " + older);
    check(AssetSources.choose(2001, known).local(), "an install as new as the newest known is used");
    check(AssetSources.choose(2002, known).local(), "a newer install is used");
    AssetSources.Choice none = AssetSources.choose(null, known);
    check(!none.local() && none.newest().equals(B2001), "no install: the CDN at the newest build");
    System.out.println("CdnBuildTest passed");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
