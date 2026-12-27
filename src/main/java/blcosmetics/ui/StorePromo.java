package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.net.BadlionApi;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import javax.imageio.ImageIO;

/**
 * The Featured tab's promo image, as Badlion loads it: {@code yk_2.yZ()} asks for the menu panels once at startup
 * ({@code Wrapper.getMenu} -> {@code menuservice.MenuService/FetchMenuOptions}, an empty request; yl.zb), and
 * {@code yk_2.za()} is the first {@code mainImagePanels} entry ({@code ye_2}). Opening the Featured tab creates its
 * texture from {@code imageUrl} ({@code ye_2.aB(true)}, a download of the image) and closing the menu frees it
 * ({@code ye_2.yN()}); the image button draws it fitted with its aspect kept ({@code AC.b(ae_0.a.BOTH)}).
 */
public final class StorePromo {
  private StorePromo() {}

  private static volatile String imageUrl;
  private static volatile BufferedImage pending;
  private static UiTextures.Tex texture;
  private static volatile boolean loading;
  /** Bumped by {@link #close}: a download started before it is dropped when it finishes (audit 17 A5-L9). */
  private static volatile int generation;
  private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NORMAL).build();

  /** {@code yk_2.yZ()} on a worker: reads the panels; an error reply leaves no promo (yl.zb). */
  public static void fetch(BadlionApi api) {
    Thread t = new Thread(() -> {
      try {
        blcosmetics.BadlionCosmetics.SIGN_IN.awaitSignedIn(); // only once signed in, as in Badlion (audit 6 A-L3, audit 7 M5)
        String json = api.menu();
        if (json.contains("error")) return;
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root.get("mainImagePanels") instanceof JsonArray panels) {
          for (JsonElement e : panels) {
            if (e instanceof JsonObject panel && panel.get("imageUrl") != null && !panel.get("imageUrl").isJsonNull()) {
              String url = panel.get("imageUrl").getAsString();
              if (url.startsWith("https://")) imageUrl = url; // the server's URL: https only (redirects never drop to http)
              return;
            }
          }
        }
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Badlion menu panels unavailable: {}", e.getClass().getSimpleName());
      }
    }, "Badlion Menu Panels");
    t.setDaemon(true);
    t.start();
  }

  /** {@code ye_2.aB(true)}: start loading the texture when it isn't there. Render thread. */
  static void open() {
    String url = imageUrl;
    if (texture != null || loading || url == null || !blcosmetics.ModSwitch.on) return;
    loading = true;
    int started = generation;
    Thread t = new Thread(() -> {
      BufferedImage img = null;
      try {
        HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() == 200) img = ImageIO.read(new ByteArrayInputStream(r.body()));
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Badlion promo image failed: {}", e.getClass().getSimpleName());
      } finally {
        synchronized (StorePromo.class) {
          if (started == generation) { // still the menu that asked for it
            pending = img;
            loading = false;
          }
        }
      }
    }, "Badlion Promo Image");
    t.setDaemon(true);
    t.start();
  }

  /** {@code ye_2.yN()}: frees the texture. Render thread. */
  static void close() {
    synchronized (StorePromo.class) {
      generation++;
      loading = false;
      pending = null;
    }
    if (texture != null) texture.delete();
    texture = null;
  }

  /** The image fitted inside the box, centred, its aspect kept. Render thread. */
  static void draw(float x, float y, float w, float h) {
    BufferedImage img = pending;
    if (img != null && texture == null) {
      texture = UiTextures.upload(img);
      pending = null;
    }
    UiTextures.Tex t = texture;
    if (t == null || w <= 0 || h <= 0) return;
    float fw = h * t.width / t.height, fh = h;
    if (fw > w) {
      fw = w;
      fh = w * t.height / t.width;
    }
    t.bind();
    net.minecraft.client.render.platform.GlStateManager.blendFunc(770, 771);
    Gui.color(Widgets.WHITE);
    Gui.quad((int) (x + (w - fw) / 2), (int) (y + (h - fh) / 2), fw, fh, 0, 0, 1, 1);
  }
}
