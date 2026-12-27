package blcosmetics.account;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A Mini Me's picked skin, {@code adn_0.a(uuid, name, ...)} (research/src/net/badlion/a/adn_0.java:78-107) with Badlion's
 * profile lookups {@code aap_0.ls}/{@code lr} (aap_0.java:69-71, 128-236): a username to its UUID
 * ({@code api.mojang.com/users/profiles/minecraft/<name>}), the UUID to its profile and textures
 * ({@code sessionserver.mojang.com/session/minecraft/profile/<uuid>?unsigned=false}), giving the {@code petSkin} object
 * Badlion stores in {@code petData} ({@code ado_0}: uuid, name, variant classic/slim, the texture URL's last segment).
 * Public Mojang endpoints, Badlion's own User-Agent; nothing account-bound is sent.
 */
public final class PetSkins {
  private PetSkins() {}

  /** {@code "BadlionClient " + Wrapper.getBlcVersion()} (Wrapper.java:1044). */
  private static final String AGENT = "BadlionClient v4.4.4-f8775e4-PRODUCTION4";
  private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NEVER).build();

  /** The {@code ado_0} JSON for {@code name} (or {@code uuid} when known), off the render thread; fails with a short message. */
  public static CompletableFuture<JsonObject> resolve(UUID uuid, String name) {
    return CompletableFuture.supplyAsync(() -> {
      try {
        String id = uuid != null ? uuid.toString().replace("-", "") : uuidOf(name);
        if (id == null) throw new IOException("no such player");
        return profile(id);
      } catch (IOException | InterruptedException e) {
        throw new java.util.concurrent.CompletionException(e);
      }
    });
  }

  /** {@code aap_0.ls}: the undashed UUID, or null. */
  private static String uuidOf(String name) throws IOException, InterruptedException {
    HttpResponse<String> r = get("https://api.mojang.com/users/profiles/minecraft/" + name);
    if (r.statusCode() != 200) return null;
    return JsonParser.parseString(r.body()).getAsJsonObject().get("id").getAsString().replace("-", "");
  }

  /** {@code aap_0.lr}: the profile's name, skin hash and model. */
  private static JsonObject profile(String id) throws IOException, InterruptedException {
    HttpResponse<String> r = get("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false");
    if (r.statusCode() != 200) throw new IOException("profile request " + r.statusCode());
    JsonObject p = JsonParser.parseString(r.body()).getAsJsonObject();
    String value = null;
    for (JsonElement e : p.getAsJsonArray("properties"))
      if ("textures".equals(e.getAsJsonObject().get("name").getAsString())) value = e.getAsJsonObject().get("value").getAsString();
    if (value == null) throw new IOException("no skin");
    JsonObject skin = JsonParser.parseString(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)).getAsJsonObject()
        .getAsJsonObject("textures").getAsJsonObject("SKIN");
    String url = skin.get("url").getAsString();
    boolean slim = skin.get("metadata") instanceof JsonObject m && m.get("model") != null && "slim".equals(m.get("model").getAsString());
    JsonObject out = new JsonObject();
    out.addProperty("uuid", new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16), Long.parseUnsignedLong(id.substring(16), 16)).toString());
    out.addProperty("name", p.get("name").getAsString());
    out.addProperty("variant", slim ? "slim" : "classic");
    out.addProperty("imageUrlHash", url.lastIndexOf('/') == -1 ? url : url.substring(url.lastIndexOf('/') + 1));
    return out;
  }

  private static HttpResponse<String> get(String url) throws IOException, InterruptedException {
    if (!blcosmetics.ModSwitch.live()) throw new blcosmetics.ModSwitch.Off();
    return HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).header("User-Agent", AGENT).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
