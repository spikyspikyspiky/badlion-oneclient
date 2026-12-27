package blcosmetics.net;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Badlion's version service: the OptiFine superhash comes from GetMinecraftClientVersions' 1.8.9 PRODUCTION4 entry, the
 * CheckForBundleUpdateV4 request has the launcher's fields in its order, the sealed
 * reply decrypts under the reply key, and the assets build and client version come from its URLs (fixtures saved from a
 * real launch's reply, which holds no tokens). A signed-out reply names nothing, and untrusted hosts don't count.
 */
public final class BadlionVersionsTest {
  public static void main(String[] args) throws Exception {
    check(List.copyOf(BadlionVersions.request("4.5.13", "aa").keySet()).equals(List.of("uuid", "jwt", "jarHash", "blcJarSuperHash",
        "blcOptifineJarSuperHash", "mcVersion", "buildType", "optifineSuperHash", "launcherVersion")), "the launcher's fields, in order");
    check(BadlionVersions.request("4.5.13", "aa").get("buildType").getAsString().equals("PRODUCTION4"), "Badlion 1.8.9's build type");
    String versions = Files.readString(Path.of("tests/fixtures/version-service-client-versions.json"));
    check(BadlionVersions.optifineSuperhash(versions).equals("aa25a8a5f120a61c003e2174e5d76bd9"),
        "the OptiFine superhash of 1.8.9 PRODUCTION4, not PRODUCTION or 1.12.2");
    check(BadlionVersions.optifineSuperhash("{\"versions\":[]}").isEmpty() && BadlionVersions.optifineSuperhash("x").isEmpty(), "none");

    String plain = Files.readString(Path.of("tests/fixtures/version-service-reply.json")).trim();
    String unsealed = BadlionVersions.unseal(Files.readString(Path.of("tests/fixtures/version-service-reply.sealed")));
    check(unsealed.equals(plain), "the sealed reply decrypts under the reply key");
    BadlionVersions.Answer a = BadlionVersions.parse(unsealed).orElseThrow();
    check(a.assetsBuild().equals("PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986"), "assets build: " + a);
    check(a.clientVersion().equals("v4.4.4-f8775e4-PRODUCTION4"), "client version: " + a);

    check(BadlionVersions.parse(Files.readString(Path.of("tests/fixtures/version-service-reply-signed-out.json"))).isEmpty(),
        "a signed-out reply names no build");
    Optional<BadlionVersions.Answer> evil = BadlionVersions.parse(
        "{\"assetsJsonDownloadUrls\":[\"https://evil.example/common-assets-v2/X-v1-abc-X-9999-assets.json\"]}");
    check(evil.isEmpty(), "an index URL off badlion.net doesn't count");
    check(BadlionVersions.parse("not json").isEmpty(), "garbage names nothing");

    check("4.5.13".equals(BadlionVersions.feedVersion("version: 4.5.13\nfiles:\n  - url: x.zip\n")), "feed version");
    check(BadlionVersions.newer("4.5.13", "4.10.0").equals("4.10.0") && BadlionVersions.newer("4.5.13", null).equals("4.5.13"), "newer");
    check(BadlionVersions.feedUrl("Mac OS X").endsWith("/beta-mac.yml") && BadlionVersions.feedUrl("Windows 11").endsWith("/latest.yml")
        && BadlionVersions.feedUrl("Linux").endsWith("/latest-linux.yml"), "Lunar's channel per OS");
    System.out.println("BadlionVersionsTest passed");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
