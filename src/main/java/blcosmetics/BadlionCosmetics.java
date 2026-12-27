package blcosmetics;

import blcosmetics.asset.AssetSource;
import blcosmetics.asset.AssetSources;
import blcosmetics.asset.LocalBadlionAssets;
import blcosmetics.avif.AvifDecoder;
import blcosmetics.avif.Dav1dDecoder;
import blcosmetics.avif.FrameCache;
import blcosmetics.avif.ImageIoDecoder;
import blcosmetics.account.Account;
import blcosmetics.net.BadlionApi;
import blcosmetics.net.BadlionVersions;
import blcosmetics.net.CosmeticLookup;
import blcosmetics.net.SignIn;
import blcosmetics.render.Binder;
import blcosmetics.render.CosmeticRenderer;
import blcosmetics.render.CosmeticTextures;
import blcosmetics.render.FrameClock;
import blcosmetics.render.HeadOffsets;
import blcosmetics.render.Models;
import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mod entrypoint. Loads Badlion's catalog from the local Badlion install in the background, starts the cosmetic lookup,
 * and is the bridge the mixins call into. Without a Badlion install (or an AVIF decoder) it stays idle and says so in
 * the log and on F3. The master switch ({@link ModSwitch}) stops and starts all of it: {@link #switchedOff},
 * {@link #switchedOn}; switched off at launch, nothing loads until it is switched on.
 */
public final class BadlionCosmetics implements ClientModInitializer {
  public static final Logger LOG = LoggerFactory.getLogger("Badlion Cosmetics");
  private static final boolean LOG_REQUESTS = Boolean.getBoolean("blcosmetics.logRequests");

  public static final CosmeticLookup LOOKUP = new CosmeticLookup(LOG, LOG_REQUESTS);
  /** Badlion's account-bound calls ({@link BadlionApi}). */
  public static final BadlionApi API = new BadlionApi(LOG_REQUESTS);
  /** Your owned cosmetics and the store ({@link Account}), loaded at sign-in. */
  public static final Account ACCOUNT = new Account(API);
  /** Signs the OneClient account in to Badlion and loads your own cosmetics ({@link SignIn}). */
  public static final SignIn SIGN_IN = new SignIn(LOG_REQUESTS, API, ACCOUNT);
  /** Other players' emotes over Badlion's player tracker ({@link PlayerTracker}). */
  public static final blcosmetics.net.PlayerTracker TRACKER = new blcosmetics.net.PlayerTracker(API, LOG_REQUESTS);
  private static volatile Catalog catalog = Catalog.EMPTY;
  private static volatile CosmeticRenderer renderer;
  private static volatile Binder binder;
  private static volatile String status = "starting";
  /** The asset source once loaded; its description is read live for F3. */
  private static volatile AssetSource source;
  /** The decoded-frame cache, set once init has loaded everything: what a switch-on builds the renderer from again. */
  private static volatile FrameCache frames;
  /** config/blcosmetics. */
  private static Path dir;
  /** The init thread (one at a time; run again by a switch-on when it hasn't finished). */
  private static Thread initThread;

  /** Badlion's assets once loaded, else null. */
  public static AssetSource assets() {
    return source;
  }
  /**
   * A local cosmetic list that replaces your own list (see {@link #cosmetics}), for checking renders without changing
   * the account: the
   * {@code -Dblcosmetics.preview} spec, or the file {@code -Dblcosmetics.previewFile} (re-read when it changes) holding
   * that spec or Badlion's {@code {"cosmetics":[...]}} JSON. Never sent anywhere.
   */
  private static volatile List<Equipped> preview;
  private static final String PREVIEW_FILE = System.getProperty("blcosmetics.previewFile");
  private static long previewStamp;

  @Override
  public void onInitializeClient() {
    BadlionConfig.INSTANCE.preload();
    blcosmetics.asset.CdnAssets.renderThread = Thread.currentThread(); // CDN reads never wait here
    dir = FabricLoader.getInstance().getConfigDir().resolve("blcosmetics");
    ModSwitch.on = BadlionConfig.masterSwitch;
    ModSwitch.changed = BadlionCosmetics::switched;
    if (ModSwitch.on) startInit();
    else status = "switched off";
    LOG.info("Badlion Cosmetics loaded{}", ModSwitch.on ? "" : ", switched off: nothing loads until it is switched on");
    // the self-updater (AUTO-UPDATE.md): no request and no swap unless both switches are on; Toasts.show hops to the
    // client thread
    new Updater("spikyspikyspiky/badlion-oneclient", "blcosmetics", "Badlion Cosmetics", LOG,
        text -> blcosmetics.ui.Toasts.show(blcosmetics.ui.Toasts.Kind.INFO, "Badlion Cosmetics", text, 8000L),
        () -> BadlionConfig.autoUpdate && ModSwitch.on).start();
  }

  /** Runs {@link #init} unless it is running already. */
  private static synchronized void startInit() {
    if (initThread != null && initThread.isAlive()) return;
    initThread = new Thread(BadlionCosmetics::init, "Badlion Cosmetics Init");
    initThread.setDaemon(true);
    initThread.start();
  }

  private static void init() {
    try {
      // As Badlion's launcher: sign in, ask the version service for the current build, then use the local install only
      // if it is at least that new, else Badlion's CDN at that build (AssetSources).
      SIGN_IN.start();
      status = "checking Badlion's current assets build";
      String learned = currentBuild(SIGN_IN.awaitFirstAttempt(20_000));
      status = "loading Badlion assets";
      Optional<AssetSource> found = AssetSources.open(dir.resolve("assets"), learned,
          () -> currentBuild(SIGN_IN.identity())); // asked again only when a CDN build was retired
      if (found.isEmpty()) {
        status = "no Badlion install found, Badlion's CDN unreachable";
        LOG.warn("No Badlion assets: no install and the CDN index couldn't be fetched; Badlion cosmetics are off");
        return;
      }
      AssetSource assets = found.get();
      // A CDN chunk that can't be had right now (R1) is waited for, so the mod comes up once the network does.
      Catalog parsed = AssetSource.untilAvailable("The Badlion catalog", 60_000, () -> {
        byte[] cosmetics = assets.read("blc/cosmetics/cosmetics.json").orElseThrow(() -> new IllegalStateException("no cosmetics.json"));
        byte[] models = assets.read("blc/cosmetics/models.json").orElseThrow(() -> new IllegalStateException("no models.json"));
        return Catalog.parse(cosmetics, models);
      });
      List<AvifDecoder> decoders = new ArrayList<>();
      Dav1dDecoder.load(dir.resolve("natives")).ifPresent(decoders::add);
      ImageIoDecoder.load().ifPresent(decoders::add);
      FrameCache cache = new FrameCache(dir.resolve("cache"), decoders);
      cache.prune(assets.bundleId()); // L14: drop the decoded-PNG cache if the Badlion bundle changed
      if (!cache.canDecode()) LOG.warn("No AVIF decoder on this system; Badlion textures can't load");
      blcosmetics.ui.UiTextures.init(assets); // the menus' textures and fonts come from the same install
      blcosmetics.ui.Fonts.init(assets, dir.resolve("natives"));
      blcosmetics.spray.Sprays.load(parsed); // aFM.a(aCY), "spray-render"
      blcosmetics.spray.SpraySlots.init(dir, LocalBadlionAssets.gameDir().orElse(null));
      synchronized (BadlionCosmetics.class) { // against a switch on or off on the client thread
        if (ModSwitch.live()) build(assets, parsed, cache); // else the switch-on builds it
        frames = cache;
        catalog = parsed;
        source = assets;
      }
      preview = parsePreview(System.getProperty("blcosmetics.preview"));
      LOOKUP.start(); // both park while switched off
      TRACKER.start();
      if (ModSwitch.live()) blcosmetics.ui.StorePromo.fetch(API); // yk_2.yZ(): the menu panels once at startup
      Thread emotes = new Thread(() -> blcosmetics.emote.Emotes.init(assets, dir, LocalBadlionAssets.gameDir().orElse(null)), "emote-model-manager");
      emotes.setDaemon(true);
      emotes.start();
      status = parsed.size() + " cosmetics, " + cache.describe(); // after the source's live description (CDN chunks cached so far)
      LOG.info("Badlion Cosmetics ready: {}, {}", assets.describe(), status);
    } catch (Exception e) {
      status = "failed to load: " + e.getMessage();
      LOG.error("Badlion Cosmetics failed to load", e);
    }
  }

  /** The renderer and its texture loader over what init loaded: at init, and again at every switch-on. */
  private static void build(AssetSource assets, Catalog parsed, FrameCache cache) {
    Binder b = new Binder(parsed, new CosmeticTextures(assets, cache));
    renderer = new CosmeticRenderer(b, new Models(parsed, assets), assets);
    binder = b;
  }

  /** {@link ModSwitch}'s change, on the client thread: saved with the config, then the stop or the start. */
  private static void switched(boolean on) {
    try {
      BadlionConfig.masterSwitch = on;
      BadlionConfig.saveNow();
      if (on) switchedOn();
      else switchedOff();
    } catch (RuntimeException e) { // Minecraft.executeTask would keep it in a future nobody reads
      LOG.error("Badlion Cosmetics: switching {} failed", on ? "on" : "off", e);
    }
  }

  /**
   * Switched off (client thread; every hook already returns on its first check). The mod's screens close; every
   * connection closes and nothing more is sent: the Track stream ends and the shared gRPC connection closes (its
   * keepalive with it), the account's identity and queued calls drop as on an account switch, a sign-in in progress
   * is cut off, CDN downloads in flight are cancelled, and the background threads park. Then what it drew goes: your
   * emote and everyone's emote state, particles, placed sprays, notifications, the other players' lookups and the
   * per-player render state; and the GL resources (cosmetic, HD skin, Mini Me, emote, particle and menu textures, OBJ
   * display lists, emote vertex buffers, the beam glow's framebuffers) with the renderer that held them. The catalog,
   * the asset source and the config stay loaded, and the cross-mod entry points ({@link #cosmetics}, {@link #items},
   * {@link Icons#nameTag}) answer "nothing drawn".
   */
  static void switchedOff() {
    LOG.info("Badlion Cosmetics switched off: connections closed, nothing drawn, GL resources freed");
    Minecraft mc = Minecraft.getInstance();
    if (mc != null && mc.screen instanceof blcosmetics.ui.Gui3Screen) mc.openScreen(null); // the menus and wheels
    BadlionApi.setOn(false); // first: the connection closes as "switched off", and nothing can open a new one
    TRACKER.accountSwitched(); // the stream is gone; a full update waits for the next sign-in
    ACCOUNT.clear();
    SIGN_IN.pause();
    blcosmetics.asset.CdnAssets.switchedOff();
    LOOKUP.clear();
    blcosmetics.emote.Emotes.release();
    blcosmetics.render.particle.Emitters.release();
    blcosmetics.spray.Sprays.clear();
    blcosmetics.ui.Toasts.clear();
    blcosmetics.render.HdSkins.release();
    blcosmetics.render.MiniMeRenderer.release();
    blcosmetics.render.BeamGlow.release();
    blcosmetics.ui.UiTextures.release();
    blcosmetics.render.CapeLayerState.ran = false; // the other mods' one-cape rules read it: no Badlion cape now
    if (mc != null && mc.world != null)
      for (net.minecraft.entity.living.player.PlayerEntity p : mc.world.players) {
        PlayerData d = PlayerData.of(p);
        d.render = null;
        d.pose = null;
        d.emote = null;
      }
    synchronized (BadlionCosmetics.class) {
      CosmeticRenderer r = renderer;
      renderer = null;
      binder = null;
      if (r != null) r.release();
    }
    lastSelf = null;
  }

  /**
   * Switched on again (client thread): as a fresh launch. The GL state mirror is read back (it missed the calls made
   * while off), the network opens, the account signs in with the normal flow ({@link SignIn#resume}), a new renderer
   * and emote registry are built over the catalog already loaded (or init runs, when it never finished), the menu
   * panels are asked for, and the players in the world and the tab list are announced to the tracker and looked up, as
   * joining the world would. Textures, models and caches fill again as they are drawn.
   */
  static void switchedOn() {
    LOG.info("Badlion Cosmetics switched on: signing in and loading again");
    Minecraft mc = Minecraft.getInstance();
    if (mc != null) blcosmetics.render.GlMirror.resync();
    blcosmetics.ui.ItemBinds.textFocused = false;
    BadlionApi.setOn(true);
    SIGN_IN.resume();
    boolean loaded;
    synchronized (BadlionCosmetics.class) { // init publishes these together
      FrameCache cache = frames;
      loaded = cache != null;
      if (loaded) build(source, catalog, cache);
    }
    if (!loaded) startInit(); // never loaded (switched off at launch, or init failed): load now
    else {
      blcosmetics.ui.StorePromo.fetch(API);
      if (blcosmetics.emote.Emotes.models() == null) blcosmetics.emote.Emotes.reload(source);
    }
    if (mc == null) return;
    lastSelf = self();
    TRACKER.clear();
    if (mc.world != null)
      for (net.minecraft.entity.living.player.PlayerEntity p : mc.world.players)
        if (p instanceof net.minecraft.client.entity.living.player.RemoteClientPlayerEntity) TRACKER.addPlayer(p.getUuid());
    if (mc.getNetworkHandler() != null)
      for (net.minecraft.client.network.PlayerInfo info : mc.getNetworkHandler().getOnlinePlayers()) playerSeen(info.getProfile());
  }

  /** The assets build Badlion's version service names for {@code id} (null when not signed in or unavailable). */
  private static String currentBuild(BadlionApi.Identity id) {
    return id == null ? null : BadlionVersions.ask(API, id).map(BadlionVersions.Answer::assetsBuild).orElse(null);
  }

  /**
   * {@code -Dblcosmetics.preview=CAPE:147:RECTANGLE,HAT:2}: type, id, and for capes an optional style. It stands in for
   * the own list, so it is grouped by type as that list is.
   */
  static List<Equipped> parsePreview(String spec) {
    if (spec == null || spec.isBlank()) return null;
    List<Equipped> out = new ArrayList<>();
    for (String item : spec.split(",")) {
      String[] p = item.trim().split(":");
      CosmeticType type = CosmeticType.parse(p[0]);
      if (type == null || p.length < 2) continue;
      com.google.gson.JsonObject global = null;
      if (p.length > 2) {
        global = new com.google.gson.JsonObject();
        if (type == CosmeticType.CAPE) global.addProperty("cloakRenderType", p[2]);
        else global.addProperty("location", p[2]);
      }
      out.add(new Equipped(Integer.parseInt(p[1]), type, null, global));
    }
    return Equipped.byType(out);
  }

  private static void reloadPreview() {
    try {
      java.nio.file.Path file = java.nio.file.Path.of(PREVIEW_FILE);
      long stamp = java.nio.file.Files.getLastModifiedTime(file).toMillis();
      if (stamp == previewStamp) return;
      previewStamp = stamp;
      String text = java.nio.file.Files.readString(file).trim();
      // Either the short spec, or Badlion's own getAvailableCosmetics JSON (the same file the harness injects into
      // real Badlion), parsed like a sign-in reply.
      preview = text.startsWith("{") ? SignIn.parseOwn(text) : parsePreview(text);
      LOG.info("Preview cosmetics: {}", preview);
    } catch (Exception e) {
      // no file yet
    }
  }

  /** The session's account at the last tick. */
  private static UUID lastSelf;

  /** Called at the end of every client tick. */
  public static void tick() {
    Minecraft mc = Minecraft.getInstance();
    UUID now = self();
    if (lastSelf != null && !lastSelf.equals(now)) accountSwitched();
    lastSelf = now;
    WheelKeys.tick();
    if (HeadOffsets.skinCache == null) HeadOffsets.skinCache = new java.io.File(((blcosmetics.mixin.MinecraftAccessor) mc).blcosmetics$assetsDir(), "skins");
    FrameClock.clientTick(); // hooks/f.KO, the chroma clock: every tick
    blcosmetics.render.particle.Emitters.previewTick(); // aCY.brY: csW (the previews' spawn flag), paused or not
    if (!mc.isPaused()) {
      FrameClock.tick(); // aCY.brY skips brZ while paused
      blcosmetics.spray.Sprays.tick(); // and bsF().bwF()
    }
    LOOKUP.expire();
    if (PREVIEW_FILE != null && mc.player != null && mc.player.ticks % 20 == 0) reloadPreview();
  }

  /**
   * {@code ed_2}/{@code di_1.validate()} on the client thread (ed_2.java:100-108, di_1.java:97-108): the runtime spray and
   * emote slots follow what the account owns, so per-item binds work from sign-in on and stop for items another
   * account doesn't own. After every owned-list install, an account switch, and the slots' own load.
   */
  public static void revalidateSlots() {
    Runnable validate = () -> {
      blcosmetics.emote.Emotes.validateSlots();
      blcosmetics.spray.SpraySlots s = blcosmetics.spray.SpraySlots.get();
      if (s != null) s.validate();
    };
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    if (mc != null) mc.executeTask(validate);
    else validate.run();
  }

  /**
   * The session's account changed in game: OneClient's switcher (Poly+ {@code AccountSwitch.apply}) replaces
   * {@code Minecraft}'s session without a relaunch, where Badlion restarts the client. So the mod does here what a
   * restart would: before anything else is sent, the old identity goes (queued calls drop, the tracker's stream ends,
   * the shared connection closes, so Badlion's server never sees two accounts on one connection, audit 6 M4), your own
   * emote stops and a picked spray is dropped (both were the old account's), the tracker queues a full update for the
   * new account, and the sign-in thread wakes to sign the new account in at once.
   */
  private static void accountSwitched() {
    LOG.info("Minecraft account changed: the Badlion identity is dropped and the new account signs in");
    ACCOUNT.clear();
    TRACKER.accountSwitched();
    blcosmetics.spray.Sprays.dropPick();
    blcosmetics.emote.Emotes.stopOwn();
    SIGN_IN.wake();
  }

  /**
   * {@code hooks/f.cU(unload)} (hooks/f.java:23-45), from every {@code Minecraft.loadWorld}: the tracker's subscription
   * starts over each time ({@code lx_0.LW}, A4-M2: a dimension change or a proxy's server switch replaces the world
   * without a null in between); the caches are cleared only when the world goes away.
   */
  public static void loadWorld(boolean unload) {
    TRACKER.clear();
    blcosmetics.spray.Sprays.dropPick(); // fm_1/fj_1 (ym_0.java:842-844)
    if (unload) onWorldUnload();
  }

  /**
   * World unload ({@code ave} world set to null -> {@code hooks/f.java:37-40}): {@code aCY.bsh()} (aCY.java:1203-1222)
   * frees every cosmetic texture except those on your own list ({@code bse()}, your active cosmetics), then
   * {@code bsb().invalidateAll()} drops the other players' lookups (H1, L9). The keep-set comes from your own list, not
   * from {@code mc.player}, which is already gone here (A2-H1, A2-L14). The decoded frames go with the slots.
   */
  private static void onWorldUnload() {
    Binder b = binder;
    if (b != null) {
      java.util.Set<String> keep = new java.util.HashSet<>();
      List<Equipped> own = cosmetics(self());
      if (own != null) for (Equipped e : own) b.texturePaths(e, keep);
      b.textures().purge(keep);
    }
    LOOKUP.clear();
    CosmeticRenderer r = renderer;
    if (r != null) r.worldUnloaded(); // A3-M7: per-player state Badlion drops with its entities
  }

  /**
   * From {@code PlayerInfo.registerTextures} the first time a player's skin is asked for ({@code bdc.java:118}).
   * Queues even before init finishes (M8); the lookup thread drains the queue once it starts. Never your own UUID
   * (M5): logged-in Badlion uses its local list ({@code abx_0.addPlayer}, {@code abx_0.java:41-55}), and your own
   * cosmetics come from sign-in ({@link SignIn}), not from HasCosmeticBulk.
   */
  public static void playerSeen(GameProfile profile) {
    if (profile == null) return;
    UUID id = profile.getId();
    if (id == null || isSelf(id)) return;
    LOOKUP.request(id);
  }

  private static Session selfSession;
  private static UUID selfId;

  /** Your session UUID, the one Badlion compares against ({@code db_2.minecraft.UQ().WM()}, aCY.java:1149). */
  public static UUID self() {
    Session s = Minecraft.getInstance().getSession();
    if (s != selfSession) { // Session.getProfile parses the UUID string, so only redo it when the session changes
      selfSession = s;
      selfId = s == null || s.getProfile() == null ? null : s.getProfile().getId();
    }
    return selfId;
  }

  /**
   * Whether {@code uuid} is you. Badlion compares with the session's UUID (aCY.java:1149), which in Badlion is always
   * your player's. OneClient can switch accounts in game: the session changes and your player takes the new account's
   * skin (Poly+'s switcher), but the entity keeps the UUID it joined with until you rejoin. It is still you, so it shows
   * the session account's cosmetics and is never looked up as somebody else.
   */
  public static boolean isSelf(UUID uuid) {
    if (uuid == null) return false;
    if (uuid.equals(self())) return true;
    Minecraft mc = Minecraft.getInstance();
    ClientPlayerEntity player = mc == null ? null : mc.player;
    return player != null && uuid.equals(player.getUuid());
  }

  /**
   * A player's Badlion cosmetics, or null. {@code aCY.a(UUID,int,int)} (aCY.java:1149) and the renderer read
   * {@code bse()} (your own list) for you ({@link #isSelf}) and {@code H(uuid)} (the lookup cache) for everyone else.
   * For you the test-only preview list, when set, replaces the own list.
   */
  public static List<Equipped> cosmetics(UUID uuid) {
    if (!ModSwitch.on || uuid == null) return null; // switched off: nobody wears anything (the other mods read this too)
    if (isSelf(uuid)) {
      List<Equipped> p = preview;
      return p != null ? p : ACCOUNT.equipped(self());
    }
    return LOOKUP.get(uuid);
  }

  /** A menu preview's cosmetics ({@link blcosmetics.ui.Preview}). */
  public static void renderPreview(blcosmetics.render.RenderContext c, List<Equipped> list) {
    CosmeticRenderer r = renderer;
    if (r != null) r.renderPreview(c, list);
  }

  /** From the emote draw: the player's cosmetics on the emote's bones ({@code ap_2.renderCosmetic(..., p_0)}). */
  public static void renderEmoting(ClientPlayerEntity player, PlayerRenderer parent, float partial, blcosmetics.emote.EmoteController emote) {
    CosmeticRenderer r = renderer;
    if (r == null) return;
    List<Equipped> list = cosmetics(player.getUuid());
    // one cape per player in emotes too: the Lunar mod's cape layer draws on the emote pose (EmoteLayers)
    if (list != null && !list.isEmpty() && LunarInterop.lunarCape(player)) list = withoutCapes(list);
    r.renderEmoting(player, parent.getModel(), partial, list, emote.attach());
  }

  /**
   * From {@code PlayerRenderer.renderRightArm/LeftArm} (first person): your own arm band on that arm
   * ({@code hooks/a.a(player, hand)} from {@code bln.java:187-226}; audit 18 N7). Rebinds the skin after.
   */
  public static void renderFirstPersonArm(ClientPlayerEntity player, PlayerRenderer parent, boolean left) {
    CosmeticRenderer r = renderer;
    List<Equipped> own = ACCOUNT.equipped(self());
    if (r == null || own == null) return;
    for (Equipped e : own)
      if (e.type == CosmeticType.ARM_BAND) {
        if (r.firstPersonArmBand(parent.getModel(), "slim".equals(player.getModelType()), e, left))
          blcosmetics.render.CosmeticTextures.bind(player.getSkinTextureLocation());
        return;
      }
  }

  /** {@code CapeLayerMixin}: the cape layer ran and draws the cosmetics; true when a Badlion cape replaced the vanilla one. */
  public static boolean capeLayer(ClientPlayerEntity player, PlayerRenderer parent, float partial) {
    blcosmetics.render.ArgentumCheck.sample();
    blcosmetics.render.CapeLayerState.ran = true;
    return renderCosmetics(player, parent, partial);
  }

  /**
   * {@code CapeLayerFallbackMixin}, after a living entity's layers: a player whose cape layer didn't run gets the
   * cosmetics without capes ({@link #renderCosmeticsWithoutCapes}).
   */
  public static void layersEnd(Object renderer, net.minecraft.entity.living.LivingEntity entity, float partial) {
    if (!blcosmetics.render.CapeLayerState.ran && renderer instanceof PlayerRenderer r && entity instanceof ClientPlayerEntity p)
      renderCosmeticsWithoutCapes(p, r, partial);
  }

  /** From the cape layer: draws the player's Badlion cosmetics; true when a Badlion cape replaced the vanilla one. */
  public static boolean renderCosmetics(ClientPlayerEntity player, PlayerRenderer parent, float partial) {
    CosmeticRenderer r = renderer;
    if (r == null) return false;
    List<Equipped> list = cosmetics(player.getUuid());
    // Nothing to draw: done, before the Lunar check, which reflects into the Lunar mod (stage 14).
    if (list == null || list.isEmpty()) return false;
    if (LunarInterop.lunarCape(player)) { // one cape per player: the Lunar mod's (LunarInterop)
      r.render(player, parent.getModel(), partial, withoutCapes(list));
      return false;
    }
    return r.render(player, parent.getModel(), partial, list);
  }

  /**
   * The same draw without capes, for a player whose cape layer didn't run this frame (Argentum Extras' "Capes: off"
   * skips the whole layer call, audit 6 B3): Badlion draws every cosmetic from that layer ({@code bkp}), so without
   * this one setting would hide them all. Capes stay hidden, as the setting asks.
   */
  public static void renderCosmeticsWithoutCapes(ClientPlayerEntity player, PlayerRenderer parent, float partial) {
    CosmeticRenderer r = renderer;
    List<Equipped> list = cosmetics(player.getUuid());
    if (r == null || list == null) return;
    r.render(player, parent.getModel(), partial, withoutCapes(list));
  }

  /** The list without capes; the list itself when it has none (no copy per frame). */
  private static List<Equipped> withoutCapes(List<Equipped> list) {
    boolean cape = false;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped e = list.get(ix); cape |= e.type == CosmeticType.CAPE; }
    if (!cape) return list;
    List<Equipped> rest = new ArrayList<>(list.size());
    for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped e = list.get(ix); if (e.type != CosmeticType.CAPE) rest.add(e); }
    return rest;
  }

  public static Catalog catalog() {
    return catalog;
  }

  /** The item cosmetics, or null before the catalog has loaded or while switched off (no renderer). */
  public static blcosmetics.render.ItemCosmetics items() {
    CosmeticRenderer r = renderer;
    return r == null ? null : r.items();
  }

  public static Binder binder() {
    return binder;
  }

  /** The mod's state in a few words (F3, and the menus when nothing can be shown). */
  public static String status() {
    AssetSource s = source;
    return s == null ? status : s.describe() + ", " + status;
  }

  /**
   * The F3 lines: the asset source, its build and why, then (once loaded) the network state. Sign-in failures show here
   * with the account name only, never a token.
   */
  public static List<String> debugLines() {
    AssetSource s = source; // set once everything below is
    Binder b = binder; // null between a switch-off and the next switch-on
    return s == null ? List.of("Badlion Cosmetics: " + status) : List.of("Badlion Cosmetics: " + s.describe(),
        "Badlion Cosmetics: " + status + "; sign-in " + SIGN_IN.status() + "; lookup " + LOOKUP.status() + "; tracker " + TRACKER.status()
            + (b == null ? "" : "; " + b.textures().status()));
  }

  /** {@link #debugLines} on one line, for logs and the harness. */
  public static String debugLine() {
    return String.join("; ", debugLines());
  }
}
