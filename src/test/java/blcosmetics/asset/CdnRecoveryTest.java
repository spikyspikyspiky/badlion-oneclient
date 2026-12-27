package blcosmetics.asset;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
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
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Audit 9 R1/R2, for players without a Badlion install:
 * <ul>
 *   <li>a download whose body stalls is cancelled at its deadline, and the chunk queued behind it still downloads (the
 *       real HTTP download step, against a local server);
 *   <li>a chunk that fails on a loader's three tries throws {@link ChunkUnavailableException}, and a catalog read through
 *       {@link AssetSource#untilAvailable} comes back once the chunk does, with no restart;
 *   <li>a chunk whose bytes never match its SHA-1 is given up after {@link CdnAssets#MAX_MISMATCHES} downloads.
 * </ul>
 */
public final class CdnRecoveryTest {
  public static void main(String[] args) throws Exception {
    stalledDownload();
    transientThenRecovered();
    mismatchGivenUp();
    System.out.println("CdnRecoveryTest passed");
  }

  private static void stalledDownload() throws Exception {
    byte[] c1 = zip("a.png", "a"), c2 = zip("b.png", "b");
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "test http");
      t.setDaemon(true);
      return t;
    }));
    server.createContext("/", ex -> {
      String path = ex.getRequestURI().getPath();
      if (path.endsWith("-1.zip")) { // headers and a few bytes, then nothing
        ex.sendResponseHeaders(200, c1.length);
        OutputStream out = ex.getResponseBody();
        out.write(c1, 0, 8);
        out.flush();
        try {
          Thread.sleep(30_000);
        } catch (InterruptedException ignored) {
          // server stopping
        }
        ex.close();
      } else {
        ex.sendResponseHeaders(200, c2.length);
        try (OutputStream out = ex.getResponseBody()) {
          out.write(c2);
        }
      }
    });
    server.start();
    try {
      HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
      List<String> host = List.of("http://127.0.0.1:" + server.getAddress().getPort() + "/");
      AssetIndex index = new AssetIndex(8, "test", Map.of("a.png", 1, "b.png", 2), Map.of(1, sha1(c1), 2, sha1(c2)));
      CdnAssets cdn = CdnAssets.forTest(Files.createTempDirectory("blstall"), index, 60_000,
          (name, target, sha1) -> CdnAssets.download(http, host, name, target, sha1, Duration.ofSeconds(5), Duration.ofSeconds(1)));
      long start = System.currentTimeMillis();
      cdn.prefetch("a.png"); // stalls
      cdn.prefetch("b.png"); // queued behind it on the one download thread
      waitFor(() -> cdn.ready("b.png"), 10_000, "the chunk behind a stalled download downloads");
      long ms = System.currentTimeMillis() - start;
      check(ms >= 900 && ms < 8_000, "it waited for the stalled one's 1 s deadline, no longer (" + ms + " ms)");
      check(new String(cdn.read("b.png").orElseThrow(), StandardCharsets.UTF_8).equals("b"), "and reads");
      check(!cdn.ready("a.png") && cdn.failures.containsKey(1), "the stalled chunk failed (and is retried later)");
      cdn.close();
    } finally {
      server.stop(0);
    }
  }

  private static void transientThenRecovered() throws Exception {
    byte[] c = zip("blc/cosmetics/cosmetics.json", "{\"cosmetics\":[]}");
    AssetIndex index = new AssetIndex(9, "test", Map.of("blc/cosmetics/cosmetics.json", 1), Map.of(1, sha1(c)));
    AtomicInteger tries = new AtomicInteger();
    CdnAssets cdn = CdnAssets.forTest(Files.createTempDirectory("blblip"), index, 20, (name, target, sha1) -> {
      if (tries.incrementAndGet() <= 4) throw new IOException("network blip " + tries.get());
      Files.write(target, c);
    });
    // a loader's read: three tries (waiting out 20 and 40 ms), then a transient failure, not a miss
    try {
      cdn.read("blc/cosmetics/cosmetics.json");
      throw new AssertionError("the read should have failed");
    } catch (ChunkUnavailableException expected) {
      check(tries.get() == 3, "three tries before giving up the read (" + tries.get() + ")");
    }
    // the catalog loop tries again and gets it once the chunk downloads
    AtomicInteger rounds = new AtomicInteger();
    String catalog = AssetSource.untilAvailable("test catalog", 50, () -> {
      rounds.incrementAndGet();
      return new String(cdn.read("blc/cosmetics/cosmetics.json").orElseThrow(), StandardCharsets.UTF_8);
    });
    check(catalog.equals("{\"cosmetics\":[]}"), "the catalog recovers without a restart");
    check(tries.get() == 5 && cdn.ready("blc/cosmetics/cosmetics.json") && !cdn.failures.containsKey(1),
        "the chunk recovered on its fifth download (" + tries.get() + ", " + rounds.get() + " rounds)");
    cdn.close();
  }

  private static void mismatchGivenUp() throws Exception {
    byte[] c = zip("x.png", "x");
    AssetIndex index = new AssetIndex(10, "test", Map.of("x.png", 1), Map.of(1, sha1(c)));
    AtomicInteger tries = new AtomicInteger();
    CdnAssets cdn = CdnAssets.forTest(Files.createTempDirectory("blsha"), index, 10, (name, target, sha1) -> {
      tries.incrementAndGet();
      throw new CdnAssets.ChecksumMismatch("SHA-1 mismatch from every host");
    });
    try {
      cdn.read("x.png");
      throw new AssertionError("the read should have failed");
    } catch (ChunkUnavailableException wrong) {
      throw new AssertionError("a chunk given up is a final miss, not a transient one");
    } catch (IOException expected) {
      check(tries.get() == CdnAssets.MAX_MISMATCHES, "downloaded " + CdnAssets.MAX_MISMATCHES + " times (" + tries.get() + ")");
    }
    Thread.sleep(200); // well past every retry delay
    cdn.prefetch("x.png");
    try {
      cdn.read("x.png");
    } catch (IOException expected) {
      // still given up
    }
    Thread.sleep(50);
    check(tries.get() == CdnAssets.MAX_MISMATCHES && !cdn.ready("x.png"), "never downloaded again this session");
    cdn.close();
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

  private static void waitFor(java.util.function.BooleanSupplier ok, long ms, String what) throws InterruptedException {
    long end = System.currentTimeMillis() + ms;
    while (!ok.getAsBoolean()) {
      if (System.currentTimeMillis() > end) throw new AssertionError("timed out: " + what);
      Thread.sleep(10);
    }
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
