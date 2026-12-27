package blcosmetics.net;

import blcosmetics.BadlionCosmetics;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Other players' emotes: Badlion's subscription set {@code lx_0} (research/src/net/badlion/a/lx_0.java), fed from the
 * world's entity add/remove for remote players ({@code adm.java:779-791}) and reset on every world load
 * ({@code ave.java:2165-2180} -> {@code hooks/f.cU} -> {@code lx_0.LW}); its sender "PlayerVisibilityThread"
 * {@code aBG} (1 s polls, sends 5 polls after a change: {@code request.f {fullUpdate, players:[{t, u}]}}); and the
 * receiver "PlayerUpdateThread" {@code aBF}, whose EMOTE messages are dispatched on the client thread each frame
 * ({@code aBF.bpU} from {@code Wrapper.frameTick}). The native {@code sendPlayerUpdate}/{@code getPendingPlayerUpdate}
 * are one {@code playertracker.PlayerTracker/Track} bidi stream; requests carry the JSON with {@code uuid} and
 * {@code jwt} merged in and encrypted like the other calls ({@link BadlionApi}); replies are plain JSON. Other players'
 * SPRAY messages place the spray ({@code Sprays.receive}); a CAPE message with id -1 re-looks the player up
 * ({@code aBF.java:84-86}).
 *
 * <p>The stream (a call on {@link H2Channel#BADLION}, the one connection the unary calls share, with the native
 * channel's 25 s keepalive) opens when there is a subscription to send
 * and stays open while players are subscribed. It belongs to one account: an account switch, sign-out or a JWT the
 * refresh gave up on closes it (A4-M3/M4). Reopening follows gRPC core's default connection backoff, which Badlion's
 * channel keeps (1 s, x1.6, +-20 % jitter, 120 s cap; {@code AddLocation} sets no reconnect arguments), counted from
 * every open and reset once the server accepts the call (A5-M1). {@code grpc-status} 7/16 or HTTP 401/403 stop it until
 * a new JWT (16/401 also ask the sign-in for one). Every connect sends one frame: {@code fullUpdate} plus everyone subscribed (A4-M1).
 */
public final class PlayerTracker {
  static final String HOST = "launchermessenger.badlion.net", PATH = "/playertracker.PlayerTracker/Track";
  /** gRPC core's connection backoff defaults (backoff.h: initial 1 s, multiplier 1.6, jitter 0.2, max 120 s). */
  static final long BACKOFF_INITIAL_MS = 1_000, BACKOFF_MAX_MS = 120_000;
  static final double BACKOFF_MULTIPLIER = 1.6, BACKOFF_JITTER = 0.2;

  // ---- lx_0 ----
  private boolean fullUpdate;
  private final Queue<JsonObject> pending = new ConcurrentLinkedQueue<>();
  private final List<UUID> players = new ArrayList<>();
  /** {@code aBF.crO}: emote messages waiting for the client thread. */
  private final Queue<JsonObject> emotes = new ConcurrentLinkedQueue<>();

  private final BadlionApi api;
  private final boolean logRequests;
  private volatile String status = "not connected";

  // ---- the stream (visibility thread, except where noted) ----
  private volatile H2Channel.Call call;
  /** The account {@link #call} was opened for. */
  private UUID callAccount;
  /** A JWT the server refused (grpc-status 7/16, HTTP 401/403); set from the reader thread. A new JWT may try again. */
  private volatile String refused;
  private final Backoff backoff = new Backoff();
  /** Set on the reader thread when the stream ends and players are still subscribed. */
  private volatile boolean reconnect;

  public PlayerTracker(BadlionApi api, boolean logRequests) {
    this.api = api;
    this.logRequests = logRequests;
  }

  public String status() {
    return status;
  }

  private static JsonObject entry(UUID u, int t) {
    JsonObject a = new JsonObject();
    a.addProperty("t", t);
    a.addProperty("u", u.toString());
    return a;
  }

  /** {@code lx_0.addPlayer}: a remote player entered your world. */
  public synchronized void addPlayer(UUID u) {
    if (!players.contains(u)) {
      players.add(u);
      pending.add(entry(u, 1));
    }
  }

  /** {@code lx_0.removePlayer}. */
  public synchronized void removePlayer(UUID u) {
    if (players.remove(u)) pending.add(entry(u, 0));
  }

  /** {@code lx_0.LW}: every world load (including to no world), start over. */
  public synchronized void clear() {
    players.clear();
    pending.clear();
    fullUpdate = true;
  }

  /** {@code lx_0.LX}: the server asked for everything again. */
  private synchronized void resendAll() {
    for (UUID u : players) pending.add(entry(u, 1));
    fullUpdate = true;
  }

  private synchronized boolean hasPending() {
    return fullUpdate || !pending.isEmpty();
  }

  private synchronized boolean hasPlayers() {
    return !players.isEmpty();
  }

  /** {@code lx_0.LZ}: the next {@code request.f}. */
  private synchronized JsonObject next() {
    JsonObject f = new JsonObject();
    if (fullUpdate) {
      f.addProperty("fullUpdate", true);
      fullUpdate = false;
    }
    JsonArray arr = new JsonArray();
    while (!pending.isEmpty()) arr.add(pending.poll());
    f.add("players", arr);
    return f;
  }

  /** The first frame of a new stream: the server knows nothing yet, so a full update with everyone subscribed. */
  private synchronized JsonObject first() {
    pending.clear();
    resendAll();
    return next();
  }

  public void start() {
    Thread vis = new Thread(this::visibility, "PlayerVisibilityThread");
    vis.setDaemon(true);
    vis.start();
  }

  /** {@code aBG.run} (aBG.java:22-57), plus the stream's lifecycle. */
  private void visibility() {
    int countdown = -1;
    while (true) {
      try {
        blcosmetics.ModSwitch.awaitOn(); // parked while the mod is switched off: no poll, no stream
        BadlionApi.Identity id = BadlionCosmetics.ACCOUNT.identity();
        H2Channel.Call c = call;
        if (c != null && (id == null || !id.uuid().equals(callAccount))) { // A4-M3/M4: not this account's stream any more
          call = null;
          c.cancel();
          status = id == null ? "not signed in" : "account changed";
        }
        if (reconnect) { // the stream ended with players subscribed: queue a full update, sent after the backoff
          reconnect = false;
          if (hasPlayers()) resendAll();
        }
        if (hasPending() && countdown == -1) countdown = 5;
        if (hasPending() && countdown == 0) {
          send(id);
          countdown = -1;
        }
        if (countdown > 0) --countdown;
        Thread.sleep(1_000);
      } catch (InterruptedException e) {
        return;
      } catch (Exception e) {
        status = "error (" + e.getClass().getSimpleName() + ")";
      }
    }
  }

  /**
   * An account switch (audit 6 M4): the stream ends now instead of on the next one-second poll, and the shared connection
   * closes so the next account's calls open a new one. A full update with everyone subscribed is queued, as the world
   * load after Badlion's restart would ({@code lx_0.LW}); it goes out once the new account is signed in, on a new stream
   * with a fresh backoff, and never without an identity (an account with no Badlion account sends nothing).
   */
  public void accountSwitched() {
    H2Channel.Call c = call;
    call = null;
    if (c != null) c.cancel();
    status = "account changed";
    H2Channel.BADLION.drop();
    backoff.restart();
    resendAll();
  }

  /** Sends the pending frame on the open stream, or opens one with it; leaves it pending while that isn't allowed. */
  private void send(BadlionApi.Identity id) throws IOException {
    // id was read at the top of this poll; an account switch since then must not reach the new connection with it
    if (id == null || id.jwt().equals(refused) || id != BadlionCosmetics.ACCOUNT.identity()) return;
    H2Channel.Call c = call;
    if (c != null && !c.isClosed()) {
      if (logRequests) BadlionCosmetics.LOG.info("[request] Track frame as {}", BadlionApi.tag(id.uuid()));
      if (!c.send(frame(api, id, next()), 10_000)) status = "disconnected (send stalled)";
      return;
    }
    if (!backoff.ready()) return;
    open(id);
  }

  /** One gRPC message's protobuf: field 1 = the encrypted request. */
  static byte[] frame(BadlionApi api, BadlionApi.Identity id, JsonObject request) throws IOException {
    JsonObject body = request.deepCopy();
    body.addProperty("uuid", id.uuid().toString());
    body.addProperty("jwt", id.jwt());
    byte[] sealed = BadlionApi.seal(body.toString());
    ByteArrayOutputStream proto = new ByteArrayOutputStream(sealed.length + 6);
    proto.write(0x0A);
    Grpc.writeVarint(proto, sealed.length);
    proto.writeBytes(sealed);
    return proto.toByteArray();
  }

  /**
   * Opens the Track stream with its first frame. It counts as connected only once the server answers ({@code aBF}'s
   * reader, on the call's thread); the backoff step is taken now, whatever happens next.
   */
  private void open(BadlionApi.Identity id) {
    backoff.opened();
    if (logRequests) BadlionCosmetics.LOG.info("[request] gRPC Track (stream) as {}", BadlionApi.tag(id.uuid()));
    status = "connecting";
    UUID account = id.uuid();
    String jwt = id.jwt();
    try {
      H2Channel.Call c = H2Channel.BADLION.open(PATH, List.of(
          new Hpack.Field("user-agent", CosmeticLookup.GRPC_USER_AGENT),
          new Hpack.Field("grpc-accept-encoding", CosmeticLookup.GRPC_ACCEPT_ENCODING)), new Reader(jwt));
      call = c;
      callAccount = account;
      if (!c.send(frame(api, id, first()), 10_000)) status = "disconnected (send stalled)";
    } catch (IOException e) {
      status = "unavailable (" + e.getClass().getSimpleName() + ")";
      reconnect = true;
    }
  }

  /** {@code aBF.run}: the stream's events, on its reader thread. */
  private final class Reader implements H2Channel.Listener {
    private final String jwt;

    Reader(String jwt) {
      this.jwt = jwt;
    }

    @Override
    public void headers(int httpStatus, Integer grpcStatus, java.util.Map<String, String> headers) {
      if (httpStatus == 200 && grpcStatus == null) {
        status = "connected";
        backoff.reset(); // the call was accepted: like gRPC's backoff, which resets once the connection is READY (A5-M1)
      }
    }

    @Override
    public void message(byte[] proto) {
      String json = jsonField(proto);
      if (json != null) handle(json);
    }

    @Override
    public void closed(Integer grpcStatus, int httpStatus, String reason) {
      boolean terminal = grpcStatus != null && (grpcStatus == 7 || grpcStatus == 16) || httpStatus == 401 || httpStatus == 403;
      if (terminal) {
        refused = jwt;
        // Stopped for this JWT; a refusal doesn't sign in again (audit 6 M1: that re-signed in every 10 minutes for the
        // whole session, where Badlion never signs in again in game). A new JWT (account switch, or a refresh an account
        // call asked for) opens the stream again.
        status = "refused (" + (grpcStatus != null ? "grpc-status " + grpcStatus : "HTTP " + httpStatus) + "), stopped until a new sign-in";
      } else if (!"cancelled".equals(reason)) {
        status = "disconnected (" + (grpcStatus != null ? "grpc-status " + grpcStatus : reason) + ")";
        reconnect = true;
      }
    }
  }

  /** gRPC core's {@code BackOff} (src/core/lib/backoff/backoff.cc) with the default connection parameters. */
  static final class Backoff {
    private long current = BACKOFF_INITIAL_MS, readyAt;
    private final java.util.Random random = new java.util.Random();

    synchronized boolean ready() {
      return System.currentTimeMillis() >= readyAt;
    }

    /** One attempt: the next one may start after the current delay (with jitter), and the delay grows. */
    synchronized void opened() {
      double jitter = 1 + BACKOFF_JITTER * (random.nextDouble() * 2 - 1);
      readyAt = System.currentTimeMillis() + (long) (current * jitter);
      current = Math.min((long) (current * BACKOFF_MULTIPLIER), BACKOFF_MAX_MS);
    }

    /** A new account: no delay before its first open, and the delays start over. */
    synchronized void restart() {
      current = BACKOFF_INITIAL_MS;
      readyAt = 0;
    }

    synchronized void reset() {
      current = BACKOFF_INITIAL_MS;
    }

    synchronized long delay() {
      return current;
    }
  }

  private static String jsonField(byte[] proto) {
    try {
      byte[] f = SignIn.fields(proto).get(1);
      return f == null ? null : new String(f, StandardCharsets.UTF_8);
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * {@code aBF.b(g)} (aBF.java:63-90). A malformed message is skipped and the stream keeps reading, as {@code aBF.run}
   * catches and loops (A4-L3). A CAPE -1 for your own UUID is ignored: Badlion's {@code abx_0.addPlayer} answers your
   * own UUID from your list, never from a lookup (abx_0.java:25-36, A4-L1).
   */
  void handle(String json) {
    try {
      JsonElement e = new JsonParser().parse(json);
      if (!(e instanceof JsonObject g)) return;
      if (g.get("resendAllPlayers") instanceof JsonPrimitive r && r.getAsBoolean()) {
        resendAll();
        return;
      }
      if (!(g.get("uuid") instanceof JsonPrimitive) || !(g.get("cosmeticType") instanceof JsonPrimitive t)) return;
      switch (t.getAsString()) {
        case "EMOTE" -> emotes.add(g);
        case "CAPE" -> {
          if (g.get("cosmeticId") instanceof JsonPrimitive id && id.getAsInt() == -1) {
            UUID who = UUID.fromString(g.get("uuid").getAsString());
            if (!BadlionCosmetics.isSelf(who)) BadlionCosmetics.LOOKUP.refresh(who);
          }
        }
        case "SPRAY" -> blcosmetics.spray.Sprays.receive(g.get("extraData"), // aBF.java:74-86
            g.get("tickOffset") instanceof JsonPrimitive o && o.isNumber() ? o.getAsFloat() : null);
        default -> { }
      }
    } catch (RuntimeException malformed) {
      // skipped
    }
  }

  /** {@code aBF.bpU()}: once per frame on the client thread. */
  public void dispatch() {
    JsonObject g;
    while ((g = emotes.poll()) != null) {
      try {
        UUID uuid = UUID.fromString(g.get("uuid").getAsString());
        int id = g.get("cosmeticId") instanceof JsonPrimitive p ? p.getAsInt() : -1;
        JsonObject extra = g.get("extraData") instanceof JsonObject x ? x : null;
        Float offset = g.get("tickOffset") instanceof JsonPrimitive o ? o.getAsFloat() : null;
        blcosmetics.emote.Emotes.receive(uuid, id, extra, offset);
      } catch (RuntimeException bad) {
        // a malformed message is skipped
      }
    }
  }
}
