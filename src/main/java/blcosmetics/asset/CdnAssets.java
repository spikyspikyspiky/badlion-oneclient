package blcosmetics.asset;

import blcosmetics.BadlionCosmetics;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Badlion's assets for players without a Badlion install, downloaded the way Badlion's launcher downloads them
 * (launcher log, {@code [CheckAndDownloadBadlionAssetsV2]}/{@code [DownloadAssetChunk]}, 2026-11-28):
 * <ul>
 *   <li>the index {@code common-assets-v2/<build>-assets.json} ({@link AssetIndex});
 *   <li>chunk {@code n} as {@code common-assets-v2/assets/chunks/<chunkHash>-<n>.zip}, the same bytes the launcher saves
 *       as {@code objects/data<n>.jar} (its SHA-1 is {@code chunkHash});
 *   <li>from {@code client-jars-cdn77.badlion.net} first, then {@code client-jars.badlion.net}
 *       ({@code [AttemptToDownloadFromMultipleHosts]}'s order).
 * </ul>
 * A chunk is downloaded the first time a file in it is read, checked against its SHA-1 and kept under
 * {@code config/blcosmetics/assets/chunks}. Chunks already on disk are checked once, on a thread of their own, from
 * {@link #open}; downloads run on another, so a check never waits behind a download. {@link #ready} is true only for a
 * chunk that has been checked or downloaded: the render thread never waits. A failed chunk isn't ready; it is tried
 * again with a growing delay ({@link #retryDelay}), started by {@link #prefetch} or a loader thread's {@link #read}
 * (which waits out short delays itself, {@link #READ_TRIES} tries in all, then throws {@link ChunkUnavailableException}
 * so the loader asks again later instead of caching a miss). A download's body has a deadline ({@link #BODY_TIMEOUT}),
 * so one stalled transfer can't hold up the chunks queued behind it. A chunk whose bytes fail the SHA-1 check from
 * every host {@link #MAX_MISMATCHES} times is given up for the session, as Badlion's launcher stops on a failed asset
 * check (otherwise it would be fetched again every few minutes). When the build changes, chunks whose hash changed are fetched again on use
 * and the stale files are deleted (Badlion's launcher can patch chunks; the mod always downloads whole ones, the
 * launcher's own fallback). Every chunk holds cosmetic files (textures are spread over all ten), so "only the chunks
 * that hold cosmetics" is whichever chunks the mod actually reads. A chunk whose hash is the same in an older local
 * install's index is read from that install's {@code data<n>.jar} (SHA-1 checked) instead of being downloaded.
 *
 * <p>Which build ({@link #builds}): the newest of the build Badlion's version service names
 * ({@link blcosmetics.net.BadlionVersions}, asked once per launch after sign-in), the build in Badlion's launcher logs
 * (when the launcher is installed), an index cached here earlier, and {@link #BAKED}. Builds are compared by their
 * trailing id. If a build's index or a chunk answers 403/404 from every host (the build was retired), the newest build
 * is asked for once more and used ({@link #open}, {@link #retire}).
 */
public final class CdnAssets implements AssetSource, AutoCloseable {
  /** The build current when this mod was built (launcher log, 2026-11-28). */
  static final String BAKED = "PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986";
  static final List<String> HOSTS = List.of("https://client-jars-cdn77.badlion.net/common-assets-v2/",
      "https://client-jars.badlion.net/common-assets-v2/");
  private static final Pattern BUILD = Pattern.compile("common-assets-v2/([A-Za-z0-9._-]+-(\\d+))-assets\\.json");
  private static final Pattern ID = Pattern.compile("-(\\d+)$");
  /** After a failed download a chunk isn't tried again for 5 s, doubling per failure up to 5 min. */
  private static final long RETRY_MIN_MS = 5_000, RETRY_MAX_MS = 300_000;
  /** A loader's {@link #read} tries a failing chunk this often, waiting out each retry delay up to {@link #READ_WAIT_MAX_MS}. */
  static final int READ_TRIES = 3;
  static final long READ_WAIT_MAX_MS = 20_000;
  /** Whole-chunk SHA-1 mismatches (from every host) before the chunk is given up for the session. */
  static final int MAX_MISMATCHES = 3;
  /** Time for a chunk's response headers, and for its whole body once they arrived. */
  static final Duration HEADERS_TIMEOUT = Duration.ofSeconds(60), BODY_TIMEOUT = Duration.ofMinutes(10);
  /** The game's render thread (set at startup): {@link #read} never waits there. */
  public static volatile Thread renderThread;

  private final Path dir;
  private final String build;
  private final AssetIndex index;
  /** An older local install whose chunks with the same hash are read instead of downloaded, or null. */
  private final LocalBadlionAssets seed;
  /** Loads another build's source (its index fetched or cached; no clean-up): {@link #retire}'s next build. */
  private final Loader loader;
  /** The newest build the version source names when asked again, or null ({@link #retire}). */
  private final Supplier<String> refresh;
  /** The build this one was retired for, once {@link #retire} found one: every call goes there. */
  private volatile CdnAssets successor;
  private CompletableFuture<CdnAssets> retirement;
  /** Why this source was picked, for F3 ({@link AssetSources}). */
  volatile String note = "";
  private final java.util.concurrent.atomic.AtomicInteger seeded = new java.util.concurrent.atomic.AtomicInteger();
  private final Map<Integer, CompletableFuture<Path>> fetches = new ConcurrentHashMap<>();
  /** Per failed chunk: when it last failed, how many times in a row, and how many of those were SHA-1 mismatches. */
  record Failure(long at, int count, int mismatches) {
    boolean givenUp() {
      return mismatches >= MAX_MISMATCHES;
    }
  }
  final Map<Integer, Failure> failures = new ConcurrentHashMap<>();
  private final Map<Integer, ZipFile> zips = new HashMap<>();
  private final java.util.concurrent.atomic.AtomicInteger cached = new java.util.concurrent.atomic.AtomicInteger();
  /** Checks chunks already on disk (SHA-1). */
  private final ExecutorService disk = daemon("Badlion Cosmetics Assets (check)");
  /** Downloads chunks. */
  private final ExecutorService net = daemon("Badlion Cosmetics Assets (download)");
  /** Overridable in tests: the download step (a real HTTP fetch). */
  private final Download downloader;
  /** {@link #RETRY_MIN_MS}, shorter in tests. */
  private final long retryMinMs;

  /** Downloads one chunk into its file, checking its SHA-1 (a {@link ChecksumMismatch} when no host's bytes match). */
  interface Download {
    void download(String name, Path target, String sha1) throws IOException, InterruptedException;
  }

  /** Every host served the chunk, and none of the copies matched its SHA-1. */
  static final class ChecksumMismatch extends IOException {
    ChecksumMismatch(String message) {
      super(message);
    }
  }

  private static ExecutorService daemon(String name) {
    return Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, name);
      t.setDaemon(true);
      return t;
    });
  }

  private CdnAssets(Path dir, String build, AssetIndex index, Download downloader, long retryMinMs, LocalBadlionAssets seed,
      Loader loader, Supplier<String> refresh) {
    this.dir = dir;
    this.build = build;
    this.index = index;
    this.downloader = downloader;
    this.retryMinMs = retryMinMs;
    this.seed = seed;
    this.loader = loader;
    this.refresh = refresh;
  }

  /**
   * For tests: a source over {@code index} in {@code dir} with its own download step, first retry delay, seed install,
   * and next-build loader and refresh for {@link #retire}; chunks on disk are checked at once.
   */
  static CdnAssets forTest(Path dir, AssetIndex index, long retryMinMs, Download downloader, LocalBadlionAssets seed,
      Loader loader, Supplier<String> refresh) {
    CdnAssets cdn = new CdnAssets(dir, "test-" + index.id(), index, downloader, retryMinMs, seed, loader, refresh);
    cdn.checkOnDisk();
    return cdn;
  }

  static CdnAssets forTest(Path dir, AssetIndex index, long retryMinMs, Download downloader) {
    return forTest(dir, index, retryMinMs, downloader, null, b -> {
      throw new IOException("no other build in tests");
    }, () -> null);
  }

  /**
   * Queues the SHA-1 check of every chunk already on disk (here, or in the seed install with the same hash), so they
   * become {@link #ready} without a download.
   */
  private void checkOnDisk() {
    for (int chunk : index.chunkHash().keySet()) {
      boolean mine = Files.isRegularFile(chunkFile(chunk));
      if (mine) cached.incrementAndGet();
      if (mine || seedJar(chunk) != null) fetch(chunk);
    }
  }

  /** The seed install's jar for {@code chunk} when its index gives the chunk the same hash, else null. */
  private Path seedJar(int chunk) {
    if (seed == null) return null;
    String mine = index.chunkHash().get(chunk), theirs = seed.index().chunkHash().get(chunk);
    Path jar = seed.chunkJar(chunk);
    return mine != null && mine.equalsIgnoreCase(theirs) && Files.isRegularFile(jar) ? jar : null;
  }

  /**
   * Opens the first of {@code builds} (newest first, {@link #builds}) whose index can be had in {@code dir}
   * (config/blcosmetics/assets), downloading it when it isn't cached, and deletes other builds' files. A build whose
   * index answers 403/404 from every host was retired: {@code refresh} is asked once for the newest build, which is
   * tried next. Empty when no index can be had (offline on first run).
   */
  public static Optional<CdnAssets> open(Path dir, List<String> builds, LocalBadlionAssets seed, Supplier<String> refresh) {
    HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build();
    Optional<CdnAssets> cdn = first(builds, build -> load(http, dir, build, seed, refresh), refresh);
    cdn.ifPresent(c -> {
      c.cleanUp();
      c.checkOnDisk();
      BadlionCosmetics.LOG.info("Badlion assets from the CDN, build {}", c.build);
    });
    return cdn;
  }

  /** Opens one build's source: its index from {@code dir}, else downloaded (and cached). */
  interface Loader {
    CdnAssets load(String build) throws IOException, InterruptedException;
  }

  private static CdnAssets load(HttpClient http, Path dir, String build, LocalBadlionAssets seed, Supplier<String> refresh)
      throws IOException, InterruptedException {
    Path file = dir.resolve(build + "-assets.json");
    byte[] json = Files.isRegularFile(file) ? Files.readAllBytes(file) : fetchSmall(http, HOSTS, build + "-assets.json");
    AssetIndex index = AssetIndex.parse(json);
    if (index.id() != id(build)) throw new IOException("index id " + index.id() + " doesn't match " + build);
    if (!Files.isRegularFile(file)) write(file, json);
    return new CdnAssets(dir, build, index, (name, target, sha1) -> download(http, HOSTS, name, target, sha1, HEADERS_TIMEOUT, BODY_TIMEOUT),
        RETRY_MIN_MS, seed, next -> load(http, dir, next, seed, refresh), refresh);
  }

  /**
   * The first build in {@code builds} that {@code loader} opens. A retired one ({@link Retired}) asks {@code refresh}
   * once; a newer build it names is tried next.
   */
  static Optional<CdnAssets> first(List<String> builds, Loader loader, Supplier<String> refresh) {
    java.util.Deque<String> queue = new java.util.ArrayDeque<>(builds);
    Set<String> tried = new java.util.HashSet<>();
    boolean refreshed = false;
    while (!queue.isEmpty()) {
      String build = queue.poll();
      if (!tried.add(build)) continue;
      try {
        return Optional.of(loader.load(build));
      } catch (IOException e) {
        BadlionCosmetics.LOG.warn("Badlion asset index {} unavailable: {}", build, e.toString());
        if (e instanceof Retired && !refreshed) {
          refreshed = true;
          String fresh = refresh.get();
          if (fresh != null && !tried.contains(fresh) && id(fresh) > id(build)) queue.addFirst(fresh);
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return Optional.empty();
      }
    }
    return Optional.empty();
  }

  /** This source's build. */
  String build() {
    return build;
  }

  /**
   * Text that names an index URL or file ({@code common-assets-v2/<build>-assets.json}): its build, e.g.
   * {@code PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986}.
   */
  public static Optional<String> buildOf(String text) {
    Matcher m = BUILD.matcher(text);
    return m.find() ? Optional.of(m.group(1)) : Optional.empty();
  }

  /**
   * Candidate builds, newest (highest trailing id) first: the one the version service named ({@code learned}, may be
   * null), the logs', cached indexes, the baked one.
   */
  static List<String> builds(Path dir, List<Path> logs, String learned) {
    Set<String> found = new LinkedHashSet<>();
    if (learned != null && id(learned) >= 0) found.add(learned);
    for (Path log : logs) {
      try {
        Matcher m = BUILD.matcher(Files.readString(log, java.nio.charset.StandardCharsets.ISO_8859_1));
        while (m.find()) found.add(m.group(1));
      } catch (IOException | RuntimeException unreadable) {
        // skip this log
      }
    }
    try (Stream<Path> files = Files.list(dir)) {
      files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith("-assets.json"))
          .forEach(n -> found.add(n.substring(0, n.length() - "-assets.json".length())));
    } catch (IOException noDir) {
      // nothing cached yet
    }
    found.add(BAKED);
    List<String> out = new ArrayList<>(found);
    out.removeIf(b -> id(b) < 0);
    out.sort(Comparator.comparingInt(CdnAssets::id).reversed());
    return out;
  }

  static int id(String build) {
    Matcher m = ID.matcher(build);
    return m.find() ? Integer.parseInt(m.group(1)) : -1;
  }

  /** Badlion's launcher logs, newest first ({@code logs/launcher/*.log} in its data folder), if it is installed. */
  static List<Path> launcherLogs() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), home = System.getProperty("user.home", "");
    Path data = os.contains("mac") ? Path.of(home, "Library", "Application Support", "Badlion Client")
        : os.contains("win") ? Path.of(Optional.ofNullable(System.getenv("APPDATA")).orElse(home), "Badlion Client")
        : Path.of(home, ".config", "Badlion Client");
    try (Stream<Path> logs = Files.list(data.resolve("logs").resolve("launcher"))) {
      return logs.filter(p -> p.getFileName().toString().endsWith(".log"))
          .sorted(Comparator.comparing((Path p) -> p.toFile().lastModified()).reversed()).limit(5).toList();
    } catch (IOException | RuntimeException none) {
      return List.of();
    }
  }

  /** Deletes chunks and indexes that don't belong to the current build. */
  private void cleanUp() {
    Set<String> keep = new java.util.HashSet<>();
    index.chunkHash().forEach((id, hash) -> keep.add(hash + "-" + id + ".zip"));
    try (Stream<Path> files = Files.list(chunks())) {
      for (Path p : (Iterable<Path>) files::iterator)
        if (!keep.contains(p.getFileName().toString())) Files.deleteIfExists(p);
    } catch (IOException noChunks) {
      // nothing downloaded yet
    }
    try (Stream<Path> files = Files.list(dir)) {
      for (Path p : (Iterable<Path>) files::iterator) {
        String n = p.getFileName().toString();
        if (n.endsWith("-assets.json") && !n.equals(build + "-assets.json")) Files.deleteIfExists(p);
      }
    } catch (IOException ignored) {
      // keep them
    }
  }

  private Path chunks() {
    return dir.resolve("chunks");
  }

  private Path chunkFile(int chunk) {
    return chunks().resolve(index.chunkHash().get(chunk) + "-" + chunk + ".zip");
  }

  /**
   * The file's bytes. Returns at once when {@link #ready}. Otherwise (loader threads: render-thread callers check
   * {@link #ready} first) it waits for the chunk, starting it or a due retry; when that fails it waits out the retry
   * delay and tries again, {@link #READ_TRIES} tries in all, then throws {@link ChunkUnavailableException}. It throws
   * that at once on the render thread, or when the next retry is more than {@link #READ_WAIT_MAX_MS} away. A chunk given
   * up after repeated SHA-1 mismatches throws a plain {@link IOException}: that miss is final for the session. A chunk
   * retired from the CDN ({@link Retired}) moves this source to the newest build ({@link #retire}) and reads from there,
   * once.
   */
  @Override
  public Optional<byte[]> read(String path) throws IOException {
    CdnAssets next = successor;
    if (next != null) return next.read(path);
    Integer chunk = index.chunkOf().get(AssetIndex.strip(path));
    if (chunk == null) return Optional.empty();
    Path file;
    try {
      file = join(chunk);
    } catch (Retired retired) {
      if (Thread.currentThread() == renderThread) throw new ChunkUnavailableException("Badlion asset chunk " + chunk + " was retired", retired);
      next = retire().join();
      if (next == null) throw new ChunkUnavailableException("Badlion asset chunk " + chunk + " was retired; no newer build known", retired);
      return next.read(path);
    }
    synchronized (zips) {
      ZipFile zip = zips.get(chunk);
      if (zip == null) zips.put(chunk, zip = new ZipFile(file.toFile()));
      ZipEntry entry = zip.getEntry(AssetIndex.strip(path));
      if (entry == null) return Optional.empty();
      try (InputStream in = zip.getInputStream(entry)) {
        return Optional.of(in.readAllBytes());
      }
    }
  }

  /** The chunk's checked file, waiting and retrying as {@link #read} describes. */
  private Path join(int chunk) throws IOException {
    for (int attempt = 1; ; attempt++) {
      try {
        return fetch(chunk).join();
      } catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException failed) {
        Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
        if (cause instanceof Retired retired) throw retired;
        Failure f = failures.get(chunk);
        if (f != null && f.givenUp())
          throw new IOException("Badlion asset chunk " + chunk + " failed its SHA-1 check " + f.mismatches() + " times; given up", cause);
        long wait = f == null ? 0 : f.at() + retryDelayOf(f.count()) - System.currentTimeMillis();
        if (attempt >= READ_TRIES || Thread.currentThread() == renderThread || wait > READ_WAIT_MAX_MS)
          throw new ChunkUnavailableException("Badlion asset chunk " + chunk + " unavailable", cause);
        try {
          if (wait > 0) Thread.sleep(wait);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new ChunkUnavailableException("Badlion asset chunk " + chunk + " unavailable (interrupted)", cause);
        }
      }
    }
  }

  /**
   * This build was retired (a chunk answered 403/404 from every host): asks {@code refresh} once for the newest build
   * and, when it is newer, loads it as this source's {@link #successor} (on a thread of its own; no clean-up while this
   * build's files are open). Completes with the successor, or null.
   */
  synchronized CompletableFuture<CdnAssets> retire() {
    if (retirement == null) retirement = CompletableFuture.supplyAsync(() -> {
      String fresh = refresh.get();
      if (fresh == null || id(fresh) <= index.id()) {
        BadlionCosmetics.LOG.warn("Badlion assets build {} was retired and no newer build is known", build);
        return null;
      }
      try {
        CdnAssets next = loader.load(fresh);
        next.note = note;
        next.checkOnDisk();
        successor = next;
        BadlionCosmetics.LOG.info("Badlion assets build {} was retired; now using {}", build, fresh);
        return next;
      } catch (IOException | InterruptedException e) {
        BadlionCosmetics.LOG.warn("Badlion asset index {} unavailable: {}", fresh, e.toString());
        return null;
      }
    }, r -> {
      Thread t = new Thread(r, "Badlion Cosmetics Assets (retired build)");
      t.setDaemon(true);
      t.start();
    });
    return retirement;
  }

  @Override
  public boolean exists(String path) {
    CdnAssets next = successor;
    return next != null ? next.exists(path) : index.chunkOf().containsKey(AssetIndex.strip(path));
  }

  /**
   * Whether {@link #read} returns {@code path} without waiting: its chunk has been checked or downloaded. False while
   * it is being checked or downloaded, and after it failed (render-thread callers then {@link #prefetch} and ask again on
   * a later frame, without caching a miss).
   */
  @Override
  public boolean ready(String path) {
    CdnAssets next = successor;
    if (next != null) return next.ready(path);
    Integer chunk = index.chunkOf().get(AssetIndex.strip(path));
    if (chunk == null) return true;
    CompletableFuture<Path> f = fetches.get(chunk);
    return f != null && f.isDone() && !f.isCompletedExceptionally();
  }

  /** Starts fetching {@code path}'s chunk in the background, or retries it once its delay after a failure has passed. */
  @Override
  public void prefetch(String path) {
    CdnAssets next = successor;
    if (next != null) {
      next.prefetch(path);
      return;
    }
    Integer chunk = index.chunkOf().get(AssetIndex.strip(path));
    if (chunk != null) fetch(chunk);
  }

  /** How long a chunk that failed {@code count} times in a row waits before the next try: 5 s doubling, at most 5 min. */
  static long retryDelay(int count) {
    return retryDelay(count, RETRY_MIN_MS);
  }

  private static long retryDelay(int count, long min) {
    return Math.min(RETRY_MAX_MS, min << Math.min(Math.max(count - 1, 0), 16));
  }

  /** This source's delay ({@link #retryDelay(int)}, from its own first delay). */
  long retryDelayOf(int count) {
    return retryDelay(count, retryMinMs);
  }

  /**
   * The chunk's future: the existing one, unless it failed and its retry is due. A new one checks the file on disk (the
   * check thread) and, when it is missing or its SHA-1 doesn't match, downloads it (the download thread).
   */
  private CompletableFuture<Path> fetch(int chunk) {
    synchronized (fetches) {
      CompletableFuture<Path> f = fetches.get(chunk);
      if (f != null && !f.isCompletedExceptionally()) return f;
      Failure failed = failures.get(chunk);
      if (f != null && failed != null
          && (failed.givenUp() || System.currentTimeMillis() - failed.at() < retryDelayOf(failed.count()))) return f;
      f = CompletableFuture.supplyAsync(() -> checked(chunk), disk)
          .thenCompose(file -> file != null ? CompletableFuture.completedFuture(file)
              : CompletableFuture.supplyAsync(() -> downloaded(chunk), net))
          .whenComplete((file, e) -> {
            if (e == null) failures.remove(chunk);
            else if ((e.getCause() != null ? e.getCause() : e) instanceof blcosmetics.ModSwitch.Off) {
              // switched off: no failure recorded, so the chunk is fetched again as soon as it is asked for
            } else {
              Throwable cause = e.getCause() != null ? e.getCause() : e;
              Failure now = failures.merge(chunk, new Failure(System.currentTimeMillis(), 1, cause instanceof ChecksumMismatch ? 1 : 0),
                  (old, add) -> new Failure(add.at(), old.count() + 1, old.mismatches() + add.mismatches()));
              BadlionCosmetics.LOG.warn("Badlion asset chunk {} failed: {}{}", chunk, cause.toString(),
                  now.givenUp() ? " (given up for this session)" : "");
              if (cause instanceof Retired) retire(); // render-thread prefetches move on too
            }
          });
      fetches.put(chunk, f);
      return f;
    }
  }

  /**
   * The chunk's file if it is on disk with the right SHA-1 (downloaded here earlier, else the seed install's jar with
   * the same hash), else null.
   */
  private Path checked(int chunk) {
    String hash = index.chunkHash().get(chunk);
    Path file = chunkFile(chunk), jar = seedJar(chunk);
    try {
      if (Files.isRegularFile(file) && hash.equalsIgnoreCase(sha1(file))) return file;
      if (jar != null && hash.equalsIgnoreCase(sha1(jar))) {
        seeded.incrementAndGet();
        return jar;
      }
    } catch (IOException unreadable) {
      // download it
    }
    return null;
  }

  private Path downloaded(int chunk) {
    Path file = chunkFile(chunk);
    String hash = index.chunkHash().get(chunk);
    try {
      boolean existed = Files.isRegularFile(file); // counted in `cached` at open
      Files.createDirectories(chunks());
      long start = System.currentTimeMillis();
      downloader.download("assets/chunks/" + hash + "-" + chunk + ".zip", file, hash);
      if (!existed) cached.incrementAndGet();
      BadlionCosmetics.LOG.info("Downloaded Badlion asset chunk {} ({} KB, {} ms)", chunk, Files.size(file) / 1024,
          System.currentTimeMillis() - start);
      return file;
    } catch (IOException | InterruptedException e) {
      throw new java.util.concurrent.CompletionException(e);
    }
  }

  /**
   * The file is gone from every host (HTTP 403 or 404; the CDN answers 403 for a missing key): its build was retired.
   */
  static final class Retired extends IOException {
    Retired(String message) {
      super(message);
    }
  }

  /** 403 and 404: what the CDN answers for a key it doesn't have. */
  private static boolean gone(int status) {
    return status == 403 || status == 404;
  }

  /** Transfers in flight, cancelled when the mod is switched off ({@link #switchedOff}). */
  private static final java.util.Set<java.util.concurrent.Future<?>> TRANSFERS = ConcurrentHashMap.newKeySet();

  /**
   * The mod was switched off ({@link blcosmetics.ModSwitch}): the downloads in flight are cancelled. They end with
   * {@link blcosmetics.ModSwitch.Off}, which isn't a chunk failure: a chunk asked for again once switched on downloads
   * at once. No download starts while off.
   */
  public static void switchedOff() {
    for (java.util.concurrent.Future<?> f : TRANSFERS) f.cancel(true);
  }

  /** {@link blcosmetics.ModSwitch.Off} while the mod is switched off: checked before every request. */
  private static void checkOn() throws blcosmetics.ModSwitch.Off {
    if (!blcosmetics.ModSwitch.live()) throw new blcosmetics.ModSwitch.Off();
  }

  /** GETs {@code name} from each host in turn; returns the bytes (small files only). {@link Retired} if every host lacks it. */
  static byte[] fetchSmall(HttpClient http, List<String> hosts, String name) throws IOException, InterruptedException {
    IOException last = null;
    int missing = 0;
    for (String host : hosts) {
      checkOn();
      try {
        HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(host + name)).timeout(Duration.ofSeconds(60)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() == 200) return r.body();
        if (gone(r.statusCode())) missing++;
        last = new IOException("HTTP " + r.statusCode() + " from " + URI.create(host).getHost());
      } catch (IOException e) {
        last = e;
      }
    }
    if (missing == hosts.size()) throw new Retired(name + ": HTTP 403/404 from every host");
    throw last;
  }

  /**
   * Downloads {@code name} into {@code target} from each host in turn, keeping it only if its SHA-1 is {@code sha1}.
   * The headers must arrive within {@code headers} and the whole body within {@code body}; a transfer past its
   * deadline is cancelled and the next host tried. Throws {@link ChecksumMismatch} when every host's copy was wrong, and
   * {@link Retired} when every host answered 403/404.
   */
  static void download(HttpClient http, List<String> hosts, String name, Path target, String sha1, Duration headers, Duration body)
      throws IOException, InterruptedException {
    IOException last = null;
    int mismatches = 0, missing = 0;
    for (String host : hosts) {
      checkOn();
      Path tmp = Files.createTempFile(target.getParent(), "chunk", ".part");
      java.util.concurrent.CompletableFuture<HttpResponse<Path>> transfer = null;
      try {
        transfer = http.sendAsync(HttpRequest.newBuilder(URI.create(host + name)).timeout(headers).GET().build(),
            HttpResponse.BodyHandlers.ofFile(tmp));
        TRANSFERS.add(transfer);
        if (!blcosmetics.ModSwitch.live()) transfer.cancel(true); // switched off since checkOn
        HttpResponse<Path> r = transfer.get(body.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        if (r.statusCode() != 200) {
          if (gone(r.statusCode())) missing++;
          last = new IOException("HTTP " + r.statusCode() + " from " + URI.create(host).getHost());
          continue;
        }
        if (!sha1(tmp).equalsIgnoreCase(sha1)) {
          mismatches++;
          last = new IOException("SHA-1 mismatch from " + URI.create(host).getHost());
          continue;
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return;
      } catch (java.util.concurrent.CancellationException e) {
        throw new blcosmetics.ModSwitch.Off(); // only switchedOff cancels a transfer
      } catch (java.util.concurrent.TimeoutException e) {
        last = new IOException("download from " + URI.create(host).getHost() + " took over " + body.toSeconds() + " s");
      } catch (java.util.concurrent.ExecutionException e) {
        last = e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
      } finally {
        if (transfer != null) {
          TRANSFERS.remove(transfer);
          if (!transfer.isDone()) transfer.cancel(true);
        }
        Files.deleteIfExists(tmp);
      }
    }
    if (mismatches == hosts.size()) throw new ChecksumMismatch("SHA-1 mismatch from every host");
    if (missing == hosts.size()) throw new Retired(name + ": HTTP 403/404 from every host");
    throw last;
  }

  private static String sha1(Path file) throws IOException {
    try (InputStream in = Files.newInputStream(file)) {
      MessageDigest md = MessageDigest.getInstance("SHA-1");
      byte[] buf = new byte[1 << 16];
      for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
      return HexFormat.of().formatHex(md.digest());
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }

  private static void write(Path file, byte[] bytes) throws IOException {
    blcosmetics.AtomicFiles.write(file, bytes);
  }

  /** For F3 (read every frame): no file checks, the chunks found at open plus the ones downloaded since. */
  @Override
  public String bundleId() {
    CdnAssets next = successor;
    return next != null ? next.bundleId() : "Badlion CDN assets " + index.id();
  }

  @Override
  public String describe() {
    CdnAssets next = successor;
    if (next != null) return next.describe();
    int fromInstall = seeded.get();
    return "Badlion CDN (assets " + index.id() + note + "; " + cached.get() + "/" + index.chunkHash().size() + " chunks cached"
        + (fromInstall > 0 ? ", " + fromInstall + " read from the install" : "") + ")";
  }

  @Override
  public void close() throws IOException {
    CdnAssets next = successor;
    if (next != null) next.close();
    disk.shutdownNow();
    net.shutdownNow();
    synchronized (zips) {
      for (ZipFile z : zips.values()) z.close();
      zips.clear();
    }
  }
}
