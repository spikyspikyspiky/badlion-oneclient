package blcosmetics.net;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.account.Account;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;

/**
 * Signs the OneClient account in to Badlion exactly as the real Lunar launcher 3.8.2-ow does (see 07-research-signin),
 * then reads your own equipped cosmetics the way Badlion reads them at startup. Three hops, no native module:
 *
 * <ol>
 *   <li>Lunar authenticator {@code wss://authenticator.lunarclientprod.com/launcher-v3}, initiator
 *       {@code LAUNCHER_BADLION_AUTHENTICATE}: a Mojang session join on the challenge, then the AES-128-GCM
 *       {@code encryptedJwt} back ({@code Backend.successJwt}) -> a Lunar JWT. Runs under the other vendor mods'
 *       shared {@link SessionJoinLock} lease, so their joins can't replace ours before the has-joined check.</li>
 *   <li>owlmessenger {@code wss://owlmessenger.badlion.net} socket.io event {@code auth-Auth-moonsworthAuth}
 *       {@code {jwt, fill_ip:true}} -> the Badlion JWT ({@code badlion_auth.py:91-110}).</li>
 *   <li>{@code cosmetics.CosmeticsService/AvailableCosmeticsPlain} and the store through {@link BadlionApi} (the JWT
 *       and UUID merged into the encrypted request body) -> your owned cosmetics ({@link Account}); the active ones are
 *       shown on your own player.</li>
 * </ol>
 *
 * <p>The Minecraft access token goes only to Mojang's session join. JWTs and the AES secret stay in memory and are
 * never logged; failures are reported with the account name only. Signs in once per account per session, as the Lunar
 * launcher authenticates once per launch ({@code getBadlionJWT}, lunar-main.js:116183-116312), and again only when the
 * account switches, or shortly before the Badlion JWT expires (the launcher's cache keeps it {@code exp - iat - 120 s},
 * lunar-main.js:72424-72455). Sign-in itself changes nothing; equip, unequip, edits and emotes go through {@link Account}.
 */
public final class SignIn {
  /**
   * On by default, as in Badlion (signed in at launch). {@code -Dblcosmetics.signIn=false} turns it off; then your own
   * cosmetics, the menu's equip toggles and emote broadcasts are unavailable.
   */
  private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("blcosmetics.signIn", "true"));
  private static final String INITIATOR = "LAUNCHER_BADLION_AUTHENTICATE";
  private static final String AUTHENTICATOR = "wss://authenticator.lunarclientprod.com/launcher-v3";
  private static final String OWLMESSENGER = "wss://owlmessenger.badlion.net/socket.io/?EIO=3&transport=websocket";
  private static final URI MOJANG_JOIN = URI.create("https://sessionserver.mojang.com/session/minecraft/join");

  /** Tries per account for transient failures before giving up until the account changes (Lunar: one per launch). */
  private static final int MAX_ATTEMPTS = 3;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_2)
      .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build();
  private final boolean logRequests;

  private volatile String status = ENABLED ? "not signed in" : "sign-in disabled";
  private volatile String failure;
  private final Account account;
  private final BadlionApi api;

  public SignIn(boolean logRequests, BadlionApi api, Account account) {
    this.logRequests = logRequests;
    this.api = api;
    this.account = account;
  }

  static String agent() {
    return "Lunar Client Launcher v" + LauncherVersion.current();
  }

  public String status() {
    return status;
  }

  public String failure() {
    return failure;
  }

  /** The sign-in thread, once started. */
  private Thread thread;

  /** Starts the sign-in thread (once; later calls do nothing). */
  public synchronized void start() {
    if (thread != null) return;
    if (!ENABLED) {
      BadlionCosmetics.LOG.info("Badlion sign-in off (-Dblcosmetics.signIn=false)");
      return;
    }
    thread = new Thread(this::run, "Badlion Cosmetics Sign-In");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * The mod was switched off ({@link blcosmetics.ModSwitch}), after {@link Account#clear}: a sign-in in progress is cut
   * off where it is (the authenticator's websocket closes, a Mojang join in flight is cancelled, a wait for the join
   * lease or for PolyPlus ends), the identity goes, and the thread parks until switched on. Anything waiting for a
   * sign-in is let go to find the mod off; the next wait is for the next sign-in.
   */
  public void pause() {
    identity = null;
    status = "switched off";
    java.util.concurrent.CountDownLatch held = signedInOnce;
    signedInOnce = new java.util.concurrent.CountDownLatch(1);
    held.countDown();
    Thread t;
    synchronized (this) {
      t = thread;
    }
    if (t != null) t.interrupt();
  }

  /**
   * Switched on again: the thread wakes and, since {@link Account#clear} started the account over, signs it in with the
   * normal flow ({@link PolyPlusGate}, then the {@link SessionJoinLock} lease), as a fresh launch would.
   */
  public void resume() {
    status = "not signed in";
    wake();
  }

  /** When the next timed refresh is due ({@link #refreshTime}); {@code Long.MAX_VALUE} for none. */
  private volatile long refreshAt = Long.MAX_VALUE;

  /**
   * When to sign in again on a timer: the launcher caches a Badlion JWT for {@code (exp - iat) - 120 s}, and doesn't
   * cache one without an expiry claim (lunar-main.js:72406-72455, "Unable to cache JWT ... as it has no expiry claim"),
   * so it gets a new one per game launch. The Badlion JWT has no {@code exp} (claims: uuid, ticket, username,
   * usingLunarClient; checked live), so it is used for the whole session like the launch's token: no timed refresh. A
   * call rejected as unauthenticated asks for a new one, once ({@link #refreshOnce}, A4-L6).
   */
  static long refreshTime(String jwt) {
    long now = System.currentTimeMillis();
    try {
      String[] parts = jwt.split("\\.");
      JsonObject claims = new JsonParser().parse(new String(java.util.Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)).getAsJsonObject();
      if (!claims.has("exp")) return Long.MAX_VALUE;
      long exp = claims.get("exp").getAsLong(), iat = claims.has("iat") ? claims.get("iat").getAsLong() : now / 1000;
      return now + Math.max(60, exp - iat - 120) * 1000;
    } catch (RuntimeException unreadable) {
      return Long.MAX_VALUE;
    }
  }

  /** When the current JWT was obtained, for the refresh rate limit. */
  private volatile long signedInAt;

  /** Counted down when a sign-in first succeeds; replaced by a new one when the mod is switched off ({@link #pause}). */
  private volatile java.util.concurrent.CountDownLatch signedInOnce = new java.util.concurrent.CountDownLatch(1);

  /**
   * Waits until a sign-in has succeeded. Real Badlion is signed in before it makes any call, so the other-player lookups
   * and the menu fetch never go out signed out (audit 6 A-L3, audit 7 M5): after a failed or given-up sign-in they stay
   * held until a later one (a retry, or the next account) succeeds. With sign-in turned off
   * ({@code -Dblcosmetics.signIn=false}) there is nothing to wait for and they run signed out: that is the user's choice
   * and a deliberate difference. After a switch-off ({@link #pause}) the wait is for the next sign-in, as at launch.
   */
  public void awaitSignedIn() throws InterruptedException {
    if (ENABLED) signedInOnce.await();
  }

  /** Counted down when the first attempt ends: a JWT, a failure, or no Microsoft account to sign in with. */
  private final java.util.concurrent.CountDownLatch firstAttempt = new java.util.concurrent.CountDownLatch(1);
  /** The current account and its Badlion JWT, once signed in. */
  private volatile BadlionApi.Identity identity;

  /** The current account and its Badlion JWT, or null while not signed in. */
  public BadlionApi.Identity identity() {
    return identity;
  }

  /**
   * Waits up to {@code ms} for this launch's first sign-in attempt and returns its identity, or null (failed, no
   * Microsoft account, timed out, or sign-in off). Badlion's launcher signs in before it asks its version service, and
   * the mod's asset choice waits here for the same reason ({@link BadlionVersions}).
   */
  public BadlionApi.Identity awaitFirstAttempt(long ms) throws InterruptedException {
    if (!ENABLED) return null;
    firstAttempt.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    return identity;
  }

  /** A refresh was already asked for this account's session (reset when the account changes). */
  private volatile boolean refreshUsed;

  /**
   * An account call was rejected as unauthenticated (gRPC status 16, HTTP 401): sign in again once for this account's
   * session, no sooner than 10 minutes after the last sign-in (A5-M2). Real Badlion never signs in again in game (its
   * JWT is the launch's), so a second rejection, or one from the Track stream, doesn't loop through the Mojang join and
   * both exchanges every 10 minutes (audit 6 M1). Any thread.
   */
  public void refreshOnce() {
    if (refreshUsed) return;
    refreshUsed = true;
    refreshAt = Math.min(refreshAt, Math.max(System.currentTimeMillis(), signedInAt + 600_000));
  }

  /** {@code exp - iat} of a JWT in seconds (logged once per sign-in; the token itself never is), or -1. */
  static long lifetime(String jwt) {
    try {
      JsonObject claims = new JsonParser().parse(new String(java.util.Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), StandardCharsets.UTF_8)).getAsJsonObject();
      return claims.get("exp").getAsLong() - claims.get("iat").getAsLong();
    } catch (RuntimeException unreadable) {
      return -1;
    }
  }

  /**
   * The sign-in thread's bookkeeping, kept apart so its decisions can be tested without the network
   * ({@code SignInTest}). One instance, used only by the sign-in thread.
   */
  static final class Poll {
    /** What changed since the last poll. */
    enum Change { NONE, CLEARED, ACCOUNT }

    /** What to do on this poll. */
    enum Step { WAIT, SIGN_IN, REFRESH }

    UUID signedIn, gaveUp, attempting;
    int attempts;
    /** Fast retries used after a lost session join ({@link #joinLost}); reset per account and per success. */
    int joinRetries;
    private UUID last;
    private boolean polled;
    /** {@link Account#generation()} as of the last poll. */
    int generation;

    Poll(int generation) {
      this.generation = generation;
    }

    /**
     * The session's account is {@code id} and the account's generation {@code gen}. A different account than at the last
     * poll ({@code ACCOUNT}), or a {@link Account#clear} since ({@code CLEARED}: the tick saw a switch, perhaps A to B and
     * back to A between two polls), starts over as a restart would: nothing is signed in or given up, so the account
     * now in the session gets one new sign-in (with its own tries). Otherwise nothing changes.
     */
    Change poll(UUID id, int gen) {
      Change c = polled && !java.util.Objects.equals(last, id) ? Change.ACCOUNT : gen != generation ? Change.CLEARED : Change.NONE;
      polled = true;
      last = id;
      generation = gen;
      if (c != Change.NONE) {
        signedIn = null;
        gaveUp = null;
        attempting = null;
        attempts = 0;
        joinRetries = 0;
      }
      return c;
    }

    /** Wait while signed in (unless a refresh is due) or given up; else sign in, counting tries per account. */
    Step next(UUID id, boolean refreshDue) {
      if (id.equals(signedIn)) return refreshDue ? Step.REFRESH : Step.WAIT;
      if (id.equals(gaveUp)) return Step.WAIT;
      if (!id.equals(attempting)) {
        attempting = id;
        attempts = 0;
      }
      return Step.SIGN_IN;
    }

    /** A sign-in failed: true when this account is given up (terminal, or {@link #MAX_ATTEMPTS} tries). */
    boolean failed(UUID id, boolean terminal) {
      boolean giveUp = terminal || ++attempts >= MAX_ATTEMPTS;
      if (giveUp) gaveUp = id;
      return giveUp;
    }

    void succeeded(UUID id) {
      signedIn = id;
      attempts = 0; // A4-M4: each refresh gets its own tries
      joinRetries = 0;
    }

    /**
     * The authenticator's has-joined check failed ("Invalid session (HTTP_ERROR_204)"): a join that doesn't take
     * {@link SessionJoinLock} (OneClient's Poly+) replaced ours. Returns the delay of the next fast retry, which doesn't
     * count as one of the {@link #MAX_ATTEMPTS} tries, or -1 once {@link #JOIN_RETRY_DELAYS} are used up (then it is
     * an ordinary failure).
     */
    long joinLost() {
      return joinRetries < JOIN_RETRY_DELAYS.length ? JOIN_RETRY_DELAYS[joinRetries++] : -1;
    }
  }

  /**
   * Lunar's session-join backoff ({@code util.bc}: 3 s, then 6 s), as the Lunar mod uses it for the same race
   * (SESSION-JOIN-LOCK.md, "Retries"). Neither Lunar's launcher nor Badlion retries a failed authenticator sign-in
   * ({@code getBadlionJWT}, lunar-main.js:116196-116236, throws on any authenticator error).
   */
  static final long[] JOIN_RETRY_DELAYS = {3_000, 6_000};

  /**
   * Runs {@code exchange} (a Mojang join and everything up to the vendor's answer to it) holding the JVM-wide
   * {@link SessionJoinLock} lease, so the other vendor mods' joins can't replace ours before the authenticator checks it.
   * Waits up to {@link SessionJoinLock#WAIT_MS} for another mod's lease, then goes ahead without it.
   */
  static <T> T joinLeased(java.util.concurrent.Callable<T> exchange) throws Exception {
    long asked = System.currentTimeMillis();
    String lease = SessionJoinLock.acquire("badlion");
    long waited = System.currentTimeMillis() - asked;
    if (lease == null) BadlionCosmetics.LOG.warn("Another mod held the session join for {} ms; signing in to Badlion anyway", waited);
    else if (waited >= 100) BadlionCosmetics.LOG.info("Waited {} ms for another mod's session join", waited);
    try {
      return exchange.call();
    } finally {
      SessionJoinLock.release(lease);
    }
  }

  private final Object wakeLock = new Object();
  private boolean woken;

  /** The session's account changed (from the client thread): the sign-in thread looks at once, not after its poll. */
  public void wake() {
    synchronized (wakeLock) {
      woken = true;
      wakeLock.notifyAll();
    }
  }

  /**
   * How long a sign-in waits after an in-game account switch. Poly+'s switcher logs the new account in to Poly+ at once
   * with a Mojang session join, and a join replaces the account's pending one, so whichever check comes second fails.
   * The other vendor mods (Lunar, LabyMod, Dawn) now queue behind {@link SessionJoinLock}, but Poly+ doesn't take it, so
   * this wait still keeps our join out of Poly+'s (and Poly+'s login out of ours) instead of losing a join and retrying
   * ({@link Poll#joinLost}). Poly+'s login takes about a second; Badlion's own restart on a switch takes longer than this.
   */
  private static final long SWITCH_SETTLE_MS = 3_000;

  /** Sleeps up to {@code ms}, or until {@link #wake}. */
  private void idle(long ms) throws InterruptedException {
    synchronized (wakeLock) {
      if (!woken) wakeLock.wait(ms);
      woken = false;
    }
  }

  /** A sign-in that an account switch overtook: its result is dropped, and it counts as no failure. */
  private static final class Overtaken extends Exception {
    Overtaken() {
      super("account switched", null, false, false);
    }
  }

  /**
   * Signs each account in once. A terminal failure ({@link Failure#terminal}: no Badlion account, invalid session,
   * banned, refused) stops at once, a transient one after {@link #MAX_ATTEMPTS} tries; either way nothing more is sent
   * until the account changes (A2-M1). Lunar throws on every one of these and never loops
   * (lunar-main.js:116206-116236, 116249-116308, 85567-85605). An in-game account switch ({@link Poll#poll}) starts
   * over for the new account, as Badlion's restart would; a sign-in it overtakes is dropped ({@link Overtaken}).
   */
  private void run() {
    Poll poll = new Poll(account.generation());
    while (true) {
      UUID id = null;
      String name = "account";
      try {
        blcosmetics.ModSwitch.awaitOn(); // parked while the mod is switched off
        Session session = session();
        id = session == null || session.getProfile() == null ? null : session.getProfile().getId();
        Poll.Change change = poll.poll(id, account.generation());
        if (change != Poll.Change.NONE) { // account switched: forget the old account's identity and list
          if (change == Poll.Change.ACCOUNT) {
            account.clear(); // the tick hasn't seen it yet
            poll.generation = account.generation();
          }
          identity = null;
          refreshUsed = false;
          refreshAt = Long.MAX_VALUE;
          failure = null;
          status = "account changed";
          if (id != null) { // let the switcher's own logins finish first, then look again (a further switch waits again)
            Thread.sleep(SWITCH_SETTLE_MS); // not idle(): a wake() pending from this switch would cut it short
            continue;
          }
        }
        if (id == null || id.version() != 4) {
          status = "waiting for a Microsoft account";
          firstAttempt.countDown();
          idle(5_000);
          continue;
        }
        Poll.Step step = connecting() ? Poll.Step.WAIT : poll.next(id, System.currentTimeMillis() >= refreshAt);
        if (step == Poll.Step.WAIT) {
          idle(5_000);
          continue;
        }
        int generation = poll.generation;
        name = session.getUsername();
        status = "signing in as " + name;
        String jwt = signIn(session, id);
        if (account.generation() != generation) throw new Overtaken(); // the old account's JWT goes nowhere
        refreshAt = refreshTime(jwt);
        signedInAt = System.currentTimeMillis();
        long life = lifetime(jwt);
        BadlionCosmetics.LOG.info("Badlion JWT {}", life < 0 ? "has no expiry: kept for the session" : "lifetime " + life + " s");
        failure = null;
        status = "signed in as " + name;
        identity = new BadlionApi.Identity(id, jwt);
        firstAttempt.countDown(); // before the own list: the asset choice needn't wait for it
        if (step == Poll.Step.REFRESH) account.reidentify(new BadlionApi.Identity(id, jwt));
        else fetchOwnCosmetics(id, jwt, generation);
        poll.succeeded(id);
        signedInOnce.countDown();
      } catch (InterruptedException e) {
        // only pause() interrupts: the sign-in it cut off is dropped, and the loop parks until switched on
      } catch (Overtaken e) {
        if (blcosmetics.ModSwitch.live()) BadlionCosmetics.LOG.info("Badlion sign-in for {} dropped: the account switched while it ran", name);
      } catch (Exception e) {
        if (!blcosmetics.ModSwitch.live()) continue; // cut off by a switch-off (pause): no failure, no retry count
        // Account name only; never the token or the exception's data beyond a short class/message.
        firstAttempt.countDown();
        long fast = e instanceof Failure f && f.joinLost ? poll.joinLost() : -1;
        if (fast >= 0) {
          failure = "sign-in failed: " + brief(e);
          status = "sign-in failed for " + name + " (" + brief(e) + "), retrying";
          BadlionCosmetics.LOG.warn("Badlion sign-in for {} lost the session join to another login; retrying in {} s", name, fast / 1000);
          try {
            idle(fast);
          } catch (InterruptedException ie) {
            // switched off (pause)
          }
          continue;
        }
        boolean giveUp = poll.failed(id, e instanceof Failure f && f.terminal);
        failure = "sign-in failed: " + brief(e);
        status = "sign-in failed for " + name + " (" + brief(e) + ")" + (giveUp ? ", stopped until the account changes" : ", retrying");
        BadlionCosmetics.LOG.warn("Badlion sign-in failed for {}: {}{}", name, brief(e), giveUp ? "; not retrying" : "");
        if (giveUp) {
          // A4-M4: a refresh that gave up leaves an expired JWT; stop using it (the owned list stays for rendering)
          if (id != null && id.equals(poll.signedIn)) {
            account.signOut();
            identity = null;
          }
        }
        else {
          try {
            idle(15_000L << (poll.attempts - 1));
          } catch (InterruptedException ie) {
            // switched off (pause)
          }
        }
      }
    }
  }

  /**
   * True while a server connection is being set up. A session join then would replace the serverId the server is about
   * to check with {@code hasJoined} and fail that login (A2-L4).
   */
  private static boolean connecting() {
    Minecraft mc = Minecraft.getInstance();
    return mc != null && mc.screen instanceof ConnectScreen;
  }

  /** A sign-in failure with a fixed, token-free message; {@code terminal} ones are not retried for this account. */
  static final class Failure extends IOException {
    final boolean terminal;
    /** The websocket upgrade was answered with HTTP 403 (how Lunar's authenticator refuses an outdated launcher). */
    final boolean upgradeRefused;
    /** The authenticator's has-joined check failed: another join replaced ours ({@link Poll#joinLost}). */
    final boolean joinLost;

    Failure(String message, boolean terminal) {
      this(message, terminal, false);
    }

    Failure(String message, boolean terminal, boolean upgradeRefused) {
      this(message, terminal, upgradeRefused, false);
    }

    private Failure(String message, boolean terminal, boolean upgradeRefused, boolean joinLost) {
      super(message);
      this.terminal = terminal;
      this.upgradeRefused = upgradeRefused;
      this.joinLost = joinLost;
    }

    /** The authenticator closed with "Invalid session (HTTP_ERROR_204)" after our join. */
    static Failure joinLost() {
      return new Failure("Invalid session (HTTP_ERROR_204)", false, false, true);
    }
  }

  private static Session session() {
    Minecraft mc = Minecraft.getInstance();
    return mc == null ? null : mc.getSession();
  }

  /**
   * Runs hops 1-2 and returns the Badlion JWT (kept only long enough for hop 3; never logged). If Lunar's authenticator
   * refuses the websocket (HTTP 403, which it answers for a launcher version below its minimum), the presented version
   * is checked against Lunar's release feed again and, when that finds a newer one, the hop is retried once with it.
   */
  private String signIn(Session session, UUID id) throws Exception {
    LauncherVersion.refresh();
    String lunarJwt;
    try {
      lunarJwt = authenticate(session, id);
    } catch (Failure f) {
      String before = LauncherVersion.current();
      if (!f.upgradeRefused || !LauncherVersion.refreshAfterRejection()) throw f;
      BadlionCosmetics.LOG.info("Lunar's authenticator refused launcher {}; retrying once as {}", before, LauncherVersion.current());
      lunarJwt = authenticate(session, id);
    }
    return moonsworth(lunarJwt);
  }

  // ---- hop 1: Lunar authenticator ----

  /**
   * Hop 1 under the session-join lease ({@link #joinLeased}): from before the websocket opens until AuthSuccess
   * arrives or the attempt fails. Hop 2 doesn't join, so it runs after the lease is released.
   */
  private String authenticate(Session session, UUID id) throws Exception {
    // Let OneClient's PolyPlus finish its own sign-in first (SESSION-JOIN-LOCK.md, "Addendum: PolyPlusGate").
    long polyPlus = PolyPlusGate.await(id);
    if (polyPlus >= PolyPlusGate.WAIT_MS) BadlionCosmetics.LOG.warn("PolyPlus was still signing in after {} ms; signing in anyway", polyPlus);
    else if (polyPlus >= 100) BadlionCosmetics.LOG.info("Waited {} ms for PolyPlus to sign in", polyPlus);
    return joinLeased(() -> authenticateLeased(session, id));
  }

  private String authenticateLeased(Session session, UUID id) throws Exception {
    byte[] uuidMsg = concat(fixed64(1, id.getMostSignificantBits()), fixed64(2, id.getLeastSignificantBits()));
    byte[] who = concat(field(1, uuidMsg), field(2, bytes(session.getUsername())));
    byte[] hello = field(1, concat(field(1, who), field(2, bytes(INITIATOR))));
    try (Ws ws = Ws.connect(http, AUTHENTICATOR,
        Map.of("User-Agent", agent(), "Accept", "application/x-protobuf", "X-Initiator", INITIATOR), 15_000)) {
      if (logRequests) BadlionCosmetics.LOG.info("[request] authenticator /launcher-v3 hello as {}", BadlionApi.tag(id));
      ws.sendBinary(hello);
      Map<Integer, byte[]> reply = fields(ws.recv(15_000).binary());
      byte[] challengeBytes = reply.get(1);
      if (challengeBytes == null) throw new IOException("no authentication challenge");
      Map<Integer, byte[]> challenge = fields(challengeBytes);
      byte[] publicKey = challenge.get(1), randomBytes = challenge.get(2);
      if (publicKey == null || randomBytes == null || publicKey.length > 4096 || randomBytes.length > 4096)
        throw new IOException("invalid authentication challenge");
      byte[] secret = new byte[16];
      RANDOM.nextBytes(secret); // crypto.randomBytes(16), lunar-main.js:85905 (A2-L1)
      String serverId = serverId(secret, publicKey);
      try {
        join(session, id, serverId);
      } catch (Exception e) {
        // iO (lunar-main.js:85761-85767, called at :85920-85928): ServerboundWebSocketMessage{encryptionFail(3){reason(1)}}
        // with the error's toString, "<message> (<code>)", then close (A2-L2).
        String reason = e instanceof Failure ? e.getMessage() : "Failed to create Minecraft session (mc-create-session)";
        ws.sendBinary(field(3, field(1, bytes(reason))));
        throw e;
      }
      PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(publicKey));
      Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
      rsa.init(Cipher.ENCRYPT_MODE, key);
      byte[] response = field(2, concat(field(1, rsa.doFinal(secret)), field(2, rsa.doFinal(randomBytes))));
      ws.sendBinary(response);
      Map<Integer, byte[]> success;
      try {
        success = fields(ws.recv(15_000).binary());
      } catch (Ws.Closed closed) {
        // The authenticator closes with "Invalid session (HTTP_ERROR_204)" when its has-joined check misses our join.
        if (closed.reasonHas("HTTP_ERROR_204")) throw Failure.joinLost();
        throw closed;
      }
      byte[] authSuccess = success.get(2);
      if (authSuccess == null) throw new IOException("authenticator did not return a token");
      return successJwt(fields(authSuccess), secret);
    }
  }

  /** Minecraft-style signed-hex SHA-1 of {@code secret || publicKey} (the sessionserver join's serverId). */
  private static String serverId(byte[] secret, byte[] publicKey) throws Exception {
    MessageDigest sha = MessageDigest.getInstance("SHA-1");
    sha.update(secret);
    sha.update(publicKey);
    return new BigInteger(sha.digest()).toString(16);
  }

  /**
   * POST the Mojang session join; expect 204. The access token goes nowhere else. No redirects. Errors map as Lunar's
   * {@code CSe} maps them (lunar-main.js:85567-85605), with its "{@code <message> (<code>)}" text; the account-level ones
   * (and any other 403) are terminal.
   */
  private void join(Session session, UUID id, String serverId) throws Exception {
    JsonObject body = new JsonObject();
    body.addProperty("accessToken", session.getAccessToken());
    body.addProperty("selectedProfile", id.toString().replace("-", ""));
    body.addProperty("serverId", serverId);
    if (logRequests) BadlionCosmetics.LOG.info("[request] sessionserver.mojang.com join as {}", BadlionApi.tag(id));
    HttpResponse<String> r = http.send(
        HttpRequest.newBuilder(MOJANG_JOIN).timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),
        HttpResponse.BodyHandlers.ofString());
    if (r.statusCode() == 204) return;
    String error = null;
    try {
      JsonElement root = new JsonParser().parse(r.body());
      if (root.isJsonObject() && root.getAsJsonObject().get("error") instanceof JsonPrimitive p) error = p.getAsString();
    } catch (RuntimeException notJson) {
      // fall through to the generic failure
    }
    throw switch (error == null ? "" : error) {
      case "InsufficientPrivilegesException" -> new Failure("Account does not have multiplayer access (no-multiplayer-access)", true);
      case "UserBannedException" -> new Failure("Account is banned from multiplayer (banned)", true);
      case "InvalidCredentialsException" -> new Failure("Minecraft session token appears to be invalid (invalid-session)", true);
      default -> new Failure("Failed to create Minecraft session (mc-create-session, HTTP " + r.statusCode() + ")", r.statusCode() == 403);
    };
  }

  /**
   * The authenticator's {@code AuthSuccess.encryptedJwt} (field 2), AES-128-GCM under the shared secret: 12-byte IV, then
   * ciphertext and 16-byte tag ({@code FSe}, lunar-main.js:85751-85759). Lunar reads only this field
   * ({@code VSe}, :85950-85953), so a reply without it fails (A2-L2).
   */
  static String successJwt(Map<Integer, byte[]> success, byte[] secret) throws Exception {
    byte[] sealed = success.get(2);
    if (sealed == null || sealed.length <= 28) throw new IOException("no JWT in the authenticator reply");
    Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
    gcm.init(Cipher.DECRYPT_MODE, new SecretKeySpec(secret, "AES"), new GCMParameterSpec(128, sealed, 0, 12));
    return new String(gcm.doFinal(sealed, 12, sealed.length - 12), StandardCharsets.UTF_8);
  }

  // ---- hop 2: owlmessenger socket.io ----

  /**
   * The launcher's socket is socket.io-client 2.5.0 on engine.io-client 3 ({@code initSocket}, lunar-main.js:116013-116020,
   * websocket transport, no reconnection), so this speaks Engine.IO v3 (A2-M2): after the open packet {@code 0{...}} the
   * server connects the default namespace by itself with {@code 40} (the client never sends one), and the CLIENT pings
   * {@code 2} every {@code pingInterval}, the server answering {@code 3}. The emit waits for {@code 40}, as socket.io
   * buffers emits until connected. Reply frames that don't parse are skipped, so no server text reaches F3 or the log
   * (A2-L5).
   */
  private String moonsworth(String lunarJwt) throws Exception {
    try (Ws ws = Ws.connect(http, OWLMESSENGER, Map.of("User-Agent", agent()), 15_000)) {
      String open = ws.recv(12_000).text();
      if (open == null || !open.startsWith("0")) throw new IOException("bad Badlion socket handshake");
      long pingInterval = 25_000; // engine.io v3's default
      try {
        JsonObject handshake = new JsonParser().parse(open.substring(1)).getAsJsonObject();
        if (handshake.get("pingInterval") instanceof JsonPrimitive p && p.isNumber()) pingInterval = Math.max(1_000, p.getAsLong());
      } catch (RuntimeException unreadable) {
        // keep the default
      }
      String uid = UUID.randomUUID().toString();
      JsonArray emit = new JsonArray();
      emit.add("grpc");
      JsonObject call = new JsonObject();
      call.addProperty("event", "auth-Auth-moonsworthAuth");
      call.addProperty("uid", uid);
      JsonObject payload = new JsonObject();
      payload.addProperty("jwt", lunarJwt);
      payload.addProperty("fill_ip", true);
      call.add("payload", payload);
      emit.add(call);
      boolean sent = false;
      long now = System.currentTimeMillis();
      long deadline = now + 15_000, nextPing = now + pingInterval;
      if (logRequests) BadlionCosmetics.LOG.info("[request] owlmessenger auth-Auth-moonsworthAuth");
      while ((now = System.currentTimeMillis()) < deadline) {
        if (now >= nextPing) {
          ws.sendText("2");
          nextPing = now + pingInterval;
        }
        Ws.Message message = ws.poll((int) Math.max(1, Math.min(deadline, nextPing) - now));
        String msg = message == null ? null : message.text();
        if (msg == null) continue;
        if (msg.startsWith("40") && !sent) {
          ws.sendText("42" + emit);
          sent = true;
        } else if (msg.startsWith("42")) {
          JsonObject result = grpcReply(msg.substring(2), uid);
          if (result == null) continue;
          boolean ok = result.get("success") instanceof JsonPrimitive success && success.isBoolean() && success.getAsBoolean()
              && result.get("jwt") instanceof JsonPrimitive jwt && !jwt.getAsString().isEmpty();
          if (!ok) throw rejected(result);
          return result.get("jwt").getAsString();
        }
      }
      throw new IOException("Badlion token exchange timed out");
    }
  }

  /** The {@code payload} of a {@code ["grpc",{uid,payload}]} event for this {@code uid}, or null for anything else. */
  private static JsonObject grpcReply(String json, String uid) {
    try {
      JsonElement root = new JsonParser().parse(json);
      if (!root.isJsonArray() || root.getAsJsonArray().size() < 2) return null;
      JsonArray arr = root.getAsJsonArray();
      if (!(arr.get(0) instanceof JsonPrimitive event) || !"grpc".equals(event.getAsString())) return null;
      if (!(arr.get(1) instanceof JsonObject reply)) return null;
      if (!(reply.get("uid") instanceof JsonPrimitive id) || !uid.equals(id.getAsString())) return null;
      return reply.get("payload") instanceof JsonObject result ? result : new JsonObject();
    } catch (RuntimeException unreadable) {
      return null;
    }
  }

  /**
   * A MoonsworthAuthResponse error ({@code getBadlionJWT}, lunar-main.js:116249-116308). {@code NO_ACCOUNT} and
   * {@code INVALID_TOKEN_PAYLOAD} won't change on a retry; {@code EXPIRED_TOKEN}, {@code INTERNAL_ERROR} and unknown
   * errors might. Only known error codes are echoed, never other reply text.
   */
  private static Failure rejected(JsonObject result) {
    String error = result.get("error") instanceof JsonPrimitive p ? p.getAsString() : "";
    return switch (error) {
      case "NO_ACCOUNT" -> new Failure("Badlion rejected the sign-in (no linked Badlion account)", true);
      case "INVALID_TOKEN_PAYLOAD" -> new Failure("Badlion rejected the sign-in (INVALID_TOKEN_PAYLOAD)", true);
      case "EXPIRED_TOKEN", "INTERNAL_ERROR" -> new Failure("Badlion rejected the sign-in (" + error + ")", false);
      default -> new Failure("Badlion rejected the sign-in", false);
    };
  }

  // ---- hop 3: your own cosmetics ----

  /**
   * {@code aCY.R} (research/src/net/badlion/a/aCY.java:288-337) through {@link Account#load}. A failure leaves the
   * current list alone (A2-M3) and shows on F3 (A2-L7).
   */
  private void fetchOwnCosmetics(UUID id, String jwt, int generation) throws InterruptedException {
    try {
      account.load(new BadlionApi.Identity(id, jwt), generation);
      List<blcosmetics.account.Cosmetic> owned = account.owned();
      long active = owned.stream().filter(c -> c.active).count() - 1; // not counting the appended BLC icon
      status = status + "; " + (owned.size() - 1) + " owned, " + active + " active";
      BadlionCosmetics.LOG.info("Loaded your Badlion cosmetics: {} owned, {} active", owned.size() - 1, active);
    } catch (InterruptedException e) {
      throw e;
    } catch (Exception e) {
      status = status + "; own cosmetics not loaded (" + brief(e) + ")";
      BadlionCosmetics.LOG.warn("Couldn't load your own Badlion cosmetics: {}", brief(e));
    }
  }

  /**
   * Parses {@code {"cosmetics":[...]}} into the active list the renderer draws, with the BLC nametag icon appended
   * ({@code aCY.java:332}) and grouped by type as the own list is ({@link Equipped#byType}); for the test-only preview
   * file. Both the full key names and the compact {@code o}/{@code h}
   * forms are accepted.
   */
  public static List<Equipped> parseOwn(String json) {
    List<Equipped> out = new ArrayList<>();
    JsonElement root = new JsonParser().parse(json);
    if (root.isJsonObject() && root.getAsJsonObject().has("cosmetics")) {
      for (JsonElement el : root.getAsJsonObject().getAsJsonArray("cosmetics")) {
        if (!el.isJsonObject()) continue;
        JsonObject c = el.getAsJsonObject();
        if (!c.has("active") || !c.get("active").getAsBoolean()) continue;
        CosmeticType type = CosmeticType.parse(str(c, "cosmeticType", "t"));
        if (type == null || !c.has("cosmeticId")) continue;
        out.add(new Equipped(c.get("cosmeticId").getAsInt(), type, obj(c, "cosmeticData", "o"), obj(c, "globalData", "h")));
      }
    }
    out.add(new Equipped(1, CosmeticType.BLC_NAMETAG_ICON, new JsonObject(), null)); // aCY.java:332
    return Equipped.byType(out);
  }

  private static String str(JsonObject o, String a, String b) {
    JsonElement e = o.has(a) ? o.get(a) : o.get(b);
    return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
  }

  private static JsonObject obj(JsonObject o, String a, String b) {
    JsonElement e = o.has(a) ? o.get(a) : o.get(b);
    return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
  }

  static String brief(Throwable e) {
    String m = e.getMessage();
    String s = m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    s = s.replaceAll("\\s+", " ").trim();
    return s.length() > 100 ? s.substring(0, 97) + "..." : s;
  }

  // ---- minimal protobuf ----

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  /** A length-delimited field (wire type 2). */
  private static byte[] field(int number, byte[] value) {
    byte[] key = varint((number << 3) | 2);
    byte[] len = varint(value.length);
    byte[] out = new byte[key.length + len.length + value.length];
    System.arraycopy(key, 0, out, 0, key.length);
    System.arraycopy(len, 0, out, key.length, len.length);
    System.arraycopy(value, 0, out, key.length + len.length, value.length);
    return out;
  }

  /** A fixed64 field (wire type 1), little-endian, as the Uuid high64/low64 are encoded. */
  private static byte[] fixed64(int number, long value) {
    ByteBuffer b = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN);
    b.put((byte) ((number << 3) | 1));
    b.putLong(value);
    return b.array();
  }

  private static byte[] varint(int value) {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    while ((value & ~0x7F) != 0) {
      out.write((value & 0x7F) | 0x80);
      value >>>= 7;
    }
    out.write(value);
    return out.toByteArray();
  }

  private static byte[] concat(byte[] a, byte[] b) {
    byte[] out = new byte[a.length + b.length];
    System.arraycopy(a, 0, out, 0, a.length);
    System.arraycopy(b, 0, out, a.length, b.length);
    return out;
  }

  /** Parses a flat protobuf message into field number -> bytes, for the length-delimited and fixed64 fields used here. */
  static Map<Integer, byte[]> fields(byte[] data) throws IOException {
    if (data == null) throw new IOException("empty message");
    Map<Integer, byte[]> out = new java.util.HashMap<>();
    int offset = 0;
    while (offset < data.length) {
      int[] key = readVarint(data, offset);
      offset = key[1];
      int field = key[0] >>> 3, wire = key[0] & 7;
      switch (wire) {
        case 0 -> offset = readVarint(data, offset)[1];
        case 1 -> {
          out.put(field, java.util.Arrays.copyOfRange(data, offset, offset + 8));
          offset += 8;
        }
        case 2 -> {
          int[] len = readVarint(data, offset);
          offset = len[1];
          if (len[0] < 0 || offset + len[0] > data.length) throw new IOException("truncated field");
          out.put(field, java.util.Arrays.copyOfRange(data, offset, offset + len[0]));
          offset += len[0];
        }
        case 5 -> offset += 4;
        default -> throw new IOException("unsupported wire type " + wire);
      }
    }
    return out;
  }

  private static int[] readVarint(byte[] data, int offset) throws IOException {
    int value = 0;
    for (int shift = 0; shift < 35; shift += 7) {
      if (offset >= data.length) throw new IOException("truncated varint");
      int b = data[offset++] & 0xFF;
      value |= (b & 0x7F) << shift;
      if ((b & 0x80) == 0) return new int[] {value, offset};
    }
    throw new IOException("varint too long");
  }
}
