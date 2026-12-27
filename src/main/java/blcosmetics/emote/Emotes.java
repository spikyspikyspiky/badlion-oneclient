package blcosmetics.emote;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.PlayerData;
import blcosmetics.account.Cosmetic;
import blcosmetics.asset.AssetSource;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.entity.living.player.PlayerEntity;

/**
 * Emote playback, sending and receiving: the registry ({@link EmoteModels}), each player's {@link EmoteController}
 * (Badlion's {@code EntityPlayer.controller}: one per entity, a new entity gets a new one), the local trigger
 * {@code t_0.r} (wheel, menu and slot keys), {@code ej_2}'s send with its ownership check, and {@code ej_2.a(UUID, int, g)}
 * for messages from the player tracker.
 */
public final class Emotes {
  /** Volatile: published by the emote loader thread, read on the client thread (audit 9 I1). */
  private static volatile EmoteModels models;
  private static volatile EmoteSlots slots;
  /** {@code ej_2.oL}: "Emote Message Thread". */
  private static final ExecutorService SEND = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Emote Message Thread");
    t.setDaemon(true);
    return t;
  });
  /** {@code o_0.cl}: the entity the inventory screen is drawing (always drawn without the emote). */
  public static volatile PlayerEntity inventoryPreview;

  private Emotes() {}

  /**
   * Off-thread: the slots (importing Badlion's once), then the registry, which waits for a CDN chunk that can't be had
   * right now instead of leaving emotes off for the session (R1).
   */
  public static void init(AssetSource assets, Path configDir, Path badlionGameDir) {
    EmoteSlots s = new EmoteSlots(configDir.resolve("emotes.json"));
    s.load(badlionGameDir);
    slots = s;
    loadRegistry(assets);
  }

  /** The registry, waiting for a CDN chunk that can't be had right now (R1); then the slots are validated against it. */
  private static void loadRegistry(AssetSource assets) {
    try {
      EmoteModels loaded = AssetSource.untilAvailable("Badlion emotes", 60_000, () -> {
        EmoteModels m = new EmoteModels(assets);
        m.load();
        return m;
      });
      if (!blcosmetics.ModSwitch.live()) return; // switched off meanwhile: switching on loads it again (reload)
      models = loaded;
    } catch (Exception e) {
      BadlionCosmetics.LOG.error("Error registering emotes", e);
      return;
    }
    // with the registry up (Emotes.owns needs it), on the client thread like every other validation, so a validation
    // that ran before the registry was published can't land after this one (I1); sign-in checks them again
    BadlionCosmetics.revalidateSlots();
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): your own emote stops without a message (the connection is closing),
   * every player's emote controller goes, and the registry's GPU buffers and textures are freed (render thread).
   */
  public static void release() {
    inventoryPreview = null;
    EmoteModels m = models;
    models = null;
    if (m != null) m.release();
  }

  /** Switched on again: the registry loads anew off-thread, as at launch (the slots stay loaded). */
  public static void reload(AssetSource assets) {
    Thread t = new Thread(() -> loadRegistry(assets), "emote-model-manager");
    t.setDaemon(true);
    t.start();
  }

  public static EmoteModels models() {
    EmoteModels m = models;
    return m != null && m.ready() ? m : null;
  }

  public static EmoteSlots slots() {
    return slots;
  }

  /** The player's controller (on the entity, {@link PlayerData}), created on first use; null before the registry loads. */
  public static EmoteController controller(PlayerEntity p) {
    EmoteModels m = models();
    if (m == null || p == null) return null;
    PlayerData d = PlayerData.of(p);
    if (d.emote == null) d.emote = new EmoteController(m);
    return d.emote;
  }

  /** The controller only if it exists already (render and tick paths shouldn't allocate for everyone). */
  public static EmoteController existing(PlayerEntity p) {
    return p == null ? null : PlayerData.of(p).emote;
  }

  /**
   * The start of a player's draw ({@code PlayerRendererMixin}; {@code bln.a}, research/src/bln.java:55-62): an active emote
   * draws the whole player (body, items, cosmetics and the name tag, unless "Hide name tags in emotes"); true when it did,
   * so the vanilla draw is skipped. Otherwise the name-tag message ({@code ap_2.d}) draws, after the emote check. An idle
   * controller's render() draws nothing and returns false, so it isn't called (no name-tag lambda per frame).
   */
  public static boolean renderPlayer(net.minecraft.client.entity.living.player.ClientPlayerEntity player,
      net.minecraft.client.render.entity.PlayerRenderer renderer, double x, double y, double z, float partial) {
    EmoteController c = existing(player);
    if (c != null && c.active()) {
      blcosmetics.mixin.EntityRendererInvoker self = (blcosmetics.mixin.EntityRendererInvoker) renderer;
      Runnable nameTag = () -> {
        if (blcosmetics.BadlionConfig.hideNameTagsInEmotes) return;
        if (self.blcosmetics$shouldRenderNameTag(player)) self.blcosmetics$renderNameTag(player, x, y, z);
        blcosmetics.render.NameTagMessage.render(player, partial); // o_0.java:196-198: ap_2.d
      };
      if (c.render(player, renderer, x, y, z, partial, nameTag)) return true;
    }
    blcosmetics.render.NameTagMessage.render(player, partial); // bln.java:60-62: ap_2.d after the emote check
    return false;
  }

  /** End of each player's update ({@code wn.java:250}). */
  public static void tick(PlayerEntity p) {
    EmoteController c = existing(p);
    if (c != null) c.tick(p);
  }

  /** {@code ej_2.V(id)} (ej_2.java:33-55): "default" always; AFK emotes never; else an owned EMOTE with that id. */
  public static boolean owns(String id) {
    if ("default".equals(id)) return true;
    if ("AFK_start".equals(id) || "AFK_idle".equals(id)) return false;
    EmoteModels m = models();
    List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
    if (m == null || owned == null) return false;
    for (Cosmetic c : owned) {
      if (c.type != CosmeticType.EMOTE) continue;
      EmoteDef e = m.byCosmeticId(c.id);
      if (e != null && e.id.equals(id)) return true;
    }
    return false;
  }

  /** {@code ej_2.X(n)}: cosmetic id 11 always, else owned. */
  static boolean ownsCosmetic(int id) {
    if (id == 11) return true;
    List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
    if (owned == null) return false;
    for (Cosmetic c : owned) if (c.type == CosmeticType.EMOTE && c.id == id) return true;
    return false;
  }

  /** {@code di_1.W(id)}: per-emote infinite, or "Make all emotes infinite". */
  public static boolean infinite(String id) {
    return slots != null && slots.infinite(id) || BadlionConfig.allEmotesInfinite;
  }

  /** Re-validates the slots against what you own ({@code di_1.validate}); see {@link BadlionCosmetics#revalidateSlots}. */
  public static void validateSlots() {
    if (slots != null) slots.validate(Emotes::owns);
  }

  public static void setSlot(int n, String id) {
    EmoteModels m = models();
    if (slots != null && m != null) slots.set(n, id, Emotes::owns, m.playable);
  }

  public static void setInfinite(String id, boolean on) {
    if (slots != null) slots.setInfinite(id, on);
  }

  public static void setFavorite(String id, boolean on) {
    if (slots != null) slots.setFavorite(id, on);
  }

  /** {@code t_0.r(id)} (t_0.java:23-48): start locally and broadcast. Blank stops nothing but clears the player. */
  /**
   * Stops your own emote without sending anything, as {@code play("")} does: on an in-game account switch, where
   * Badlion would have restarted (the emote was the old account's).
   */
  public static void stopOwn() {
    EmoteController c = existing(Minecraft.getInstance().player);
    if (c != null) c.player = null;
  }

  public static void play(String id) {
    if (!BadlionConfig.emotes) return;
    Minecraft mc = Minecraft.getInstance();
    ClientPlayerEntity self = mc.player;
    EmoteModels m = models();
    if (self == null || m == null) return;
    EmoteController c = controller(self);
    if (id == null || id.isEmpty()) {
      c.player = null;
      return;
    }
    if (!m.playable.contains(id)) return;
    int cosmeticId = m.cosmeticId(id);
    EmoteDef e = m.byCosmeticId(cosmeticId);
    if (e == null) return;
    boolean inf = infinite(e.id);
    if (inf) e.setInfinite();
    else e.resetLoops();
    c.start(self, e, null);
    send(cosmeticId, inf, 0);
  }

  /** {@code ej_2.a(n, infinite, keepAlive)} (ej_2.java:95-133): 0 start, 2 keepalive, 1 stop; owned ids only. */
  static void send(int id, boolean infinite, int keepAlive) {
    SEND.execute(() -> {
      if (id == -1) {
        BadlionCosmetics.ACCOUNT.play("EMOTE", -1, new JsonObject());
        return;
      }
      if (!ownsCosmetic(id)) {
        BadlionCosmetics.LOG.info("User does not own emote: {}", id);
        return;
      }
      if (id > 0) {
        JsonObject extra = new JsonObject();
        extra.addProperty("infinite", infinite);
        extra.addProperty("running", BadlionConfig.allowRunningInEmotes);
        extra.addProperty("keepAlive", keepAlive);
        BadlionCosmetics.ACCOUNT.play("EMOTE", id, extra);
      }
    });
  }

  /**
   * A tracker message ({@code ej_2.a(UUID, int, g)}, ej_2.java:135-166), on the client thread: find the player; stop on
   * keepAlive 1, refresh on 2, else start with the message's infinite/running and tick offset.
   */
  public static void receive(UUID uuid, int cosmeticId, JsonObject extra, Float tickOffset) {
    if (!BadlionConfig.emotes) return;
    Minecraft mc = Minecraft.getInstance();
    if (mc.world == null) return;
    PlayerEntity p = mc.world.getPlayer(uuid);
    if (p == null) return;
    EmoteController c = controller(p);
    if (c == null) return;
    int keepAlive = extra != null && extra.get("keepAlive") instanceof JsonPrimitive k ? k.getAsInt() : 0;
    if (keepAlive == 1) {
      c.stop(0); // aov_0.Zg()
      return;
    }
    if (keepAlive == 2) {
      c.keepAlive();
      return;
    }
    EmoteModels m = models();
    EmoteDef e = m == null ? null : m.byCosmeticId(cosmeticId);
    if (e == null) return;
    boolean inf = extra != null && extra.get("infinite") instanceof JsonPrimitive i && i.getAsBoolean();
    if (inf) e.setInfinite();
    else e.resetLoops();
    e.supportsRunning = extra != null && extra.get("running") instanceof JsonPrimitive r && r.getAsBoolean();
    c.start(p, e, tickOffset);
  }

  /** Using an item with a hotbar item stops your emote ({@code ave.java:1972-1978}). */
  public static void onUseItem() {
    ClientPlayerEntity self = Minecraft.getInstance().player;
    if (self == null) return;
    int slot = self.inventory.selectedSlot;
    if (slot >= 0 && slot < 9 && self.inventory.items[slot] != null) {
      EmoteController c = existing(self);
      if (c != null) c.stop(0);
    }
  }

  /** Damage to your own player on the integrated server stops your emote ({@code wn.java:745}). */
  public static void onLocalDamaged() {
    ClientPlayerEntity self = Minecraft.getInstance().player;
    EmoteController c = self == null ? null : existing(self);
    if (c != null) c.stop(0);
  }

  /** Whether the player's emote is showing ({@code bet.controller.cB()}). */
  public static boolean emoting(PlayerEntity p) {
    EmoteController c = existing(p);
    return c != null && c.active();
  }
}
