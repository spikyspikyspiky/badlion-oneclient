package blcosmetics.diff;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/**
 * The installed Badlion Client, in its own class loader: the decrypted client ({@code BLClient.dat}, decoded at test time
 * by {@code tools/badlion-decode.py} into {@code build/badlionDiff/}), then {@code BLClient.jar} (Badlion's patched
 * Minecraft, notch names), then the libraries its {@code BLClient.json} lists (from the launcher's {@code libraries/}),
 * with Badlion's asset chunks ({@code assets/blclient/objects/data*.jar}) as resources, as Badlion reads them from its
 * classpath. Its parent is the platform loader, so no mod or Feather class leaks in; the harness talks to it through
 * reflection ({@link R}). The fake GL ({@code org.lwjgl.*}) and the harness's hook classes are shared, so both sides
 * record into one {@link GlRecorder}.
 */
final class DiffBadlion extends ClassLoader {
  static { registerAsParallelCapable(); }

  static final Path GAME = Paths.get(System.getProperty("user.home"), "Library", "Application Support", "minecraft");
  static final Path VERSION = GAME.resolve("versions/BLClient/PRODUCTION4/1.8.9");

  private final List<ZipFile> classJars = new ArrayList<>();
  private final List<ZipFile> resourceJars = new ArrayList<>();
  private final Map<ZipFile, Path> paths = new HashMap<>();

  private DiffBadlion(List<Path> classes, List<Path> resources) throws IOException {
    super("badlion", ClassLoader.getPlatformClassLoader());
    for (Path p : classes) {
      ZipFile z = new ZipFile(p.toFile());
      classJars.add(z);
      paths.put(z, p);
    }
    resourceJars.addAll(classJars);
    for (Path p : resources) {
      ZipFile z = new ZipFile(p.toFile());
      resourceJars.add(z);
      paths.put(z, p);
    }
  }

  /** Badlion's asset chunks (cosmetic models, textures, catalogs), in index order. */
  static List<Path> assetJars() throws IOException {
    Path objects = GAME.resolve("assets/blclient/objects");
    List<Path> out = new ArrayList<>();
    if (!Files.isDirectory(objects)) return out;
    try (DirectoryStream<Path> d = Files.newDirectoryStream(objects, "data*.jar")) {
      for (Path p : d) out.add(p);
    }
    out.sort(Comparator.comparing(Path::toString));
    return out;
  }

  /** Loads the installed Badlion, or empty (with the reason printed) when it isn't installed. */
  static Optional<DiffBadlion> open() throws Exception {
    Path dat = VERSION.resolve("BLClient.dat"), jar = VERSION.resolve("BLClient.jar"), json = VERSION.resolve("BLClient.json");
    if (!Files.isRegularFile(dat) || !Files.isRegularFile(jar) || !Files.isRegularFile(json) || assetJars().isEmpty()) {
      System.out.println("badlionDiff: Badlion Client 1.8.9 isn't installed (versions/BLClient, assets/blclient); skipped");
      return Optional.empty();
    }
    Path decoded = decode(dat);
    if (decoded == null) return Optional.empty();
    List<Path> classes = new ArrayList<>(List.of(decoded, jar));
    for (JsonElement lib : JsonParser.parseString(Files.readString(json)).getAsJsonObject().getAsJsonArray("libraries")) {
      Path p = library(lib.getAsJsonObject());
      if (p != null) classes.add(p);
    }
    return Optional.of(new DiffBadlion(classes, assetJars()));
  }

  /**
   * The decrypted client for this {@code BLClient.dat}, cached by its SHA-1 in {@code build/badlionDiff} (Badlion's
   * launcher rewrites the file on every launch, often with the same contents). Null when decoding isn't possible here.
   */
  private static Path decode(Path dat) throws Exception {
    MessageDigest sha = MessageDigest.getInstance("SHA-1");
    String hash = HexFormat.of().formatHex(sha.digest(Files.readAllBytes(dat))).substring(0, 12);
    Path out = Paths.get("build/badlionDiff/client-" + hash + ".jar");
    if (Files.isRegularFile(out)) return out;
    try (DirectoryStream<Path> d = Files.newDirectoryStream(Paths.get("build/badlionDiff"), "client-*.jar")) {
      for (Path old : d) Files.delete(old); // an older client's classes
    } catch (NoSuchFileException ignored) {}
    Process p = new ProcessBuilder("python3", "tools/badlion-decode.py", out.toString()).inheritIO().start();
    int code = p.waitFor();
    if (code == 2) {
      System.out.println("badlionDiff: skipped");
      return null;
    }
    if (code != 0 || !Files.isRegularFile(out)) throw new IllegalStateException("badlion-decode failed (" + code + ")");
    return out;
  }

  /**
   * A library's jar under the launcher's {@code libraries/} (maven layout), or null for what the harness doesn't load:
   * JCEF, Twitch, platform natives and log4j-core
   * (log4j-api's simple logger prints Badlion's errors). LWJGL's GL classes come from the harness (see loadClass).
   */
  private static Path library(JsonObject lib) {
    String name = lib.get("name").getAsString();
    if (name.startsWith("org.lwjgl.lwjgl:lwjgl-platform") || name.startsWith("me.friwi") || name.startsWith("tv.twitch")
        || name.startsWith("org.apache.logging.log4j:log4j-core") || lib.has("natives")) return null;
    String[] g = name.split(":");
    Path libs = GAME.resolve("libraries");
    List<Path> candidates = new ArrayList<>();
    candidates.add(libs.resolve(g[0].replace('.', '/')).resolve(g[1]).resolve(g[2]).resolve(g[1] + "-" + g[2] + ".jar"));
    JsonObject downloads = lib.getAsJsonObject("downloads");
    if (downloads != null && downloads.has("artifact") && downloads.getAsJsonObject("artifact").has("path")) {
      String path = downloads.getAsJsonObject("artifact").get("path").getAsString();
      candidates.add(libs.resolve(path));
      candidates.add(libs.resolve(path.substring(1))); // where Badlion's launcher puts some (its first letter dropped)
    }
    return candidates.stream().filter(Files::isRegularFile).findFirst().orElse(null);
  }

  /** Harness classes Badlion's code is redirected to; they come from the harness's own loader. */
  private static final Set<String> SHARED = Set.of("blcosmetics.diff.Hooks", "blcosmetics.diff.GlRecorder");

  @Override
  protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
    if (SHARED.contains(name) || name.startsWith("org.lwjgl.opengl.")) return DiffBadlion.class.getClassLoader().loadClass(name);
    return super.loadClass(name, resolve);
  }

  /** Defines a harness-generated class (bytecode the harness built) in Badlion's loader, beside its own classes. */
  Class<?> define(String name, byte[] bytes) {
    return defineClass(name, bytes, 0, bytes.length);
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    byte[] bytes = read(name.replace('.', '/') + ".class", classJars);
    if (bytes == null) throw new ClassNotFoundException(name);
    bytes = Redirect.rewrite(name, bytes);
    return defineClass(name, bytes, 0, bytes.length);
  }

  private static byte[] read(String entry, List<ZipFile> jars) {
    try {
      for (ZipFile z : jars) {
        ZipEntry e = null;
        // Multi-release jars (log4j-api's StackLocator): the newest version's class this JVM can run.
        for (int v = 21; v >= 9 && e == null && entry.endsWith(".class"); v--) e = z.getEntry("META-INF/versions/" + v + "/" + entry);
        if (e == null) e = z.getEntry(entry);
        if (e != null) try (InputStream in = z.getInputStream(e)) {
          return in.readAllBytes();
        }
      }
      return null;
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  /** Every resource name in Badlion's asset chunks starting with {@code prefix} and ending with {@code suffix}, sorted. */
  List<String> assets(String prefix, String suffix) {
    TreeSet<String> out = new TreeSet<>();
    for (ZipFile z : resourceJars.subList(classJars.size(), resourceJars.size()))
      z.stream().map(ZipEntry::getName).filter(n -> n.startsWith(prefix) && n.endsWith(suffix)).forEach(out::add);
    return new ArrayList<>(out);
  }

  /** A resource's bytes, as Badlion's classpath reads it (client, Minecraft, libraries, then asset chunks). */
  byte[] resource(String name) {
    return read(name, resourceJars);
  }

  @Override
  protected URL findResource(String name) {
    for (ZipFile z : resourceJars)
      if (z.getEntry(name) != null)
        try {
          return new URL("jar:" + paths.get(z).toUri() + "!/" + name);
        } catch (MalformedURLException e) {
          return null;
        }
    return null;
  }

  @Override
  protected Enumeration<URL> findResources(String name) {
    URL u = findResource(name);
    return u == null ? Collections.emptyEnumeration() : Collections.enumeration(List.of(u));
  }

  /** A Badlion class by its real (case-sensitive) name; CFR's {@code research/src} renames collisions to {@code x_0}. */
  Class<?> type(String name) {
    try {
      return Class.forName(name, false, this);
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }
}
