package blcosmetics.account;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.net.BadlionApi;
import blcosmetics.ui.Toasts;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Your Badlion cosmetics: the owned list ({@code aCY.csP}), the store catalog ({@code aCY.bsj}) and the calls that change
 * them, ported from {@code aCY} (research/src/net/badlion/a/aCY.java:288-680). Like Badlion's, every call runs on one
 * "Cosmetic Thread", one request per user action. The list is kept apart from the other-player lookup cache and lasts the
 * session (A2-H1).
 */
public final class Account {
  private final BadlionApi api;
  private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Cosmetic Thread 0");
    t.setDaemon(true);
    return t;
  });

  private volatile BadlionApi.Identity identity;
  /** Whose lists these are; outlives {@link #identity} when a JWT refresh gives up (A4-M4). */
  private volatile UUID account;
  private volatile List<Cosmetic> owned;
  private volatile List<Cosmetic> store;
  private volatile List<Equipped> equipped;
  /** Bumped on every change to the owned list, so the menu and renderer can tell (Badlion's {@code csP.ht(true)}). */
  private volatile int version;
  /** Bumped by {@link #clear}: a {@link #load} that started before an account switch doesn't install its result. */
  private int generation;

  public Account(BadlionApi api) {
    this.api = api;
  }

  public BadlionApi.Identity identity() {
    return identity;
  }

  /** Your owned cosmetics for {@code account}, or null when not loaded or for another account. */
  public List<Cosmetic> owned(UUID account) {
    return account != null && account.equals(this.account) ? owned : null;
  }

  public List<Cosmetic> owned() {
    return owned;
  }

  public List<Cosmetic> store() {
    return store;
  }

  public int version() {
    return version;
  }

  /** Your active cosmetics as the renderer reads them ({@code bse()}, aCY.java:1117-1122), or null. */
  public List<Equipped> equipped(UUID account) {
    return account != null && account.equals(this.account) ? equipped : null;
  }

  /** A fresh JWT for the same account (sign-in refresh); the lists stay. */
  public void reidentify(BadlionApi.Identity id) {
    if (id.uuid().equals(account)) identity = id;
  }

  /**
   * The JWT expired and the refresh gave up (A4-M4): no call can be made any more, so the identity goes (the menu shows
   * signed out, queued calls are dropped, the tracker closes), but the lists stay so your cosmetics keep rendering.
   */
  public void signOut() {
    identity = null;
  }

  /** Forgets everything (account switch). */
  public synchronized void clear() {
    generation++;
    identity = null;
    account = null;
    owned = null;
    store = null;
    equipped = null;
    version++;
    BadlionCosmetics.revalidateSlots();
  }

  /** Bumped by {@link #clear}. A sign-in notes it before it starts, and {@link #load} refuses a stale one. */
  public synchronized int generation() {
    return generation;
  }

  /** Throws when an account switch ({@link #clear}) came after {@code started}: the old account's calls stop here. */
  private synchronized void requireGeneration(int started) throws java.io.IOException {
    if (generation != started) throw new java.io.IOException("account switched");
  }

  /**
   * {@code aCY.R} (aCY.java:288-337): the owned list ({@code rate_limited} -> one more try after 5100 ms), the BLC
   * nametag icon appended as an active item, then the store, sorted by {@code latestProductIds} (aCY.java:372-383). An
   * error reply leaves the current lists alone. Runs on the caller's thread (sign-in's). {@code started} is
   * {@link #generation()} from before the sign-in: after an account switch since then nothing more is sent and nothing
   * is installed (A8-L4; stage 12: a sign-in still running when the account switched).
   */
  public void load(BadlionApi.Identity id, int started) throws Exception {
    requireGeneration(started);
    String reply = api.availableCosmetics(id);
    if (reply.contains("rate_limited")) {
      Thread.sleep(5_100);
      requireGeneration(started);
      reply = api.availableCosmetics(id);
    }
    List<Cosmetic> list = parse(reply, false);
    if (list == null) throw new java.io.IOException(reply.contains("rate_limited") ? "rate limited" : "service error");
    Cosmetic icon = new Cosmetic(1, CosmeticType.BLC_NAMETAG_ICON, new JsonObject(), null, null, true, 0, null, 0, 0, null);
    list.add(icon); // aCY.java:331-333
    synchronized (this) { // an account switch during the request: the old account's list and identity stay out (A8-L4)
      requireGeneration(started);
      set(id, list);
    }
    if (blcosmetics.BadlionConfig.autoUpdatePlayerPetSkin) reloadMiniMeSkin(list);
    try {
      requireGeneration(started);
      String storeReply = api.storeItems(id.uuid());
      List<Cosmetic> items = parse(storeReply, true);
      if (items != null) {
        List<Integer> latest = latestProductIds(storeReply);
        if (!latest.isEmpty()) items.sort(Comparator.comparingInt(c -> {
          int i = latest.indexOf(c.productId);
          return i == -1 ? Integer.MAX_VALUE : i;
        }));
        synchronized (this) {
          if (generation == started) store = items;
        }
      }
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't load the Badlion store: {}", e.getClass().getSimpleName());
    }
  }

  /**
   * {@code aCY.brX} (aCY.java:394-404), with "Reload Skin Automatically" on: the Mini Me's picked skin is looked up
   * again by its UUID ({@code adn_0.a(uuid, name, null, null)}) and replaces the stored one locally, so a renamed or
   * re-skinned player shows as they are now. Nothing is sent (no callback runs {@code aCY.P}).
   */
  private void reloadMiniMeSkin(List<Cosmetic> list) {
    for (Cosmetic c : list) {
      if (c.type != CosmeticType.PLAYER_PET || c.data == null || !(c.data.get("petData") instanceof com.google.gson.JsonPrimitive raw)) continue;
      JsonObject pet;
      try {
        pet = JsonParser.parseString(raw.getAsString()).getAsJsonObject();
      } catch (RuntimeException bad) {
        return;
      }
      if (!(pet.get("petSkin") instanceof JsonObject skin) || !skin.has("uuid") || !skin.has("name")) return;
      // Back on the client thread, as adn_0 posts its result (adn_0.java:91, db_2.minecraft.q): the render thread
      // reads the same JsonObject (audit 7 L4).
      PetSkins.resolve(java.util.UUID.fromString(skin.get("uuid").getAsString()), skin.get("name").getAsString())
          .thenAccept(fresh -> net.minecraft.client.Minecraft.getInstance().executeTask(() -> {
            pet.add("petSkin", fresh);
            c.data.addProperty("petData", pet.toString());
            refreshEquipped();
          }));
      return; // findAny(): the first
    }
  }

  /**
   * Installs a loaded owned list for {@code id}; the slots are checked against it, as Badlion's {@code ed_2}/{@code di_1}
   * {@code validate()} after "try-load-cosmetics" (ed_2.java:100-108).
   */
  void set(BadlionApi.Identity id, List<Cosmetic> list) {
    identity = id;
    account = id.uuid();
    owned = list;
    changed();
    BadlionCosmetics.revalidateSlots();
  }

  /** Badlion's Gson into {@code response.a}/{@code response.b}: {@code cosmetics[]}; items of unknown type are dropped (aCY.java:306-310). */
  static List<Cosmetic> parse(String json, boolean store) {
    JsonElement root;
    try {
      root = new JsonParser().parse(json);
    } catch (RuntimeException unreadable) {
      return null;
    }
    if (!(root instanceof JsonObject o) || o.has("error") || !(o.get("cosmetics") instanceof JsonArray arr)) return null;
    List<Cosmetic> out = new ArrayList<>();
    for (JsonElement el : arr) {
      if (!(el instanceof JsonObject c)) continue;
      CosmeticType type = CosmeticType.parse(c.get("cosmeticType") instanceof JsonPrimitive p ? p.getAsString() : null);
      if (type == null || !c.has("cosmeticId")) continue;
      int id = c.get("cosmeticId").getAsInt();
      if (c.get("cosmeticIds") instanceof JsonArray ids && !ids.isEmpty()) id = ids.get(0).getAsInt(); // aCV.brv()
      out.add(new Cosmetic(id, type, obj(c, "cosmeticData"), obj(c, "globalData"), obj(c, "sourceData"),
          !store && c.get("active") instanceof JsonPrimitive a && a.getAsBoolean(),
          num(c, "product_id"), c.get("name") instanceof JsonPrimitive n ? n.getAsString() : null, num(c, "price"),
          num(c, "discount_price"), c.get("category") instanceof JsonPrimitive cat ? cat.getAsString() : null));
    }
    return out;
  }

  private static List<Integer> latestProductIds(String json) {
    List<Integer> out = new ArrayList<>();
    try {
      if (new JsonParser().parse(json).getAsJsonObject().get("latestProductIds") instanceof JsonArray a)
        for (JsonElement e : a) out.add(e.getAsInt());
    } catch (RuntimeException ignored) {
      // none
    }
    return out;
  }

  private static JsonObject obj(JsonObject o, String key) {
    return o.get(key) instanceof JsonObject v ? v : null;
  }

  private static int num(JsonObject o, String key) {
    return o.get(key) instanceof JsonPrimitive p && p.isNumber() ? p.getAsInt() : 0;
  }

  /** Recomputes the render list and bumps the version ({@code csP.ht(true)}). */
  private void changed() {
    refreshEquipped();
    version++;
  }

  /**
   * Rebuilds what the renderer draws from the live items (a popup's live edit), without counting as a list change:
   * the active items grouped by type, as {@code aCY.bse()} lists them ({@link Equipped#byType}; audit 7 M1).
   */
  public void refreshEquipped() {
    List<Cosmetic> list = owned;
    List<Equipped> eq = new ArrayList<>();
    if (list != null)
      for (Cosmetic c : list)
        if (c.active) {
          Equipped e = new Equipped(c.id, c.type, c.data, c.global);
          e.own = true;
          eq.add(e);
        }
    equipped = Equipped.byType(eq);
  }

  /** {@code aCY.U} (aCY.java:1226-1235): the id of the active cosmetic of the same type, or null. */
  private Integer previous(Cosmetic c) {
    Integer prev = null;
    for (Cosmetic o : owned) if (o.active && o.type == c.type) prev = o.id;
    return prev;
  }

  /**
   * The card toggle ({@code BK.a(aCV, aCY, MutableBoolean)}, BK.java:135-142): sets the flag, then enables or disables.
   */
  public void toggle(Cosmetic c, boolean on) {
    c.active = on;
    if (on) enable(c, null);
    else disable(c, null);
  }

  /** {@code aCY.b(aCV, cx)} (aCY.java:478-536): {@code enableCosmetic}; on failure the previous one is active again. */
  public void enable(Cosmetic c, Consumer<Boolean> done) {
    Integer prev = previous(c);
    BadlionApi.Identity queued = identity;
    thread.submit(() -> {
      BadlionApi.Identity id = current(queued);
      if (id == null) return;
      try {
        boolean ok = BadlionApi.success(api.enableCosmetic(id, c.id, c.type.name()));
        if (ok) {
          for (Cosmetic o : owned) {
            if (o == c) o.active = true;
            else if (o.type == c.type) o.active = false;
          }
          c.active = true;
        } else {
          Toasts.warning("Cosmetics", "Please wait a bit before doing this again!");
          if (prev != null) restore(c, prev);
        }
        changed();
        if (done != null) done.accept(ok);
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Error Enabling Cosmetics: {}", e.getClass().getSimpleName());
        unauthenticated(e);
        if (done != null) done.accept(false);
      }
    });
  }

  /** {@code aCY.a(aCV, cx)} (aCY.java:427-476): {@code disableCosmetic} for the type. */
  public void disable(Cosmetic c, Consumer<Boolean> done) {
    Integer prev = previous(c);
    BadlionApi.Identity queued = identity;
    thread.submit(() -> {
      BadlionApi.Identity id = current(queued);
      if (id == null) return;
      try {
        boolean ok = BadlionApi.success(api.disableCosmetic(id, c.type.name()));
        if (ok) {
          for (Cosmetic o : owned) if (o.type == c.type) o.active = false;
        } else {
          Toasts.warning("Cosmetics", "Please wait a bit before doing this again!");
          if (prev != null) restore(c, prev);
        }
        changed();
        if (done != null) done.accept(ok);
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Error Disabling Cosmetics: {}", e.getClass().getSimpleName());
        unauthenticated(e);
        if (done != null) done.accept(false);
      }
    });
  }

  private void restore(Cosmetic c, int prev) {
    for (Cosmetic o : owned) {
      if (o.id == prev && o.type == c.type) o.active = true;
      else if (o.type == c.type) o.active = false;
    }
  }

  /**
   * {@code aCY.a(aCV, cx, delete)} (aCY.java:646-680): {@code updateCosmetic {cosmetic, type, delete, extra_data}} with
   * {@code data} as the extra data; on success it becomes the item's {@code cosmeticData} ({@code aCV.p}), or for a
   * negative id every item of the type's global data ({@code aCV.q}; MASK/EYES/NOSE together). Badlion sends its live, already-edited object; the mod sends the edited copy and applies it
   * here, which is the same on success.
   */
  public void update(Cosmetic c, JsonObject data, boolean delete, Consumer<Boolean> done) {
    BadlionApi.Identity queued = identity;
    thread.submit(() -> {
      BadlionApi.Identity id = current(queued);
      if (id == null) return;
      try {
        boolean ok = BadlionApi.success(api.updateCosmetic(id, c.id, c.type.name(), delete, data));
        if (!ok) Toasts.warning("Cosmetics", "Please wait a bit before doing this again!");
        else {
          if (c.id < 0) { // aCV.q(): the type's global data (then L() re-reads the cloak style)
            boolean face = c.type == CosmeticType.MASK || c.type == CosmeticType.EYES || c.type == CosmeticType.NOSE;
            for (Cosmetic o : owned) if (o.type == c.type || face && (o.type == CosmeticType.MASK || o.type == CosmeticType.EYES || o.type == CosmeticType.NOSE)) o.global = data;
          } else {
            for (Cosmetic o : owned) if (o.type == c.type && o.id == c.id) o.data = data;
          }
          changed();
        }
        if (done != null) done.accept(ok);
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Error Updating Cosmetic Data: {}", e.getClass().getSimpleName());
        unauthenticated(e);
        if (done != null) done.accept(false);
      }
    });
  }

  /**
   * {@code aCY.a(aNI, JsonObject)} (aCY.java:637-643): the type's global data as {@code new aCV(-1, type, json)}, whose
   * constructor adds the default {@code color} to the data ({@code aCV.a(aCO, type, id, data)}), then
   * {@code updateCosmetic}.
   */
  public void updateGlobal(CosmeticType type, JsonObject data) {
    Cosmetic global = new Cosmetic(-1, type, data, null, null, false, 0, null, 0, 0, null);
    global.color(BadlionCosmetics.catalog());
    update(global, data, false, null);
  }

  /** {@code aCY.P(aCV)} (aCY.java:645-647): the item's own {@code cosmeticData}, as edited live. */
  public void updateData(Cosmetic c) {
    if (c.data == null) c.data = new JsonObject();
    c.color(BadlionCosmetics.catalog()); // aCV's constructor put the default "color" into cosmeticData (live: "color":-1)
    update(c, c.data, false, null);
  }

  /**
   * A call failed with gRPC status 16 or HTTP 401: the JWT is no longer accepted, sign in again once (A4-L6, audit 6 M1).
   * A 403 (permission denied) isn't fixed by a new JWT, so it doesn't sign in again.
   */
  private static void unauthenticated(Exception e) {
    String m = String.valueOf(e.getMessage());
    if (m.equals("gRPC status 16") || m.equals("HTTP 401")) BadlionCosmetics.SIGN_IN.refreshOnce();
  }

  /**
   * The identity a queued call goes out with: the current one if it's still the account the call was queued for (a
   * refreshed JWT is used), else null and the call is dropped (account switch or sign-out, A4-M3).
   */
  private BadlionApi.Identity current(BadlionApi.Identity queued) {
    BadlionApi.Identity now = identity;
    return queued != null && now != null && now.uuid().equals(queued.uuid()) ? now : null;
  }

  /** {@code aCY.a(request.e)} (aCY.java:1447-1453): {@code playCosmetic}, result logged only. */
  public void play(String type, int cosmeticId, JsonObject extraData) {
    BadlionApi.Identity queued = identity;
    if (queued == null) return;
    thread.submit(() -> {
      BadlionApi.Identity id = current(queued);
      if (id == null) return;
      try {
        boolean ok = BadlionApi.success(api.playCosmetic(id, type, cosmeticId, extraData));
        BadlionCosmetics.LOG.info("Send Cosmetic Request Success: {}", ok);
      } catch (Exception e) {
        BadlionCosmetics.LOG.info("Send Cosmetic Request failed: {}", e.getClass().getSimpleName());
        unauthenticated(e);
      }
    });
  }
}
