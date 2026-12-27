package blcosmetics.net;

import blcosmetics.BadlionCosmetics;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Lunar launcher version the mod presents in the authenticator User-Agent (where the real Lunar launcher puts the
 * version it runs). Lunar's authenticator can answer HTTP 403 when the presented version is below its minimum, so this
 * presents the newest of a baked default, the locally installed Lunar Client, and Lunar's public release feed (its
 * website, never GitHub) — a port of the Lunar mod's {@code LauncherVersion}, adapted to {@code java.net.http}. The
 * newest feed version seen is kept in {@code config/blcosmetics/launcher-version.txt}, so a launch that can't reach the
 * feed never presents an older version than one seen before (A8-L9).
 *
 * <p>{@link #current()} reads local files only. {@link #refresh()} checks the release feed at most once per launch and
 * only when the kept version was last confirmed more than {@link #FEED_TTL_MS} ago (stage 14: neither Lunar's game nor
 * Badlion sends this request, so most launches now send none). A refused version (HTTP 403) checks again at once.
 */
final class LauncherVersion {
  static final String BAKED = "3.8.2-ow";
  /**
   * How long a feed check stays good. The kept file's modification time is the last successful check; within this
   * window the kept version is presented without asking. Lunar ships a launcher release every week or two, and a
   * version below the authenticator's minimum is refused with a 403, which checks the feed again before the retry.
   */
  static final long FEED_TTL_MS = 24 * 3_600_000L;
  /** Built on the first feed check only: a JDK HttpClient starts a selector thread as soon as it is built. */
  private static final class Http {
    static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(5)).build();
  }

  /** The website's download button for this OS; redirects into the current release folder. */
  static String download(String osName) {
    String os = osName.toLowerCase(Locale.ROOT);
    return "https://api.lunarclientprod.com/site/download?os=" + (os.contains("win") ? "windows" : os.contains("mac") ? "macos" : "linux");
  }

  private static final Pattern FEED_VERSION =
      Pattern.compile("(?m)^version:\\s*['\"]?(\\d{1,9}\\.\\d{1,9}\\.\\d{1,9}(?:-ow)?)['\"]?\\s*$");
  private static final Pattern FILE_VERSION = Pattern.compile("(\\d{1,9}\\.\\d{1,9}\\.\\d{1,9}-ow)");
  private static boolean fetched;
  private static final Pattern FORMAT = Pattern.compile("(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(-ow)?");
  private static final Pattern PLIST =
      Pattern.compile("<key>CFBundleShortVersionString</key>\\s*<string>([^<]*)</string>");

  /** A normalized version and where it came from, for the log. */
  record Candidate(String version, String source) {}

  private static volatile Candidate current;

  /** The version to present, e.g. {@code 3.8.2-ow}. Picked once, on first use. */
  static String current() {
    Candidate c = current;
    if (c == null)
      synchronized (LauncherVersion.class) {
        if ((c = current) == null) current = c = log(pick(offline()));
      }
    return c.version();
  }

  /**
   * Checks Lunar's release feed at most once per launch, unless a check in the last {@link #FEED_TTL_MS} already
   * confirmed the kept version (a candidate since the first {@link #current()}), and re-picks. Blocks briefly; call
   * off the render thread.
   */
  static synchronized void refresh() {
    check(false);
  }

  /**
   * After the authenticator refused the presented version: checks the release feed again (also when it was already
   * checked this launch or recently) and re-picks. True when the version to present changed, i.e. a retry can help.
   */
  static synchronized boolean refreshAfterRejection() {
    Candidate before = current;
    fetched = false;
    check(true);
    return current != before && !current.version().equals(before == null ? null : before.version());
  }

  private static void check(boolean force) {
    current();
    if (fetched) return;
    fetched = true;
    Path store = store();
    if (!force && fresh(store, System.currentTimeMillis())) return;
    String latest = normalize(latestRelease());
    if (latest == null) return;
    save(store, latest);
    Candidate after = pick(List.of(current, new Candidate(latest, "Lunar release feed")));
    if (after != current) current = log(after);
  }

  /** True when {@code file} holds a version confirmed by a feed check less than {@link #FEED_TTL_MS} before {@code now}. */
  static boolean fresh(Path file, long now) {
    if (file == null || normalize(saved(file)) == null) return false;
    try {
      long age = now - Files.getLastModifiedTime(file).toMillis();
      return age >= 0 && age < FEED_TTL_MS;
    } catch (IOException gone) {
      return false;
    }
  }

  private static String latestRelease() {
    try {
      HttpResponse<Void> redirect = Http.CLIENT.send(
          HttpRequest.newBuilder(URI.create(download(System.getProperty("os.name", ""))))
              .header("User-Agent", SignIn.agent()).timeout(Duration.ofSeconds(3)).method("GET", HttpRequest.BodyPublishers.noBody()).build(),
          HttpResponse.BodyHandlers.discarding());
      String location = redirect.headers().firstValue("location").orElse(null);
      if (location == null) return null;
      int slash = location.lastIndexOf('/');
      URI folder = URI.create(location.substring(0, slash + 1).replace(" ", "%20"));
      String host = folder.getHost();
      if (!"https".equals(folder.getScheme()) || host == null || !host.endsWith(".lunarclientprod.com")) return null;
      String version = null;
      try {
        HttpResponse<String> feed = Http.CLIENT.send(
            HttpRequest.newBuilder(folder.resolve("latest-ow.yml")).header("User-Agent", SignIn.agent())
                .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (feed.statusCode() == 200) version = feedVersion(feed.body());
      } catch (IOException | InterruptedException noFeed) {
        // fall back to the installer's name
      }
      return version != null ? version : fileVersion(location.substring(slash + 1));
    } catch (Exception ignored) {
      return null;
    }
  }

  static String feedVersion(String yml) {
    Matcher m = FEED_VERSION.matcher(yml);
    return m.find() ? m.group(1) : null;
  }

  static String fileVersion(String name) {
    Matcher m = FILE_VERSION.matcher(name);
    return m.find() ? m.group(1) : null;
  }

  static String normalize(String version) {
    if (version == null) return null;
    version = version.trim();
    if (!FORMAT.matcher(version).matches()) return null;
    return version.endsWith("-ow") ? version : version + "-ow";
  }

  static int compare(String a, String b) {
    Matcher x = FORMAT.matcher(a), y = FORMAT.matcher(b);
    if (!x.matches() || !y.matches()) throw new IllegalArgumentException(a + " / " + b);
    for (int i = 1; i <= 3; i++) {
      int c = Integer.compare(Integer.parseInt(x.group(i)), Integer.parseInt(y.group(i)));
      if (c != 0) return c;
    }
    return 0;
  }

  static Candidate pick(List<Candidate> candidates) {
    Candidate best = candidates.get(0);
    for (Candidate c : candidates) if (compare(c.version(), best.version()) > 0) best = c;
    return best;
  }

  private static List<Candidate> offline() {
    List<Candidate> list = new ArrayList<>();
    list.add(new Candidate(BAKED, "baked default"));
    String installed = normalize(installed());
    if (installed != null) list.add(new Candidate(installed, "Lunar Client install"));
    String seen = normalize(saved(store()));
    if (seen != null) list.add(new Candidate(seen, "release feed, earlier launch"));
    return list;
  }

  /** Where the newest feed version seen is kept, or null outside Fabric (tests). */
  private static Path store() {
    try {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("blcosmetics").resolve("launcher-version.txt");
    } catch (RuntimeException | LinkageError noFabric) {
      return null;
    }
  }

  /** The version kept in {@code file}, or null. */
  static String saved(Path file) {
    try {
      return file == null || !Files.isRegularFile(file) ? null : Files.readString(file).trim();
    } catch (IOException unreadable) {
      return null;
    }
  }

  /**
   * Records a feed check that answered {@code version}: the file keeps the newer of it and what is there, and is
   * rewritten either way, so its modification time is the time of the check ({@link #fresh}).
   */
  static void save(Path file, String version) {
    if (file == null) return;
    String old = normalize(saved(file));
    try {
      blcosmetics.AtomicFiles.write(file, old != null && compare(version, old) <= 0 ? old : version);
    } catch (IOException e) {
      BadlionCosmetics.LOG.warn("Couldn't keep the launcher version: {}", e.getClass().getSimpleName());
    }
  }

  private static String installed() {
    try {
      for (Path file : installFiles(System.getProperty("os.name", ""), System.getProperty("user.home", ""), System.getenv("LOCALAPPDATA"))) {
        if (!Files.isRegularFile(file)) continue;
        if (file.getFileName().toString().equals("Info.plist")) {
          Matcher m = PLIST.matcher(Files.readString(file));
          if (m.find()) return m.group(1);
        } else return asarVersion(file);
      }
      return null;
    } catch (Exception ignored) {
      return null;
    }
  }

  static List<Path> installFiles(String osName, String home, String localAppData) {
    String os = osName.toLowerCase(Locale.ROOT);
    if (os.contains("mac"))
      return List.of(Path.of("/Applications", "Lunar Client.app", "Contents", "Info.plist"),
          Path.of(home, "Applications", "Lunar Client.app", "Contents", "Info.plist"));
    if (os.contains("win"))
      return localAppData == null || localAppData.isEmpty() ? List.of()
          : List.of(Path.of(localAppData, "Programs", "lunarclient", "resources", "app.asar"));
    return List.of(Path.of("/opt/lunarclient/resources/app.asar"), Path.of("/opt/lunar-client/resources/app.asar"));
  }

  static String asarVersion(Path asar) throws IOException {
    try (FileChannel channel = FileChannel.open(asar)) {
      ByteBuffer head = read(channel, 0, 16).order(ByteOrder.LITTLE_ENDIAN);
      int pickle = head.getInt(4), length = head.getInt(12);
      if (length <= 0 || length > 16 << 20) throw new IOException("Invalid asar header");
      JsonObject entry = json(read(channel, 16, length)).getAsJsonObject("files").getAsJsonObject("package.json");
      int size = entry.get("size").getAsInt();
      if (size <= 0 || size > 1 << 20) throw new IOException("Invalid package.json size");
      long offset = 8L + pickle + Long.parseLong(entry.get("offset").getAsString());
      return json(read(channel, offset, size)).get("version").getAsString();
    }
  }

  private static ByteBuffer read(FileChannel channel, long position, int size) throws IOException {
    ByteBuffer buffer = ByteBuffer.allocate(size);
    while (buffer.hasRemaining())
      if (channel.read(buffer, position + buffer.position()) < 0) throw new IOException("Truncated asar");
    return buffer.flip();
  }

  private static JsonObject json(ByteBuffer bytes) {
    return new JsonParser().parse(new String(bytes.array(), StandardCharsets.UTF_8)).getAsJsonObject();
  }

  private static Candidate log(Candidate c) {
    BadlionCosmetics.LOG.info("Presenting as Lunar launcher {} ({})", c.version(), c.source());
    return c;
  }
}
