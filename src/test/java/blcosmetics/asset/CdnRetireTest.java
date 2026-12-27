package blcosmetics.asset;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Stage 11: a chunk whose hash is unchanged in an older install is read from the install's jar, not downloaded; a build
 * the CDN no longer has (403/404 from every host) moves to the newest build once, both at open and for a chunk read.
 */
public final class CdnRetireTest {
  public static void main(String[] args) throws Exception {
    byte[] c1 = zip("a.txt", "from the install"), c2 = zip("b.txt", "downloaded"), c3 = zip("c.txt", "old build"),
        c3new = zip("c.txt", "new build");

    // An install at id 6 shares chunk 1 with the CDN's build 7; its chunk 2 differs.
    Path install = Files.createTempDirectory("blinstall");
    Files.createDirectories(install.resolve("objects"));
    Files.write(install.resolve("objects/data1.jar"), c1);
    Files.write(install.resolve("objects/data2.jar"), zip("b.txt", "stale"));
    Files.writeString(install.resolve("assets.json"), "{\"id\":6,\"version\":\"old\",\"chunkData\":[{\"chunkId\":1,\"chunkHash\":\"" + sha1(c1)
        + "\",\"files\":[{\"absolutePath\":\"a.txt\"}]},{\"chunkId\":2,\"chunkHash\":\"0000\",\"files\":[{\"absolutePath\":\"b.txt\"}]}]}");
    LocalBadlionAssets seed = LocalBadlionAssets.open(install);

    AssetIndex index7 = new AssetIndex(7, "test", Map.of("a.txt", 1, "b.txt", 2, "c.txt", 3), Map.of(1, sha1(c1), 2, sha1(c2), 3, sha1(c3)));
    AssetIndex index8 = new AssetIndex(8, "test", Map.of("c.txt", 3), Map.of(3, sha1(c3new)));
    AtomicInteger loads = new AtomicInteger(), refreshes = new AtomicInteger();
    CdnAssets cdn8 = CdnAssets.forTest(Files.createTempDirectory("bl8"), index8, 50, (name, target, sha1) -> Files.write(target, c3new));
    CdnAssets cdn7 = CdnAssets.forTest(Files.createTempDirectory("bl7"), index7, 50, (name, target, sha1) -> {
      if (name.endsWith("-1.zip")) throw new AssertionError("chunk 1 is in the install; it mustn't be downloaded");
      if (name.endsWith("-3.zip")) throw new CdnAssets.Retired(name + ": HTTP 403/404 from every host");
      Files.write(target, c2);
    }, seed, build -> {
      loads.incrementAndGet();
      check(build.equals("X-8"), "the refreshed build is loaded");
      return cdn8;
    }, () -> {
      refreshes.incrementAndGet();
      return "X-8";
    });

    check(text(cdn7, "a.txt").equals("from the install"), "an unchanged chunk reads from the install's jar");
    check(cdn7.describe().contains("1 read from the install"), "F3 says so: " + cdn7.describe());
    check(text(cdn7, "b.txt").equals("downloaded"), "a changed chunk is downloaded");
    check(text(cdn7, "c.txt").equals("new build"), "a retired chunk is read from the newest build");
    check(loads.get() == 1 && refreshes.get() == 1, "asked and loaded once");
    check(cdn7.describe().contains("assets 8"), "F3 shows the newer build: " + cdn7.describe());
    check(text(cdn7, "c.txt").equals("new build") && refreshes.get() == 1, "later reads go straight to it");

    // At open: a retired newest index asks for the newest build once and tries it next.
    List<String> tried = new java.util.ArrayList<>();
    AtomicInteger asked = new AtomicInteger();
    CdnAssets opened = CdnAssets.first(List.of("X-9", "X-7"), build -> {
      tried.add(build);
      if (build.equals("X-9")) throw new CdnAssets.Retired("X-9-assets.json");
      return build.equals("X-10") ? cdn8 : cdn7;
    }, () -> {
      asked.incrementAndGet();
      return "X-10";
    }).orElseThrow();
    check(opened == cdn8 && tried.equals(List.of("X-9", "X-10")) && asked.get() == 1, "retired index: refreshed once, " + tried);

    // 403/404 from every host is a retirement; any other failure isn't.
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    for (int status : new int[] {403, 404, 500})
      server.createContext("/s" + status + "/", ex -> {
        ex.sendResponseHeaders(status, -1);
        ex.close();
      });
    server.start();
    String base = "http://127.0.0.1:" + server.getAddress().getPort();
    HttpClient http = HttpClient.newHttpClient();
    Path target = Files.createTempDirectory("bldl").resolve("x.zip");
    try {
      CdnAssets.download(http, List.of(base + "/s403/", base + "/s404/"), "x.zip", target, "00", Duration.ofSeconds(5), Duration.ofSeconds(5));
      throw new AssertionError("no exception");
    } catch (CdnAssets.Retired expected) {
      // retired
    }
    try {
      CdnAssets.download(http, List.of(base + "/s404/", base + "/s500/"), "x.zip", target, "00", Duration.ofSeconds(5), Duration.ofSeconds(5));
      throw new AssertionError("no exception");
    } catch (CdnAssets.Retired wrong) {
      throw new AssertionError("a 500 isn't a retirement");
    } catch (IOException expected) {
      // an ordinary failure
    }
    try {
      CdnAssets.fetchSmall(http, List.of(base + "/s404/", base + "/s403/"), "X-9-assets.json");
      throw new AssertionError("no exception");
    } catch (CdnAssets.Retired expected) {
      // a missing index is a retirement too
    }
    server.stop(0);
    System.out.println("CdnRetireTest passed");
  }

  private static String text(CdnAssets cdn, String path) throws IOException {
    return new String(cdn.read(path).orElseThrow(), StandardCharsets.UTF_8);
  }

  private static byte[] zip(String name, String body) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream z = new ZipOutputStream(out)) {
      z.putNextEntry(new ZipEntry(name));
      z.write(body.getBytes(StandardCharsets.UTF_8));
    }
    return out.toByteArray();
  }

  private static String sha1(byte[] b) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b));
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
