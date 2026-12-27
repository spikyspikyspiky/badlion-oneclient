package blcosmetics.net;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import org.slf4j.Logger;

/**
 * Other players' equipped cosmetics, the way Badlion's {@code CosmeticLookupThread} gets them ({@code abx_0},
 * research/src/net/badlion/a/abx_0.java): players are queued once (when their skin is first requested, {@code aCY.J},
 * aCY.java:1705-1718: version-4 UUIDs only, and only if not cached), the thread wakes every second, waits 5 polls after
 * the queue first becomes non-empty, then sends everything queued in one {@code HasCosmeticBulk} request
 * ({@code {"uuids":[...]}}, plaintext, no viewer identity). The response {@code {"d":[...]}} is positional. On an error
 * reply the batch is queued again and the 5-poll wait restarts. Results are kept 3 minutes after their last use
 * ({@code Caffeine.expireAfterAccess(3, MINUTES)}, aCY.java:140).
 *
 * <p>Unlike Badlion's native call, the request goes from Java's HTTP/2 client straight to the gRPC endpoint; the native
 * library's own metadata headers aren't visible in Badlion's code (see DESIGN.md).
 */
public final class CosmeticLookup {
  static final URI ENDPOINT = URI.create("https://launchermessenger.badlion.net/cosmetics.CosmeticsService/HasCosmeticBulk");
  private static final long EXPIRE_MS = 3 * 60_000L;
  /** Backoff on HTTP/gRPC/network errors: 6 s doubling to a 5 min cap (Badlion has no body-only client to lean on). */
  private static final long BACKOFF_MIN_MS = 6_000L, BACKOFF_MAX_MS = 300_000L;
  /** After this many failures a UUID is dropped from the queue (M7): one bad or banned id can't block the batch forever. */
  private static final int MAX_FAILURES = 5;
  /**
   * The gRPC user-agent Badlion's native client sends (grpc-c++ 1.72.2 / core 47.0.0, with the platform; strings in
   * {@code libbadlion_electron.dylib}), and the accept-encoding gRPC core always sends. HasCosmeticBulk carries no
   * viewer JWT, so these headers are all that make the request look like Badlion's own (M6).
   */
  static final String GRPC_USER_AGENT = "grpc-c++/1.72.2 grpc-c/47.0.0 (" + grpcOs() + "; chttp2)";

  /** gRPC core's platform token for the user agent (A3-L6): osx, windows or linux. */
  private static String grpcOs() {
    String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
    return os.contains("mac") ? "osx" : os.contains("win") ? "windows" : "linux";
  }
  static final String GRPC_ACCEPT_ENCODING = "identity, deflate, gzip";

  private final Logger log;
  private final boolean logRequests;
  private final BlockingQueue<UUID> queue = new LinkedBlockingDeque<>();
  private final Map<UUID, Entry> cache = new ConcurrentHashMap<>();
  /** Per-UUID failure counts; a UUID over {@link #MAX_FAILURES} is dropped rather than re-queued (M7). */
  private final Map<UUID, Integer> failed = new ConcurrentHashMap<>();
  /**
   * Players given their list through {@link #put} (the parity probes and badlionDiff): never looked up, and a reply in
   * flight doesn't replace their list. The probes' NPCs have made-up UUIDs, which Badlion answers with empty lists, so
   * a lookup used to wipe their test loadouts a few seconds in (stage 16). Always empty in real play.
   */
  private final java.util.Set<UUID> local = ConcurrentHashMap.newKeySet();
  private volatile String status = "idle";
  private volatile int requests, failures;
  /** Wall-clock time the next send may happen, and the current backoff step. */
  private volatile long backoffUntil, backoffMs = BACKOFF_MIN_MS;
  /** Set true while the worker thread runs, so players can be queued before init finishes (M8). */
  private volatile boolean started;

  private static final class Entry {
    final List<Equipped> cosmetics;
    volatile long lastAccess = System.currentTimeMillis();

    Entry(List<Equipped> cosmetics) {
      this.cosmetics = cosmetics;
    }
  }

  public CosmeticLookup(Logger log, boolean logRequests) {
    this.log = log;
    this.logRequests = logRequests;
  }

  public void start() {
    started = true;
    Thread thread = new Thread(this::run, "Badlion Cosmetics Lookup");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * {@code aCY.J}: queue a player unless cached; only version-4 (online-mode) UUIDs. Queues even before {@link #start}
   * (M8): the worker drains whatever is waiting once it runs. A UUID that has failed too often is left dropped.
   */
  /**
   * A CAPE -1 tracker message: look the player up again ({@code aBF.java:84-86} -> {@code abx_0.addPlayer}, which only
   * queues). The current result stays until the reply replaces it (A4-L2).
   */
  public void refresh(UUID uuid) {
    if (uuid == null || uuid.version() != 4 || local.contains(uuid) || queue.contains(uuid)) return;
    queue.add(uuid);
  }

  public void request(UUID uuid) {
    if (uuid == null || uuid.version() != 4) return;
    if (cache.containsKey(uuid) || queue.contains(uuid) || local.contains(uuid)) return;
    Integer fails = failed.get(uuid);
    if (fails != null && fails >= MAX_FAILURES) return;
    queue.add(uuid);
  }

  /** {@code aCY.H}: the player's cosmetics if looked up (and refreshes their expiry), else null. */
  public List<Equipped> get(UUID uuid) {
    if (uuid == null || uuid.version() != 4) return null;
    Entry e = cache.get(uuid);
    if (e == null) return null;
    e.lastAccess = System.currentTimeMillis();
    return e.cosmetics;
  }

  /** Drops entries not used for 3 minutes. Called once a tick. */
  public void expire() {
    expire(System.currentTimeMillis());
  }

  void expire(long now) {
    for (java.util.Iterator<Entry> it = cache.values().iterator(); it.hasNext(); ) // no lambda per tick (stage 14)
      if (now - it.next().lastAccess > EXPIRE_MS) it.remove();
  }

  /**
   * Puts a list directly (tests, badlionDiff, the parity probes), as a reply's list would be stored. The player becomes
   * local-only ({@link #local}): taken out of the queue and never looked up until {@link #clear}.
   */
  void put(UUID uuid, List<Equipped> cosmetics) {
    local.add(uuid);
    queue.remove(uuid);
    cache.put(uuid, new Entry(Equipped.byType(cosmetics)));
  }

  /**
   * {@code aCY.bsb().invalidateAll()} on world unload ({@code hooks/f.java:23-45}): drop lookups so a reconnect refetches.
   * Other players only; your own list lives in {@link SignIn#own}.
   */
  public void clear() {
    cache.clear();
    queue.clear();
    failed.clear();
    local.clear();
    backoffUntil = 0;
    backoffMs = BACKOFF_MIN_MS;
  }

  public String status() {
    return status + ", " + cache.size() + " cached, " + requests + " requests" + (failures > 0 ? ", " + failures + " failed" : "");
  }

  private void run() {
    int wait = -1;
    while (true) {
      try {
        blcosmetics.ModSwitch.awaitOn(); // parked while the mod is switched off: no poll, no request
        blcosmetics.BadlionCosmetics.SIGN_IN.awaitSignedIn(); // only once signed in, as in Badlion (audit 6 A-L3, audit 7 M5)
      } catch (InterruptedException e) {
        return;
      }
      long now = System.currentTimeMillis();
      boolean ready = !queue.isEmpty() && now >= backoffUntil;
      if (ready && wait == -1) wait = 5;
      if (ready && wait == 0) {
        List<UUID> batch = new ArrayList<>();
        queue.drainTo(batch);
        try {
          List<List<Equipped>> results = fetch(batch);
          for (int i = 0; i < batch.size(); i++) {
            List<Equipped> list = results.get(i);
            if (list != null && !local.contains(batch.get(i))) {
              cache.put(batch.get(i), new Entry(list));
              failed.remove(batch.get(i));
            }
          }
          if (backoffMs != BACKOFF_MIN_MS) log.info("Badlion cosmetic lookup recovered");
          backoffMs = BACKOFF_MIN_MS;
          backoffUntil = 0;
          status = "ok";
        } catch (blcosmetics.ModSwitch.Off off) {
          // switched off mid-call: not a failure; the cache and queue were cleared, and switching on asks again
        } catch (RetryAfter retry) {
          failures++;
          requeue(batch);
          backoffUntil = System.currentTimeMillis() + retry.delayMs;
          if (!status.startsWith("rate limited")) log.info("Badlion cosmetic lookup rate limited; backing off {} ms", retry.delayMs);
          status = "rate limited, retry in " + retry.delayMs / 1000 + " s";
        } catch (IOException | RuntimeException e) {
          failures++;
          requeue(batch);
          long delay = backoffMs;
          backoffMs = Math.min(backoffMs * 2, BACKOFF_MAX_MS);
          backoffUntil = System.currentTimeMillis() + delay;
          String msg = "lookup failed: " + e.getMessage();
          if (!status.equals(msg)) log.info("Badlion cosmetic lookup failed ({} players): {}; retry in {} s", batch.size(), e.toString(), delay / 1000);
          status = msg;
        } catch (InterruptedException e) {
          return;
        }
        wait = -1;
        continue;
      }
      try {
        if (wait > 0) wait--;
        Thread.sleep(1000);
      } catch (InterruptedException e) {
        return;
      }
    }
  }

  /** Re-queues a failed batch, counting each UUID's failures and dropping the ones over {@link #MAX_FAILURES} (M7). */
  private void requeue(List<UUID> batch) {
    for (UUID u : batch) {
      int fails = failed.merge(u, 1, Integer::sum);
      if (fails < MAX_FAILURES && !queue.contains(u)) queue.add(u);
      else if (fails == MAX_FAILURES) log.info("Dropping a Badlion cosmetic lookup after {} failures", MAX_FAILURES);
    }
  }

  /** A gRPC/HTTP rate-limit response, carrying how long to wait (from {@code Retry-After} or the current backoff). */
  private static final class RetryAfter extends IOException {
    final long delayMs;
    RetryAfter(long delayMs) { this.delayMs = delayMs; }
  }

  /** One HasCosmeticBulk call; element {@code i} is player {@code i}'s list, or null when the reply had none. */
  List<List<Equipped>> fetch(List<UUID> players) throws IOException, InterruptedException {
    JsonArray uuids = new JsonArray();
    for (UUID u : players) uuids.add(new com.google.gson.JsonPrimitive(u.toString()));
    JsonObject body = new JsonObject();
    body.add("uuids", uuids);
    requests++;
    if (logRequests) log.info("[request] gRPC HasCosmeticBulk -> {} ({} players)", ENDPOINT.getHost(), players.size());
    byte[] framed = Grpc.frame(body.toString());
    H2Channel.Response response = H2Channel.BADLION.unary(ENDPOINT.getPath(), BadlionApi.HEADERS,
        java.util.Arrays.copyOfRange(framed, 5, framed.length), 15_000);
    int code = response.httpStatus();
    if (code == 429 || code == 503) throw new RetryAfter(retryAfterMs(response, backoffMs));
    if (code != 200) throw new IOException("HTTP " + code);
    Integer grpcStatus = response.grpcStatus();
    // gRPC RESOURCE_EXHAUSTED (8) / UNAVAILABLE (14) are backoff-worthy rate-limit states.
    if (grpcStatus != null && (grpcStatus == 8 || grpcStatus == 14)) throw new RetryAfter(backoffMs);
    if (grpcStatus != null && grpcStatus != 0) throw new IOException("gRPC status " + grpcStatus);
    if (response.message() == null) throw new IOException("Empty gRPC response");
    return parse(Grpc.json(response.message()), players.size());
  }

  /** Honours a {@code Retry-After} header (seconds), capped at the backoff max; falls back to {@code fallback}. */
  private static long retryAfterMs(H2Channel.Response r, long fallback) {
    String v = r.headers().get("retry-after");
    if (v == null) return fallback;
    try {
      return Math.min(Long.parseLong(v.trim()) * 1000L, BACKOFF_MAX_MS);
    } catch (NumberFormatException notSeconds) {
      return fallback;
    }
  }

  /**
   * Parses {@code {"d":[...]}}. Each element is one record {@code {i,t,o,h}} or {@code {"d":[records]}}
   * ({@code response.c.bwU}); records of a type this build doesn't know, or a malformed element, become {@code null}
   * for that one player only (M7) rather than failing the whole batch. Badlion treats any reply containing "error"
   * as a failure ({@code abx_0.java:73-78}).
   */
  public static List<List<Equipped>> parse(String json, int expected) throws IOException {
    if (json.contains("error")) throw new IOException("service error");
    JsonElement root = new JsonParser().parse(json);
    JsonArray d = root.isJsonObject() ? root.getAsJsonObject().getAsJsonArray("d") : null;
    if (d == null) throw new IOException("reply has no d");
    List<List<Equipped>> out = new ArrayList<>(expected);
    for (int i = 0; i < expected; i++) {
      JsonElement element = i < d.size() ? d.get(i) : null;
      if (element == null || element.isJsonNull() || !element.isJsonObject()) {
        out.add(null);
        continue;
      }
      try {
        JsonObject player = element.getAsJsonObject();
        List<Equipped> list = new ArrayList<>();
        if (player.has("d") && player.get("d").isJsonArray()) {
          for (JsonElement r : player.getAsJsonArray("d")) if (r.isJsonObject()) record(r.getAsJsonObject(), list);
        } else record(player, list);
        out.add(Equipped.byType(list)); // adp_0 (found by badlionDiff Integration)
      } catch (RuntimeException badRecord) {
        out.add(null); // one bad player, not the batch
      }
    }
    return out;
  }

  private static void record(JsonObject r, List<Equipped> out) {
    CosmeticType type = CosmeticType.parse(r.has("t") && !r.get("t").isJsonNull() ? r.get("t").getAsString() : null);
    if (type == null || !r.has("i") || !r.get("i").isJsonPrimitive() || !r.get("i").getAsJsonPrimitive().isNumber()) return;
    JsonObject data = r.has("o") && r.get("o").isJsonObject() ? r.getAsJsonObject("o") : null;
    JsonObject global = r.has("h") && r.get("h").isJsonObject() ? r.getAsJsonObject("h") : null;
    out.add(new Equipped(r.get("i").getAsInt(), type, data, global));
  }
}
