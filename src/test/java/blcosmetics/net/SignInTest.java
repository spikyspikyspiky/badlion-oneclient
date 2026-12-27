package blcosmetics.net;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sign-in message encode/decode against local fixtures — no real tokens or network. Checks the authenticator's
 * encryptedJwt AES-128-GCM decode ({@link SignIn#successJwt}), the flat-protobuf parse ({@link SignIn#fields}), and
 * the own-cosmetics reply parse ({@link SignIn#parseOwn}). The "JWT" and secret here are made up for the test.
 */
public final class SignInTest {
  public static void main(String[] args) throws Exception {
    encryptedJwtRoundTrip();
    protobufFields();
    ownCosmeticsParse();
    requestSeal();
    accountSwitchPolls();
    joinLease();
    joinLostRetries();
    System.out.println("SignInTest ok");
  }

  /** Field 2 encryptedJwt: AES-128-GCM under the 16-byte secret, IV = first 12 bytes, tag = last 16. */
  private static void encryptedJwtRoundTrip() throws Exception {
    byte[] secret = new byte[16];
    for (int i = 0; i < 16; i++) secret[i] = (byte) (i * 7 + 1);
    byte[] iv = new byte[12];
    for (int i = 0; i < 12; i++) iv[i] = (byte) (i + 3);
    String fakeJwt = "header.payload.signature"; // not a real token
    Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
    gcm.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(secret, "AES"), new GCMParameterSpec(128, iv));
    byte[] ct = gcm.doFinal(fakeJwt.getBytes(StandardCharsets.UTF_8));
    byte[] sealed = new byte[12 + ct.length];
    System.arraycopy(iv, 0, sealed, 0, 12);
    System.arraycopy(ct, 0, sealed, 12, ct.length);
    String out = SignIn.successJwt(Map.of(2, sealed), secret);
    check(out.equals(fakeJwt), "encryptedJwt AES-GCM decode");
  }

  /** The flat protobuf parser handles length-delimited (wire 2) and fixed64 (wire 1) fields. */
  private static void protobufFields() throws Exception {
    // field 1 (wire 2) = "hi"; field 2 (wire 1, fixed64) = little-endian 0x0102030405060708
    byte[] msg = {0x0A, 0x02, 'h', 'i', 0x11, 8, 7, 6, 5, 4, 3, 2, 1};
    Map<Integer, byte[]> f = SignIn.fields(msg);
    check(new String(f.get(1), StandardCharsets.UTF_8).equals("hi"), "field 1 string");
    check(f.get(2).length == 8 && f.get(2)[0] == 8 && f.get(2)[7] == 1, "field 2 fixed64 LE");
  }

  /** AvailableCosmeticsPlain reply: only active cosmetics kept; a BLC icon appended (aCY.java:332). */
  private static void ownCosmeticsParse() {
    String json = "{\"cosmetics\":["
        + "{\"cosmeticId\":147,\"cosmeticType\":\"CAPE\",\"cosmeticData\":{},\"active\":true},"
        + "{\"cosmeticId\":2,\"cosmeticType\":\"HAT\",\"cosmeticData\":{},\"active\":false},"
        + "{\"cosmeticId\":6,\"cosmeticType\":\"WINGS\",\"cosmeticData\":{},\"globalData\":{},\"active\":true}"
        + "]}";
    List<Equipped> own = SignIn.parseOwn(json);
    long capes = own.stream().filter(e -> e.type == CosmeticType.CAPE && e.id == 147).count();
    long hats = own.stream().filter(e -> e.type == CosmeticType.HAT).count();
    long wings = own.stream().filter(e -> e.type == CosmeticType.WINGS && e.id == 6).count();
    long icons = own.stream().filter(e -> e.type == CosmeticType.BLC_NAMETAG_ICON && e.id == 1).count();
    check(capes == 1, "active cape kept");
    check(hats == 0, "inactive hat dropped");
    check(wings == 1, "active wings kept");
    check(icons == 1, "BLC icon appended");
  }

  /**
   * The encrypted request body: Badlion's JSON plus uuid/jwt, PKCS#7 + AES-256-ECB + base64 ({@link BadlionApi#seal}).
   * Decrypting with the same parameters gives the JSON back, and the output is whole AES blocks.
   */
  private static void requestSeal() throws Exception {
    String json = "{\"cosmeticId\":1438,\"type\":\"CAPE\",\"uuid\":\"u\",\"jwt\":\"j\"}";
    byte[] sealed = java.util.Base64.getDecoder().decode(BadlionApi.seal(json));
    check(sealed.length % 16 == 0 && sealed.length > json.length(), "sealed body is padded AES blocks");
    java.lang.reflect.Field key = BadlionApi.class.getDeclaredField("KEY");
    key.setAccessible(true);
    String hex = (String) key.get(null);
    byte[] k = new byte[32];
    for (int i = 0; i < 32; i++) k[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
    Cipher aes = Cipher.getInstance("AES/ECB/PKCS5Padding");
    aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k, "AES"));
    check(json.equals(new String(aes.doFinal(sealed), StandardCharsets.UTF_8)), "seal round-trips");
  }

  /**
   * Stage 12: the sign-in thread's decisions across in-game account switches ({@link SignIn.Poll}). A with a Badlion
   * account, B without one (terminal NO_ACCOUNT).
   */
  private static void accountSwitchPolls() {
    UUID a = UUID.fromString("00000000-0000-4000-8000-00000000000a"), b = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    SignIn.Poll p = new SignIn.Poll(0);
    check(p.poll(a, 0) == SignIn.Poll.Change.NONE && p.next(a, false) == SignIn.Poll.Step.SIGN_IN, "first poll signs A in");
    p.succeeded(a);
    check(p.poll(a, 0) == SignIn.Poll.Change.NONE && p.next(a, false) == SignIn.Poll.Step.WAIT, "signed in: wait");

    // A -> B -> A between two polls: the session shows A again, but the tick cleared the account twice
    check(p.poll(a, 2) == SignIn.Poll.Change.CLEARED, "a clear between polls is a switch");
    check(p.next(a, false) == SignIn.Poll.Step.SIGN_IN, "A signs in again after A -> B -> A (its list was cleared)");
    p.succeeded(a);

    // A -> B seen by the poll: B is tried once, then given up with no retry loop
    check(p.poll(b, 2) == SignIn.Poll.Change.ACCOUNT, "a different account is a switch");
    check(p.next(b, false) == SignIn.Poll.Step.SIGN_IN, "B is tried");
    check(p.failed(b, true), "NO_ACCOUNT gives B up");
    for (int i = 0; i < 5; i++)
      check(p.poll(b, 2) == SignIn.Poll.Change.NONE && p.next(b, false) == SignIn.Poll.Step.WAIT, "B isn't retried");

    // back to A: signs in again; to B again: one more try (a restart would try once)
    check(p.poll(a, 3) == SignIn.Poll.Change.ACCOUNT && p.next(a, false) == SignIn.Poll.Step.SIGN_IN, "back to A signs in");
    p.succeeded(a);
    check(p.next(a, true) == SignIn.Poll.Step.REFRESH, "a due refresh is a refresh, not a new sign-in");
    check(p.poll(b, 4) == SignIn.Poll.Change.ACCOUNT && p.next(b, false) == SignIn.Poll.Step.SIGN_IN, "B again: one try");

    // transient failures: three tries, then given up
    SignIn.Poll t = new SignIn.Poll(0);
    t.poll(a, 0);
    t.next(a, false);
    check(!t.failed(a, false) && !t.failed(a, false) && t.failed(a, false), "three transient failures give up");
    check(t.next(a, false) == SignIn.Poll.Step.WAIT, "given up: wait");
  }

  /**
   * {@link SignIn#joinLeased}: the {@link SessionJoinLock} lease is ours before the exchange starts (so before the
   * Mojang join), another mod's acquire waits until the exchange's result, and the lease is released after a result, a
   * {@link SignIn.Failure} and an unexpected exception.
   */
  private static void joinLease() throws Exception {
    String result = SignIn.joinLeased(() -> {
      check(String.valueOf(System.getProperty(SessionJoinLock.KEY)).startsWith("badlion@"), "lease taken before the join");
      java.util.concurrent.CompletableFuture<String> other = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
        try {
          return SessionJoinLock.acquire("lunar");
        } catch (InterruptedException e) {
          throw new IllegalStateException(e);
        }
      });
      Thread.sleep(300); // the join and the authenticator's check
      check(!other.isDone(), "another mod's join waits while ours awaits its result");
      return "jwt";
    });
    check("jwt".equals(result), "the exchange's result is returned");
    check(System.getProperty(SessionJoinLock.KEY) == null || !System.getProperty(SessionJoinLock.KEY).startsWith("badlion@"),
        "released on success");
    long until = System.currentTimeMillis() + 2_000; // the waiting "lunar" acquire takes it once ours is released
    while (System.getProperty(SessionJoinLock.KEY) == null && System.currentTimeMillis() < until) Thread.sleep(10);
    String lunar = System.getProperty(SessionJoinLock.KEY);
    check(lunar != null && lunar.startsWith("lunar@"), "the waiting mod gets the lease after our result");
    SessionJoinLock.release(lunar);

    for (Exception thrown : new Exception[] {SignIn.Failure.joinLost(), new IllegalStateException("boom")}) {
      try {
        SignIn.joinLeased(() -> {
          check(System.getProperty(SessionJoinLock.KEY) != null, "lease held during a failing exchange");
          throw thrown;
        });
        check(false, "the exchange's exception propagates");
      } catch (Exception e) {
        check(e == thrown, "the exchange's own exception propagates");
      }
      check(System.getProperty(SessionJoinLock.KEY) == null, "released after " + thrown.getClass().getSimpleName());
    }
  }

  /**
   * A lost session join retries after 3 s, then 6 s (Lunar's util.bc), without using one of the account's tries; then it
   * is an ordinary failure. A new account or a success gets the fast retries again.
   */
  private static void joinLostRetries() {
    UUID a = UUID.fromString("00000000-0000-4000-8000-00000000000a"), b = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    SignIn.Poll p = new SignIn.Poll(0);
    p.poll(a, 0);
    p.next(a, false);
    check(p.joinLost() == 3_000 && p.joinLost() == 6_000 && p.joinLost() == -1, "fast retries 3 s, 6 s, then none");
    check(p.attempts == 0 && p.next(a, false) == SignIn.Poll.Step.SIGN_IN, "fast retries don't use a try");
    p.succeeded(a);
    check(p.joinLost() == 3_000, "a success resets the fast retries");
    p.joinLost();
    p.poll(b, 0);
    check(p.joinLost() == 3_000, "a new account gets the fast retries again");
  }

  private static void check(boolean condition, String what) {
    if (!condition) throw new AssertionError("SignInTest failed: " + what);
  }
}
