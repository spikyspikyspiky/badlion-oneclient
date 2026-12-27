package blcosmetics.net;

import blcosmetics.BadlionCosmetics;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * The account-bound Badlion calls the game makes through {@code Wrapper} natives (research/src/net/badlion/client/Wrapper.java:
 * 856-970), made here the way the native module makes them. Every {@code cosmetics.CosmeticsService} method that takes a
 * {@code CosmeticsByteMessage} (including the {@code *Plain} ones: "Plain" is the reply, which comes back as plain JSON)
 * carries Badlion's own request JSON with the account's {@code uuid} and Badlion {@code jwt} merged in, PKCS#7-padded,
 * AES-256-ECB encrypted and base64 encoded, as protobuf field 1. A plaintext body gets no reply at all, which is why
 * the stage-2 {@code AvailableCosmeticsPlain} call timed out. The cipher parameters are the ones the native library's
 * protocol constructor builds ({@code aes}/{@code ecb}/256/base64, 01-research-backend §1c; the same wrapper the earlier
 * PlayCosmetic and PlayerTracker work used).
 *
 * <p>The store catalog ({@code getStoreItems}) is {@code store.Products/GetClient} with {@code {uuid, store_id:[1]}},
 * plain protobuf, no JWT.
 *
 * <p>Never logs bodies, JWTs or the key. With {@code -Dblcosmetics.logRequests=true} each call logs one
 * {@code [request]} line with the method name only.
 */
public final class BadlionApi {
  private static final String HOST = "https://launchermessenger.badlion.net/";
  /** The native library's protocol key (hex), as its constructor assembles it; see the class comment. */
  private static final String KEY = "98083EAE6E5242306536EC1CD400B1B24C49B4D7FA5EBC7DA5D3D798842EDEF0";

  private final boolean logRequests;
  /**
   * {@code -Dblcosmetics.logBodies=true}: also log Badlion's request JSON (before the identity is merged in, so never a
   * uuid or JWT) and the reply, for comparing with Badlion's own calls. Off by default.
   */
  private static final boolean LOG_BODIES = Boolean.getBoolean("blcosmetics.logBodies");

  public BadlionApi(boolean logRequests) {
    this.logRequests = logRequests;
  }

  /**
   * The master switch for every gRPC call (the shared {@code launchermessenger} connection: the unary calls and the
   * Track stream): off closes the connection and refuses calls until on ({@link blcosmetics.ModSwitch}).
   */
  public static void setOn(boolean on) {
    H2Channel.BADLION.setOn(on);
  }

  /** The signed-in identity merged into every encrypted request. */
  public record Identity(UUID uuid, String jwt) {}

  /** {@code getAvailableCosmetics("{}")}, {@code aCY.java:295}: the account's owned cosmetics, plain JSON. */
  public String availableCosmetics(Identity id) throws IOException, InterruptedException {
    return call("cosmetics.CosmeticsService/AvailableCosmeticsPlain", id, new JsonObject());
  }

  /** {@code enableCosmetic(request.d)} = {@code {cosmeticId, type}}, aCY.java:493-495. */
  public String enableCosmetic(Identity id, int cosmeticId, String type) throws IOException, InterruptedException {
    JsonObject d = new JsonObject();
    d.addProperty("cosmeticId", cosmeticId);
    d.addProperty("type", type);
    return call("cosmetics.CosmeticsService/EnableCosmeticPlain", id, d);
  }

  /** {@code disableCosmetic(request.b)} = {@code {cosmeticType}}, aCY.java:438-440. */
  public String disableCosmetic(Identity id, String type) throws IOException, InterruptedException {
    JsonObject b = new JsonObject();
    b.addProperty("cosmeticType", type);
    return call("cosmetics.CosmeticsService/DisableCosmeticPlain", id, b);
  }

  /** {@code updateCosmetic(request.g)} = {@code {cosmetic, type, delete, extra_data}}, aCY.java:655-658. */
  public String updateCosmetic(Identity id, int cosmetic, String type, boolean delete, JsonObject extraData)
      throws IOException, InterruptedException {
    JsonObject g = new JsonObject();
    g.addProperty("cosmetic", cosmetic);
    g.addProperty("type", type);
    g.addProperty("delete", delete);
    if (extraData != null) g.add("extra_data", extraData); // Gson (db_2.iR) leaves null fields out
    return call("cosmetics.CosmeticsService/UpdateCosmeticDataPlain", id, g);
  }

  /** {@code playCosmetic(request.e)}, aCY.java:1447-1452. */
  public String playCosmetic(Identity id, String type, int cosmeticId, JsonObject extraData) throws IOException, InterruptedException {
    return call("cosmetics.CosmeticsService/PlayCosmetic", id, playRequest(type, cosmeticId, extraData));
  }

  /**
   * {@code db_2.iR.toJson(new request.e(type, id, extraData))}: {@code {cosmeticType, cosmeticId, extraData}}, a null
   * {@code extraData} left out. badlionDiff's Sprays compares this text with Badlion's own Gson's for every placement.
   */
  public static JsonObject playRequest(String type, int cosmeticId, JsonObject extraData) {
    JsonObject e = new JsonObject();
    e.addProperty("cosmeticType", type);
    e.addProperty("cosmeticId", cosmeticId);
    if (extraData != null) e.add("extraData", extraData);
    return e;
  }

  /** {@code getStoreItems()}: {@code store.Products/GetClient} with {@code {uuid, store_id:[1]}}; reply field 1 is JSON. */
  public String storeItems(UUID uuid) throws IOException, InterruptedException {
    ByteArrayOutputStream proto = new ByteArrayOutputStream();
    byte[] u = uuid.toString().getBytes(StandardCharsets.UTF_8);
    proto.write(0x0A);
    Grpc.writeVarint(proto, u.length);
    proto.writeBytes(u);
    proto.write(0x10); // store_id = 1 (field 2, varint)
    proto.write(1);
    if (logRequests) BadlionCosmetics.LOG.info("[request] GetClient as {}", tag(uuid));
    return post("store.Products/GetClient", proto.toByteArray());
  }

  /**
   * {@code getMenu()} (the native {@code GRPCMenu::FetchMenu}, libbadlion_electron.dylib 0xe15ec): an empty
   * {@code FetchMenuOptionsRequest} to {@code menuservice.MenuService/FetchMenuOptions}; the reply's field 1 is the menu
   * JSON (the panels {@code yk_2} reads). No account data is sent.
   */
  public String menu() throws IOException, InterruptedException {
    return post("menuservice.MenuService/FetchMenuOptions", new byte[0]);
  }

  /**
   * {@code versionservice.MinecraftPatcherService/GetMinecraftClientVersions}, as Badlion's native launcher module sends
   * it when it loads (captured 2026-11-29): {@code {version: 2, message: seal("{}")}}, no account data. Returns the
   * reply's field 1, still sealed with the version service's reply key ({@link BadlionVersions#unseal}).
   */
  public String minecraftClientVersions() throws IOException, InterruptedException {
    byte[] sealed = seal("{}");
    ByteArrayOutputStream proto = new ByteArrayOutputStream(sealed.length + 8);
    proto.write(0x08); // version = 2 (field 1, varint)
    proto.write(2);
    proto.write(0x12); // message (field 2, bytes)
    Grpc.writeVarint(proto, sealed.length);
    proto.writeBytes(sealed);
    return post("versionservice.MinecraftPatcherService/GetMinecraftClientVersions", proto.toByteArray());
  }

  /**
   * One encrypted unary call: Badlion's request JSON with {@code uuid} and {@code jwt} merged in, encrypted
   * ({@link #seal}), framed as {@code CosmeticsByteMessage}. Returns the reply's JSON.
   */
  public String call(String method, Identity id, JsonObject request) throws IOException, InterruptedException {
    if (LOG_BODIES) BadlionCosmetics.LOG.info("[request]   arg {}", request);
    JsonObject body = request.deepCopy();
    body.addProperty("uuid", id.uuid().toString());
    body.addProperty("jwt", id.jwt());
    if (LOG_BODIES) { // what is sealed, with the JWT redacted (audit 7 M4)
      JsonObject shown = body.deepCopy();
      shown.addProperty("jwt", "<redacted " + id.jwt().length() + " chars>");
      BadlionCosmetics.LOG.info("[request]   sealed {} chars: {}", body.toString().length(), shown);
    }
    byte[] sealed = seal(body.toString());
    ByteArrayOutputStream proto = new ByteArrayOutputStream(sealed.length + 6);
    proto.write(0x0A);
    Grpc.writeVarint(proto, sealed.length);
    proto.writeBytes(sealed);
    if (logRequests) BadlionCosmetics.LOG.info("[request] {} as {}", method.substring(method.indexOf('/') + 1), tag(id.uuid()));
    String reply = post(method, proto.toByteArray());
    if (LOG_BODIES) BadlionCosmetics.LOG.info("[request]   ret {}", reply.length() > 200 ? reply.length() + " chars" : reply);
    return reply;
  }

  /** A UUID's first 8 hex digits: which account a request went out as, in the request log. */
  public static String tag(java.util.UUID uuid) {
    return uuid.toString().substring(0, 8);
  }

  /** The headers every call carries besides the channel's own (content-type, te). */
  static final List<Hpack.Field> HEADERS = List.of(new Hpack.Field("user-agent", CosmeticLookup.GRPC_USER_AGENT),
      new Hpack.Field("grpc-accept-encoding", CosmeticLookup.GRPC_ACCEPT_ENCODING));

  /** One unary call on the shared channel ({@link H2Channel#BADLION}); returns the reply's JSON (field 1). */
  private String post(String method, byte[] proto) throws IOException, InterruptedException {
    if (logRequests) BadlionCosmetics.LOG.info("[request] gRPC {}", method.substring(method.indexOf('/') + 1));
    H2Channel.Response response = H2Channel.BADLION.unary("/" + method, HEADERS, proto, 15_000);
    if (response.httpStatus() != 200) throw new IOException("HTTP " + response.httpStatus());
    if (response.grpcStatus() != null && response.grpcStatus() != 0) throw new IOException("gRPC status " + response.grpcStatus());
    if (response.message() == null) throw new IOException("Empty gRPC response");
    return Grpc.json(response.message());
  }

  /** PKCS#7, AES-256-ECB, base64: the native wrapper's request encoding. */
  static byte[] seal(String json) throws IOException {
    try {
      Cipher aes = Cipher.getInstance("AES/ECB/PKCS5Padding"); // PKCS5 in the JDK is PKCS#7 for 16-byte blocks
      aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(hex(KEY), "AES"));
      return Base64.getEncoder().encode(aes.doFinal(json.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException e) {
      throw new IOException("request encryption failed", e);
    }
  }

  private static byte[] hex(String s) {
    byte[] out = new byte[s.length() / 2];
    for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return out;
  }

  /** A {@code response.f} reply ({@code {success, error}}): true only for {@code success: true}. */
  public static boolean success(String reply) {
    try {
      JsonElement root = new JsonParser().parse(reply);
      return root.isJsonObject() && root.getAsJsonObject().get("success") instanceof com.google.gson.JsonPrimitive p
          && p.isBoolean() && p.getAsBoolean();
    } catch (RuntimeException unreadable) {
      return false;
    }
  }
}
