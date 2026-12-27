package blcosmetics.asset;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the asset bundle of a local Badlion install: {@code <minecraft>/assets/blclient/assets.json} maps every file
 * to a chunk id, and chunk {@code n} is {@code objects/data<n>.jar} (the launcher downloads the chunks as
 * {@code common-assets-v2/.../chunks/<hash>-<n>.zip}, see 01-research-backend.md §3). Jars open lazily and stay open.
 */
public final class LocalBadlionAssets implements AssetSource, AutoCloseable {
  private final Path root;
  /** The install's {@code assets.json}: build id, path to chunk id (no leading slash), chunk hashes. */
  private final AssetIndex index;
  private final Map<String, Integer> chunkOf;
  private final Map<Integer, ZipFile> jars = new HashMap<>();
  /** Why this source was picked, for F3 ({@link AssetSources}). */
  volatile String note = "";

  private LocalBadlionAssets(Path root, AssetIndex index) {
    this.root = root;
    this.index = index;
    this.chunkOf = index.chunkOf();
  }

  /** The install's asset index. */
  AssetIndex index() {
    return index;
  }

  /** Chunk {@code n}'s jar ({@code objects/data<n>.jar}); its SHA-1 is the index's {@code chunkHash}. */
  Path chunkJar(int chunk) {
    return root.resolve("objects").resolve("data" + chunk + ".jar");
  }

  /** The Badlion install's asset folder for each OS, in the order Badlion's launcher uses them. */
  public static List<Path> candidates() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    String home = System.getProperty("user.home");
    List<Path> out = new ArrayList<>();
    if (os.contains("mac")) out.add(Path.of(home, "Library", "Application Support", "minecraft"));
    else if (os.contains("win")) {
      String appData = System.getenv("APPDATA");
      if (appData != null) out.add(Path.of(appData, ".minecraft"));
    } else out.add(Path.of(home, ".minecraft"));
    return out.stream().map(p -> p.resolve("assets").resolve("blclient")).toList();
  }

  /** The Badlion game folder (the parent of {@code assets/blclient}) that has a Badlion profile folder, if any. */
  public static Optional<Path> gameDir() {
    for (Path dir : candidates()) {
      Path game = dir.getParent().getParent();
      if (Files.isDirectory(game.resolve("BLClient-Mod-Profiles"))) return Optional.of(game);
    }
    return Optional.empty();
  }

  /** Opens the first install that has an index, or empty when there is none ({@link AssetSources} then uses the CDN). */
  public static Optional<LocalBadlionAssets> find() throws IOException {
    for (Path dir : candidates()) {
      Path index = dir.resolve("assets.json");
      if (Files.isRegularFile(index)) return Optional.of(open(dir));
    }
    return Optional.empty();
  }

  /** Opens the install whose {@code assets.json} and {@code objects/} are in {@code dir}. */
  public static LocalBadlionAssets open(Path dir) throws IOException {
    return new LocalBadlionAssets(dir, AssetIndex.parse(Files.readAllBytes(dir.resolve("assets.json"))));
  }

  @Override
  public synchronized Optional<byte[]> read(String path) throws IOException {
    Integer chunk = chunkOf.get(strip(path));
    if (chunk == null) return Optional.empty();
    ZipFile jar = jar(chunk);
    ZipEntry entry = jar.getEntry(strip(path));
    if (entry == null) return Optional.empty();
    try (InputStream in = jar.getInputStream(entry)) {
      return Optional.of(in.readAllBytes());
    }
  }

  @Override
  public boolean exists(String path) {
    return chunkOf.containsKey(strip(path));
  }

  /** Unchanged since stage 1, so the decoded-frame cache survives this stage's longer {@link #describe}. */
  @Override
  public String bundleId() {
    return "Badlion install (assets " + index.id() + ", " + chunkOf.size() + " files)";
  }

  @Override
  public String describe() {
    return "Badlion install (assets " + index.id() + note + ")";
  }

  private ZipFile jar(int chunk) throws IOException {
    ZipFile jar = jars.get(chunk);
    if (jar == null) {
      jar = new ZipFile(chunkJar(chunk).toFile());
      jars.put(chunk, jar);
    }
    return jar;
  }

  private static String strip(String path) {
    return AssetIndex.strip(path);
  }

  @Override
  public synchronized void close() throws IOException {
    for (ZipFile jar : jars.values()) jar.close();
    jars.clear();
  }
}
