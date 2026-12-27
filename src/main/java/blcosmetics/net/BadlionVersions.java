package blcosmetics.net;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.CdnAssets;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Which Badlion client and assets build is current, asked the way Badlion's launcher asks before every launch (also
 * when Lunar's launcher runs it: Lunar forks Badlion's native {@code launcher.node}, whose {@code checkForJarUpdates}
 * makes this call). Captured from a real launch through gRPC's own {@code secure_endpoint} trace, 2026-11-29
 * (review 29-stage11.md):
 * <ul>
 *   <li>{@code versionservice.MinecraftPatcherService/CheckForBundleUpdateV4} on {@code launchermessenger.badlion.net},
 *       the host every other Badlion call already uses;
 *   <li>the request is Badlion's usual sealed JSON ({@link BadlionApi#call}: AES-256-ECB with the protocol key, base64,
 *       protobuf field 1): {@code {uuid, jwt, jarHash, blcJarSuperHash, blcOptifineJarSuperHash, mcVersion, buildType,
 *       optifineSuperHash, launcherVersion}};
 *   <li>the reply's field 1 is base64 AES-256-ECB JSON under {@link #REPLY_KEY}, with {@code assetsJsonDownloadUrls}
 *       ({@code common-assets-v2/<build>-assets.json}) and {@code jsonDownloadUrls} ({@code versions/v3/<client>/...}).
 * </ul>
 * It needs the signed-in Badlion JWT and {@code optifineSuperHash}: the 1.8.9 PRODUCTION4 entry's
 * {@code optifineLibrarySuperhash} from {@code GetMinecraftClientVersions}, the anonymous call the native module makes
 * when it loads ({@link BadlionApi#minecraftClientVersions}). Without either the service answers
 * {@code launcherVersionSupported: false} and no URLs (probed in game, stage 11). The other hashes are those of the
 * installed Badlion jars; the mod has none, so they are empty, as for an install whose jars are missing.
 */
public final class BadlionVersions {
  /**
   * The version service's reply key (hex). The same 32 bytes Lunar's launcher uses to encrypt what it hands Badlion's
   * native module ({@code aL} in Lunar's main.js); shipped in every Lunar launcher, not a user secret.
   */
  static final String REPLY_KEY = "CE4DA329622C0FA7CDD2FB6777D8E227F7CAF20ABD911F8FAEE4F5B9AD6F5D3F";
  static final String METHOD = "versionservice.MinecraftPatcherService/CheckForBundleUpdateV4";
  /** Badlion's launcher version when this was written; the release feed may name a newer one. */
  static final String BAKED_LAUNCHER = "4.5.13";
  private static final Pattern CLIENT = Pattern.compile("/versions/v3/([A-Za-z0-9._-]+)/");
  private static final Pattern FEED_VERSION = Pattern.compile("(?m)^version:\\s*['\"]?(\\d{1,9}\\.\\d{1,9}\\.\\d{1,9})['\"]?\\s*$");

  private BadlionVersions() {}

  /** What the service names: the assets build ({@code PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986}) and client version. */
  public record Answer(String assetsBuild, String clientVersion) {}

  /**
   * Asks the version service as {@code id}: the client versions (for the OptiFine superhash), then
   * CheckForBundleUpdateV4. Empty on any failure (logged without the reply). Loader threads only.
   */
  public static Optional<Answer> ask(BadlionApi api, BadlionApi.Identity id) {
    try {
      String optifine = optifineSuperhash(unseal(api.minecraftClientVersions()));
      String sealed = api.call(METHOD, id, request(launcherVersion(), optifine));
      Optional<Answer> answer = parse(unseal(sealed));
      if (answer.isEmpty()) BadlionCosmetics.LOG.warn("Badlion's version service named no assets build (OptiFine superhash {})",
          optifine.isEmpty() ? "missing" : "sent");
      answer.ifPresent(a -> BadlionCosmetics.LOG.info("Badlion's version service: assets build {}, client {}", a.assetsBuild(), a.clientVersion()));
      return answer;
    } catch (IOException | RuntimeException e) {
      BadlionCosmetics.LOG.warn("Badlion's version service unavailable: {}", e.getClass().getSimpleName());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return Optional.empty();
  }

  /**
   * The request JSON in the launcher's field order. {@code uuid} and {@code jwt} are placeholders that
   * {@link BadlionApi#call} fills in place.
   */
  static JsonObject request(String launcherVersion, String optifineSuperHash) {
    JsonObject r = new JsonObject();
    r.addProperty("uuid", "");
    r.addProperty("jwt", "");
    r.addProperty("jarHash", "");
    r.addProperty("blcJarSuperHash", "");
    r.addProperty("blcOptifineJarSuperHash", "");
    r.addProperty("mcVersion", "1.8.9");
    r.addProperty("buildType", "PRODUCTION4");
    r.addProperty("optifineSuperHash", optifineSuperHash);
    r.addProperty("launcherVersion", launcherVersion);
    return r;
  }

  /** The 1.8.9 PRODUCTION4 entry's {@code optifineLibrarySuperhash} in a GetMinecraftClientVersions reply, or "". */
  static String optifineSuperhash(String versionsJson) {
    try {
      for (JsonElement e : new JsonParser().parse(versionsJson).getAsJsonObject().getAsJsonArray("versions")) {
        JsonObject v = e.getAsJsonObject();
        if ("1.8.9".equals(string(v, "minecraftVersion")) && "PRODUCTION4".equals(string(v, "buildType")))
          return string(v, "optifineLibrarySuperhash");
      }
    } catch (RuntimeException malformed) {
      // none
    }
    return "";
  }

  private static String string(JsonObject o, String key) {
    return o.get(key) instanceof com.google.gson.JsonPrimitive p ? p.getAsString() : "";
  }

  /** Decrypts the reply's field 1 (base64, AES-256-ECB, PKCS#7) under {@link #REPLY_KEY}. */
  static String unseal(String base64) throws IOException {
    try {
      Cipher aes = Cipher.getInstance("AES/ECB/PKCS5Padding");
      aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(java.util.HexFormat.of().parseHex(REPLY_KEY), "AES"));
      return new String(aes.doFinal(Base64.getDecoder().decode(base64.trim())), StandardCharsets.UTF_8);
    } catch (java.security.GeneralSecurityException | IllegalArgumentException e) {
      throw new IOException("unreadable version service reply", e);
    }
  }

  /**
   * The assets build in the reply's index URLs (only https URLs on a {@code badlion.net} host count) and the client
   * version in its manifest URLs. Empty when no index URL names a build.
   */
  static Optional<Answer> parse(String json) {
    try {
      JsonObject reply = new JsonParser().parse(json).getAsJsonObject();
      Optional<String> build = urls(reply, "assetsJsonDownloadUrls", "assetsJsonDownloadUrl").stream()
          .map(CdnAssets::buildOf).flatMap(Optional::stream).findFirst();
      String client = urls(reply, "jsonDownloadUrls", "jsonDownloadUrl").stream().map(CLIENT::matcher)
          .filter(Matcher::find).map(m -> m.group(1)).findFirst().orElse("?");
      return build.map(b -> new Answer(b, client));
    } catch (RuntimeException malformed) {
      return Optional.empty();
    }
  }

  /** The trusted URLs in the array field {@code many}, then the single field {@code one}. */
  private static List<String> urls(JsonObject reply, String many, String one) {
    List<String> out = new ArrayList<>();
    if (reply.get(many) instanceof JsonArray a) for (JsonElement e : a) if (e.isJsonPrimitive()) out.add(e.getAsString());
    if (reply.has(one) && reply.get(one).isJsonPrimitive()) out.add(reply.get(one).getAsString());
    out.removeIf(u -> !trusted(u));
    return out;
  }

  static boolean trusted(String url) {
    try {
      URI uri = URI.create(url);
      return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getHost().endsWith(".badlion.net");
    } catch (IllegalArgumentException bad) {
      return false;
    }
  }

  private static volatile String launcher;

  /**
   * Badlion's launcher version for the request: the newest of {@link #BAKED_LAUNCHER} and Badlion's update feed
   * ({@code client-updates.badlion.net/moonsworth/<channel>.yml}, which Lunar's launcher reads before it downloads
   * Badlion's launcher). Asked once per launch.
   */
  static String launcherVersion() {
    String v = launcher;
    if (v != null) return v;
    if (!blcosmetics.ModSwitch.live()) return BAKED_LAUNCHER; // switched off: no request (and nothing cached)
    String feed = null;
    try {
      HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build();
      HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(feedUrl(System.getProperty("os.name", ""))))
          .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
      if (r.statusCode() == 200) feed = feedVersion(r.body());
    } catch (IOException | RuntimeException e) {
      // the baked version
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return launcher = newer(BAKED_LAUNCHER, feed);
  }

  /** Lunar's channel file per OS ({@code nL} in Lunar's main.js): beta-mac, latest (Windows), latest-linux. */
  static String feedUrl(String osName) {
    String os = osName.toLowerCase(Locale.ROOT);
    return "https://client-updates.badlion.net/moonsworth/" + (os.contains("mac") ? "beta-mac" : os.contains("win") ? "latest" : "latest-linux") + ".yml";
  }

  static String feedVersion(String yml) {
    Matcher m = FEED_VERSION.matcher(yml);
    return m.find() ? m.group(1) : null;
  }

  /** The newer of two {@code a.b.c} versions ({@code b} may be null). */
  static String newer(String a, String b) {
    if (b == null) return a;
    String[] x = a.split("\\."), y = b.split("\\.");
    for (int i = 0; i < 3; i++) {
      int c = Long.compare(Long.parseLong(x[i]), Long.parseLong(y[i]));
      if (c != 0) return c > 0 ? a : b;
    }
    return a;
  }
}
