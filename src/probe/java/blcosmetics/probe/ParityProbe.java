package blcosmetics.probe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;

/**
 * Test-only (separate jar, never in the release): the side-by-side harness calls these on the render thread through
 * ctl's {@code call blcosmetics.probe.ParityProbe <method> [args]} to set up the same singleplayer scene as in real
 * Badlion. Singleplayer only.
 */
public final class ParityProbe {
  private ParityProbe() {}

  /** Opens saves/{@code name}, creating a flat creative world with commands if it doesn't exist. */
  static void world(String name) {
    Minecraft mc = Minecraft.getInstance();
    boolean exists = new java.io.File(mc.gameDir, "saves/" + name).isDirectory();
    net.minecraft.world.WorldSettings settings = exists ? null
        : new net.minecraft.world.WorldSettings(404L, net.minecraft.world.WorldSettings.GameMode.CREATIVE, false, false,
            net.minecraft.world.gen.WorldGeneratorType.FLAT).enableCommands();
    mc.options.pauseOnUnfocus = false; // the harness drives an unfocused window
    mc.startGame(name, name, settings);
  }

  /** Leaves the world for the title screen, as the pause menu's Disconnect button does. */
  static void title() {
    Minecraft mc = Minecraft.getInstance();
    if (mc.world != null) {
      mc.world.disconnect();
      mc.setWorld(null);
    }
    mc.openScreen(new net.minecraft.client.gui.screen.menu.TitleScreen());
  }

  /**
   * Marks one of your loaded cosmetics locked, in memory only (no call is made; a locked card's toggle is forced), so
   * the menu's locked look can be compared without a lapsed Premium account.
   */
  static void lock(String type, int id) {
    for (blcosmetics.account.Cosmetic c : blcosmetics.BadlionCosmetics.ACCOUNT.owned()) {
      if (c.type.name().equals(type) && c.id == id) {
        com.google.gson.JsonObject d = c.dataCopy();
        d.addProperty("locked", true);
        c.data = d;
      }
    }
  }

  /** Sends a chat line or command as the player; '~' stands for a space (ctl splits arguments on spaces). */
  /** Opens (or closes) the survival inventory, for the inventory item-cosmetic shots (stage 6). */
  static void inventory(boolean open) {
    Minecraft mc = Minecraft.getInstance();
    if (open) mc.openScreen(new net.minecraft.client.gui.screen.game.inventory.SurvivalInventoryScreen(mc.player));
    else mc.openScreen(null);
  }

  static void chat(String text) { Minecraft.getInstance().player.sendChat(text.replace('~', ' ')); }

  /** 0 first person, 1 third person back, 2 front. */
  static void perspective(int view) { Minecraft.getInstance().options.perspective = view; }

  /** F1. */
  static void hud(boolean on) { Minecraft.getInstance().options.hideGui = !on; }

  static void fov(float fov) { Minecraft.getInstance().options.fov = fov; }

  /** Holds the player-list key, as vanilla draws Tab while it is held. */
  static void tab(boolean on) { KeyBinding.set(Minecraft.getInstance().options.playerListKey.getKeyCode(), on); }

  static void sneak(boolean on) { KeyBinding.set(Minecraft.getInstance().options.sneakKey.getKeyCode(), on); }

  /**
   * Respawns and closes the death screen. On the Air a reopened world sometimes loads your player without drawing it
   * in third person; the Lunar harness respawns after opening a world for the same reason.
   */
  static void respawn() { Minecraft.getInstance().player.respawn(); Minecraft.getInstance().openScreen(null); }

  /** Closes any screen. */
  static void close() { Minecraft.getInstance().openScreen(null); }

  private static net.minecraft.client.entity.living.player.RemoteClientPlayerEntity npc;

  /**
   * Another Badlion player, offline: a remote player {@code distance} blocks ahead of you, turned {@code yaw} degrees
   * from facing you, wearing your skin and these cosmetics ({@code TYPE:id} comma-separated, "-" for none) as a
   * HasCosmeticBulk reply would deliver them (parsed by {@code CosmeticLookup.parse}, put in the lookup cache), so the
   * receive path draws it like any other player.
   */
  static void npc(String ids, float distance, float yaw) throws Exception {
    Minecraft mc = Minecraft.getInstance();
    net.minecraft.client.entity.living.player.LocalClientPlayerEntity me = mc.player;
    if (npc != null) mc.world.removeEntity(npc);
    java.util.UUID id = java.util.UUID.randomUUID();
    npc = new net.minecraft.client.entity.living.player.RemoteClientPlayerEntity(mc.world, new com.mojang.authlib.GameProfile(id, "Npc")) {
      @Override public net.minecraft.resource.Identifier getSkinTextureLocation() { return me.getSkinTextureLocation(); }
      @Override public String getModelType() { return me.getModelType(); }
    };
    double r = Math.toRadians(me.yaw);
    float facing = me.yaw + 180 + yaw;
    npc.setPositionAndAngles(me.x - Math.sin(r) * distance, me.y, me.z + Math.cos(r) * distance, facing, 0);
    npc.headYaw = npc.lastHeadYaw = npc.bodyYaw = npc.lastBodyYaw = facing;
    npc.getSyncedData().update(10, (byte) 0x7F); // every skin part shown, as a real player's client sends them
    mc.world.forceEntity(-4242, npc);
    StringBuilder records = new StringBuilder();
    if (!ids.equals("-"))
      for (String c : ids.split(",")) {
        String[] tid = c.split(":");
        if (records.length() > 0) records.append(',');
        records.append("{\"i\":").append(Integer.parseInt(tid[1])).append(",\"t\":\"").append(tid[0]).append("\",\"o\":")
            .append(npcData != null && tid[0].equals(npcData[0]) ? npcData[1] : "{}").append(",\"h\":{}}");
      }
    java.util.List<java.util.List<blcosmetics.Equipped>> reply = blcosmetics.net.CosmeticLookup.parse("{\"d\":[{\"d\":[" + records + "]}]}", 1);
    java.lang.reflect.Method put = blcosmetics.net.CosmeticLookup.class.getDeclaredMethod("put", java.util.UUID.class, java.util.List.class);
    put.setAccessible(true);
    put.invoke(blcosmetics.BadlionCosmetics.LOOKUP, id, reply.get(0));
    System.out.println("[probe] npc wearing " + ids);
  }

  /**
   * Gives the npc a Tab entry (a {@code PlayerInfo} for its profile in the network handler's player list, found by type:
   * the only map keyed by your own UUID), or takes it away. For the Tab icon checks (stage 10).
   */
  @SuppressWarnings("unchecked")
  static String npcTab(boolean on) throws Exception {
    Object handler = Minecraft.getInstance().getNetworkHandler();
    java.util.UUID me = Minecraft.getInstance().player.getUuid();
    for (java.lang.reflect.Field f : handler.getClass().getDeclaredFields()) {
      if (!java.util.Map.class.isAssignableFrom(f.getType())) continue;
      f.setAccessible(true);
      java.util.Map<Object, Object> map = (java.util.Map<Object, Object>) f.get(handler);
      if (map == null || !map.containsKey(me)) continue;
      if (on) map.put(npc.getUuid(), new net.minecraft.client.network.PlayerInfo(npc.getGameProfile()));
      else map.remove(npc.getUuid());
      return "npc Tab entry " + (on ? "added" : "removed") + " (" + map.size() + " listed)";
    }
    return "no player list found";
  }

  /** Cosmetic data for one type of the next {@link #npc} ({@code {type, json}}), or null. */
  private static String[] npcData;

  /**
   * The npc with the BLC icon and a name tag message ({@code INSIDER_NAMETAG_MESSAGE} 1 with {@code {"message": text}},
   * '~' for spaces), for the F1 message check (audit 6 C1).
   */
  static void npcMessage(String text, float distance, float yaw) throws Exception {
    com.google.gson.JsonObject data = new com.google.gson.JsonObject();
    data.addProperty("message", text.replace('~', ' '));
    npcData = new String[] {"INSIDER_NAMETAG_MESSAGE", data.toString()};
    try {
      npc("BLC_NAMETAG_ICON:1,INSIDER_NAMETAG_MESSAGE:1", distance, yaw);
    } finally {
      npcData = null;
    }
  }

  /** An emote's own bind ({@code ItemBinds.EMOTE}), as the Auto Keybind field sets it ({@code emoteBind default 34}). */
  static String emoteBind(String id, int code) {
    blcosmetics.ui.ItemBinds.EMOTE.set(id, code == 0 ? blcosmetics.ui.ItemBinds.Bind.NONE : new blcosmetics.ui.ItemBinds.Bind(code, false, false, false));
    return id + " -> " + blcosmetics.ui.ItemBinds.EMOTE.get(id).name();
  }

  /** Stops your emote ({@code Emotes.play("")}). */
  static void stopEmote() { blcosmetics.emote.Emotes.play(""); }

  /** Whether your emote plays, the chat field's text (when chat is open) and the text-field flag. */
  static String emoteState() {
    Minecraft mc = Minecraft.getInstance();
    var c = blcosmetics.emote.Emotes.existing(mc.player);
    String chat = "-";
    if (mc.screen instanceof net.minecraft.client.gui.screen.game.ChatScreen screen) {
      for (Class<?> k = screen.getClass(); k != null && chat.equals("-"); k = k.getSuperclass())
        for (java.lang.reflect.Field f : k.getDeclaredFields())
          if (f.getType() == net.minecraft.client.gui.widget.TextFieldWidget.class) {
            try {
              f.setAccessible(true);
              chat = "'" + ((net.minecraft.client.gui.widget.TextFieldWidget) f.get(screen)).getText() + "'";
            } catch (ReflectiveOperationException e) {
              chat = e.toString();
            }
            break;
          }
    }
    var slots = blcosmetics.emote.Emotes.slots();
    return "emoting=" + (c != null && c.active()) + " chat=" + chat + " textFocused=" + blcosmetics.ui.ItemBinds.textFocused
        + " emoteSlots=" + (slots == null ? "-" : slots.count() + ":" + slots.slot(0)) + "; " + state();
  }

  /**
   * Lunar's cloak on {@code who} ("npc" or "self") as a cloth cloak: its {@code Equipped.settings} replaced by
   * {@code CosmeticSettings.read({clothCloak: true})} (what a push with that metadata gives), and Show Cloth Cloaks on,
   * in memory only (the Lunar mod's classes and config file aren't changed).
   */
  static String lunarCloth(String who) throws Exception {
    ClassLoader cl = ParityProbe.class.getClassLoader();
    java.util.UUID id = who.equals("npc") ? npc.getUuid() : Minecraft.getInstance().player.getUuid();
    Class<?> viewer = Class.forName("lunarviewer.Viewer", true, cl), settings = Class.forName("lunarviewer.CosmeticSettings", true, cl),
        equipped = Class.forName("lunarviewer.Equipped", true, cl), config = Class.forName("lunarviewer.LunarConfig", true, cl);
    config.getField("showClothCloaks").setBoolean(null, true);
    java.lang.reflect.Method read = settings.getDeclaredMethod("read", java.util.Map.class);
    read.setAccessible(true);
    Object cloth = read.invoke(null, java.util.Map.of("clothCloak", true));
    java.lang.reflect.Field all = viewer.getDeclaredField("cosmetics"), set = equipped.getDeclaredField("settings");
    all.setAccessible(true);
    set.setAccessible(true);
    java.util.List<?> worn = (java.util.List<?>) ((java.util.Map<?, ?>) all.get(null)).get(id);
    int n = 0;
    if (worn != null) for (Object e : worn) { set.set(e, cloth); n++; }
    return "cloth settings on " + n + " Lunar items of " + who;
  }

  /** Lunar's Locker "picking" flag ({@code LockerPreview.picking}), in memory: {@code Hooks.customCape} is then true for everyone. */
  static String lockerPicking(boolean on) throws Exception {
    java.lang.reflect.Field f = Class.forName("lunarviewer.LockerPreview", true, ParityProbe.class.getClassLoader()).getDeclaredField("picking");
    f.setAccessible(true);
    f.setBoolean(null, on);
    return "picking=" + on;
  }

  /** For the npc and you: Lunar's {@code Hooks.customCape} (the old rule's input) and the one-cape rule's decision now. */
  static String capeRule() throws Exception {
    java.lang.reflect.Method custom = Class.forName("lunarviewer.Hooks", true, ParityProbe.class.getClassLoader())
        .getMethod("customCape", net.minecraft.entity.Entity.class);
    StringBuilder out = new StringBuilder();
    for (net.minecraft.entity.Entity e : new net.minecraft.entity.Entity[] {npc, Minecraft.getInstance().player})
      if (e != null) out.append(e == npc ? "npc" : "self").append(": customCape=").append(custom.invoke(null, e))
          .append(" lunarCape=").append(blcosmetics.LunarInterop.lunarCape(e))
          .append(" spectator=").append(((net.minecraft.entity.living.player.PlayerEntity) e).isSpectator()).append("; ");
    return out.toString();
  }

  /** The average RGBA of each mip level of a cosmetic's mipmapped texture (the name tag icon's), read back from GL. */
  static String mips(String type, int id) {
    var def = blcosmetics.BadlionCosmetics.catalog().def(blcosmetics.CosmeticType.parse(type), id);
    if (def == null) return "no def";
    var frames = blcosmetics.BadlionCosmetics.binder().textures().get(blcosmetics.render.Binder.basePath(def), def.linear(), true);
    if (frames == null) return "not ready";
    int before = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
    org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, frames.ids()[0]);
    StringBuilder out = new StringBuilder("min=" + org.lwjgl.opengl.GL11.glGetTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER));
    for (int level = 0; level <= 6; level++) {
      int w = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, level, org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
      int h = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, level, org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
      if (w <= 0 || h <= 0) break;
      java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
      org.lwjgl.opengl.GL11.glGetTexImage(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, level, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
      long[] sum = new long[4];
      for (int i = 0; i < w * h * 4; i++) sum[i % 4] += px.get(i) & 0xFF;
      long n = (long) w * h;
      out.append(" L").append(level).append(' ').append(w).append('x').append(h).append(" avg=")
          .append(sum[0] / n).append(',').append(sum[1] / n).append(',').append(sum[2] / n).append(',').append(sum[3] / n);
    }
    org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, before);
    return out.toString();
  }

  /** {@link Crowd#crowd}, kept here for the usual probe calls. */
  static String crowd(int n, String loadouts) throws Exception {
    return Crowd.crowd(n, loadouts);
  }

  /** Attack's key code, in memory only ({@code attack -100} is the left button, the default). */
  static String attack(int code) {
    var k = Minecraft.getInstance().options.attackKey;
    k.setKeyCode(code);
    net.minecraft.client.options.KeyBinding.resetMapping();
    return "attack=" + k.getKeyCode();
  }

  /** The picked spray's id, or none (the ghost's state). */
  static String picked() {
    try {
      java.lang.reflect.Field f = blcosmetics.spray.Sprays.class.getDeclaredField("picked");
      f.setAccessible(true);
      Object d = f.get(null);
      return "picked=" + (d == null ? "none" : d.toString()) + "; " + state();
    } catch (ReflectiveOperationException e) {
      return e.toString();
    }
  }

  /** A spray's own bind ({@code ItemBinds}), set as the menu's Auto Keybind field would ({@code sprayBind 40 50}; 0 clears). */
  static String sprayBind(String id, int code) {
    blcosmetics.ui.ItemBinds.SPRAY.set(id, code == 0 ? blcosmetics.ui.ItemBinds.Bind.NONE : new blcosmetics.ui.ItemBinds.Bind(code, false, false, false));
    return id + " -> " + blcosmetics.ui.ItemBinds.SPRAY.get(id).name();
  }

  /**
   * The npc ({@link #npc}) with Badlion cosmetics, plus Lunar cosmetics ({@code lunarIds}, Lunar catalog ids) and a Lunar
   * logo as the Lunar mod's own cosmetics push would deliver them ({@code lunarviewer.Viewer.acceptCosmetics} and
   * {@code Viewer.logos}, called reflectively: the Lunar mod isn't changed). For the coexistence check.
   */
  static String both(String badlionIds, String lunarIds, float distance, float yaw) throws Exception {
    npc(badlionIds, distance, yaw);
    return lunar(npc.getUuid(), lunarIds);
  }

  /** The probe npc's UUID, for other mods' probes to dress it. */
  static String npcId() {
    return String.valueOf(npc.getUuid());
  }

  /** The wheel and menu binds' keys, and the other OneConfig binds on the same key ({@code KeybindManager.findConflicts}). */
  static String wheelBinds() {
    StringBuilder b = new StringBuilder();
    var binds = new org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind[] {blcosmetics.BadlionConfig.wheelKey,
        blcosmetics.BadlionConfig.sprayWheelKey, blcosmetics.BadlionConfig.menuKey, blcosmetics.BadlionConfig.sprayMenuKey};
    for (var k : binds) {
      b.append(k.getName()).append('=').append(k.displayName()).append(" shared with [");
      for (var c : org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindManager.findConflicts(k))
        if (c != k) b.append(c.getCategory()).append(": ").append(c.getName()).append("; ");
      b.append("] ");
    }
    return b.toString();
  }

  /** Your own player with Lunar cosmetics and logo (the same push as {@link #both}). */
  static String lunarSelf(String lunarIds) throws Exception {
    return lunar(Minecraft.getInstance().player.getUuid(), lunarIds);
  }

  private static String lunar(java.util.UUID id, String lunarIds) throws Exception {
    ClassLoader cl = ParityProbe.class.getClassLoader();
    Class<?> proto = Class.forName("lunarviewer.Proto", true, cl), writer = Class.forName("lunarviewer.Proto$Writer", true, cl);
    java.lang.reflect.Method write = proto.getMethod("write"), uuid = proto.getMethod("uuid", java.util.UUID.class),
        bytes = writer.getMethod("bytes", int.class, byte[].class), number = writer.getMethod("number", int.class, long.class),
        build = writer.getMethod("build"), parse = proto.getMethod("parse", byte[].class);
    Object colour = build.invoke(number.invoke(write.invoke(null), 1, 0x3fa9f5L));
    Object zero = build.invoke(number.invoke(write.invoke(null), 1, 0L));
    Object push = number.invoke(bytes.invoke(bytes.invoke(bytes.invoke(write.invoke(null), 1, uuid.invoke(null, id)), 2, colour), 4, zero), 7, 1L);
    if (!lunarIds.equals("-")) for (String c : lunarIds.split(","))
      bytes.invoke(push, 6, build.invoke(bytes.invoke(number.invoke(write.invoke(null), 1, Long.parseLong(c)), 2, new byte[0])));
    Class<?> viewer = Class.forName("lunarviewer.Viewer", true, cl);
    java.lang.reflect.Method accept = viewer.getDeclaredMethod("acceptCosmetics", proto);
    accept.setAccessible(true);
    accept.invoke(null, parse.invoke(null, build.invoke(push)));
    Class<?> logo = Class.forName("lunarviewer.Badges$Logo", true, cl);
    java.lang.reflect.Constructor<?> lc = logo.getDeclaredConstructor(int.class, int.class, int.class, boolean.class);
    lc.setAccessible(true);
    java.lang.reflect.Field logos = viewer.getDeclaredField("logos");
    logos.setAccessible(true);
    @SuppressWarnings("unchecked") java.util.Map<java.util.UUID, Object> map = (java.util.Map<java.util.UUID, Object>) logos.get(null);
    map.put(id, lc.newInstance(0x3fa9f5, 0, 1, false));
    return "lunar " + lunarIds + " + logo on " + id;
  }

  /** The npc plays emote {@code cosmeticId} as a Track EMOTE message from Badlion would arrive (0 or -1 stops it). */
  static void npcEmote(int cosmeticId) throws Exception {
    emoteOn(String.valueOf(npc.getUuid()), cosmeticId);
  }

  /**
   * The player with this UUID (yours, a probe npc, another mod's probe npc) plays Badlion emote {@code cosmeticId}, as
   * a Track EMOTE message from Badlion would arrive (0 or -1 stops it). Local only: nothing is sent, signed in or not.
   */
  static void emoteOn(String uuid, int cosmeticId) throws Exception {
    String message = "{\"uuid\":\"" + uuid + "\",\"cosmeticType\":\"EMOTE\",\"cosmeticId\":" + cosmeticId + "}";
    java.lang.reflect.Method handle = blcosmetics.net.PlayerTracker.class.getDeclaredMethod("handle", String.class);
    handle.setAccessible(true);
    handle.invoke(blcosmetics.BadlionCosmetics.TRACKER, message); // queued; dispatched on the client thread next frame
  }

  /** Badlion emotes whose name matches {@code regex} (case-insensitive), as "id name; …". */
  static String emotes(String regex) {
    java.util.regex.Pattern p = java.util.regex.Pattern.compile(regex.replace('~', ' '), java.util.regex.Pattern.CASE_INSENSITIVE);
    StringBuilder b = new StringBuilder();
    for (blcosmetics.Catalog.Def d : blcosmetics.BadlionCosmetics.catalog().defs(blcosmetics.CosmeticType.EMOTE))
      if (d.name != null && p.matcher(d.name).find()) b.append(d.cosmeticId).append(' ').append(d.name).append("; ");
    return b.toString();
  }

  /** Dresses the probe npc in Dawn cosmetics (slugs comma-separated, "-" none; "list" lists the catalog), as Dawn's probe does. */
  static String dawnNpc(String slugs) throws Exception {
    ClassLoader cl = ParityProbe.class.getClassLoader();
    java.lang.reflect.Field f = Class.forName("dawncosmetics.DawnCosmetics", true, cl).getDeclaredField("backend");
    f.setAccessible(true);
    Object backend = f.get(null);
    java.lang.reflect.Field cf = backend.getClass().getDeclaredField("cosmetics");
    cf.setAccessible(true);
    Object cosmetics = cf.get(backend);
    if (slugs.equals("list")) {
      Object catalog = cosmetics.getClass().getMethod("catalog").invoke(cosmetics);
      return String.valueOf(catalog.getClass().getMethod("items").invoke(catalog));
    }
    java.util.List<String> list = slugs.equals("-") ? java.util.List.of() : java.util.Arrays.asList(slugs.split(","));
    cosmetics.getClass().getMethod("put", java.util.UUID.class, boolean.class, java.util.Collection.class).invoke(cosmetics, npc.getUuid(), true, list);
    return "npc wears Dawn " + cosmetics.getClass().getMethod("equipped", java.util.UUID.class, boolean.class).invoke(cosmetics, npc.getUuid(), false);
  }

  /** Puts a helmet on (or clears the head slot) client-side through a command, for hat-with-helmet checks. */
  static void helmet(boolean on) {
    chat(on ? "/replaceitem~entity~@p~slot.armor.head~minecraft:iron_helmet" : "/replaceitem~entity~@p~slot.armor.head~minecraft:air");
  }

  /** PolyNametag's "Show own nametag", in memory only (not saved), so your own nametag shows in F5. */
  static void ownNametag(boolean on) throws ReflectiveOperationException {
    Class.forName("org.polyfrost.polynametag.client.PolyNametagConfig").getMethod("setShowOwnNametag", boolean.class).invoke(null, on);
  }

  /** Plays one of your emotes by its id (as the wheel does; sends PlayCosmetic when signed in). */
  static String playEmote(String id) {
    blcosmetics.emote.Emotes.play(id);
    return emoting() ? "emoting " + id : "not emoting";
  }

  /** Logs the scene state. */
  static String state() {
    Minecraft mc = Minecraft.getInstance();
    var p = mc.player;
    return "perspective=" + mc.options.perspective + " fov=" + mc.options.fov + " screen="
        + (mc.screen == null ? null : mc.screen.getClass().getSimpleName())
        + (p == null ? "" : " pos=" + p.x + "," + p.y + "," + p.z + " yaw=" + p.yaw + " pitch=" + p.pitch
            + " invisible=" + p.isInvisible() + " camera=" + (mc.getCamera() == p ? "player" : String.valueOf(mc.getCamera())));
  }

  /** The mod's F3 line. */
  static String debug() { return blcosmetics.BadlionCosmetics.debugLine(); }

  /** F3 on or off at GUI scale {@code scale} (0 = auto), in memory only: for the F3 layout shots. */
  static void f3(boolean on, int scale) {
    Minecraft mc = Minecraft.getInstance();
    mc.options.debugEnabled = on;
    mc.options.guiScale = scale;
  }

  /**
   * Reads a cosmetic's texture back from GL: {@code tex CAPE 2} -> path, ids, level-0 size, min filter, and the average
   * RGBA of frame 0, to tell a bad upload from a bad bind.
   */
  static String tex(String type, int id) {
    var def = blcosmetics.BadlionCosmetics.catalog().def(blcosmetics.CosmeticType.parse(type), id);
    if (def == null) return "no def";
    String path = blcosmetics.render.Binder.basePath(def);
    var frames = blcosmetics.BadlionCosmetics.binder().textures().get(path, def.linear(), false);
    if (frames == null) return path + ": not ready";
    int gl = frames.ids()[0];
    int before = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
    org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, gl);
    int w = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
    int h = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
    int min = org.lwjgl.opengl.GL11.glGetTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER);
    long[] sum = new long[4];
    if (w > 0 && h > 0) {
      java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
      org.lwjgl.opengl.GL11.glGetTexImage(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
      for (int i = 0; i < w * h * 4; i++) sum[i % 4] += px.get(i) & 0xFF;
    }
    org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, before);
    long n = Math.max(1, (long) w * h);
    return path + " ids=" + java.util.Arrays.toString(frames.ids()) + " frames " + frames.width() + "x" + frames.height()
        + " gl " + w + "x" + h + " min=" + min + " avg=" + sum[0] / n + "," + sum[1] / n + "," + sum[2] / n + "," + sum[3] / n
        + " boundBefore=" + before + " unit=" + org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
  }

  /**
   * Presses or releases a bind's key the way a real key press reaches OneConfig: a {@code KeyInputEvent} for the bound
   * key code posted to OneConfig's event bus, whose KeybindManager matches it against every bind on the next tick end
   * and runs the action ({@code key wheel true}, then {@code key wheel false}). {@code which}: wheel, menu, emote1..6,
   * sprayWheel, sprayMenu, spray1..6.
   */
  static String key(String which, boolean down) {
    org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind b = switch (which) {
      case "wheel" -> blcosmetics.BadlionConfig.wheelKey;
      case "menu" -> blcosmetics.BadlionConfig.menuKey;
      case "sprayWheel" -> blcosmetics.BadlionConfig.sprayWheelKey;
      case "sprayMenu" -> blcosmetics.BadlionConfig.sprayMenuKey;
      default -> which.startsWith("spray") ? blcosmetics.BadlionConfig.spraySlotKeys()[Integer.parseInt(which.substring(5)) - 1]
          : blcosmetics.BadlionConfig.slotKeys()[Integer.parseInt(which.substring(5)) - 1];
    };
    int code = b.getBoundCode();
    org.polyfrost.oneconfig.api.event.v1.EventManager.INSTANCE.post(
        new org.polyfrost.oneconfig.api.event.v1.events.KeyInputEvent(code, '\0', down ? 1 : 0));
    return which + " code=" + code + " (" + b.displayName() + ") posted " + (down ? "down" : "up") + "; " + state();
  }

  /**
   * Adds cosmetics to your own list in memory only (no call is sent), to open their cards' settings popups:
   * {@code own BANDANA:3,SHIELD:1,...}. The menu's toggles and popups would send calls for them: the harness only opens
   * popups and closes them unchanged.
   */
  @SuppressWarnings("unchecked")
  static String own(String spec) throws ReflectiveOperationException {
    var acc = blcosmetics.BadlionCosmetics.ACCOUNT;
    java.lang.reflect.Field owned = acc.getClass().getDeclaredField("owned");
    owned.setAccessible(true);
    java.util.List<blcosmetics.account.Cosmetic> now = (java.util.List<blcosmetics.account.Cosmetic>) owned.get(acc);
    java.util.List<blcosmetics.account.Cosmetic> list = now == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(now);
    for (String part : spec.split(",")) {
      String[] tid = part.split(":");
      list.add(new blcosmetics.account.Cosmetic(Integer.parseInt(tid[1]), blcosmetics.CosmeticType.parse(tid[0]), new com.google.gson.JsonObject(),
          null, null, false, 0, null, 0, 0, null));
    }
    owned.set(acc, list);
    java.lang.reflect.Method changed = acc.getClass().getDeclaredMethod("changed");
    changed.setAccessible(true);
    changed.invoke(acc);
    return list.size() + " owned";
  }

  /**
   * The shape of the signed-in JWT, never its content: the number of dot-separated parts, each part's length, the JSON
   * keys of the parts that decode as JSON, and exp - iat / exp - now in seconds when those claims exist.
   */
  static String jwtShape() {
    var id = blcosmetics.BadlionCosmetics.ACCOUNT.identity();
    if (id == null) return "no identity";
    String[] parts = id.jwt().split("\\.");
    StringBuilder out = new StringBuilder(parts.length + " parts, lengths");
    for (String p : parts) out.append(' ').append(p.length());
    for (int i = 0; i < parts.length; i++) {
      try {
        var o = com.google.gson.JsonParser.parseString(new String(java.util.Base64.getUrlDecoder().decode(parts[i]), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        out.append("; part ").append(i).append(" keys ").append(o.keySet());
        if (o.has("exp")) {
          long exp = o.get("exp").getAsLong();
          out.append(" exp-now=").append(exp - System.currentTimeMillis() / 1000);
          if (o.has("iat")) out.append(" exp-iat=").append(exp - o.get("iat").getAsLong());
        }
      } catch (RuntimeException notJson) {
        out.append("; part ").append(i).append(" not JSON (").append(notJson.getClass().getSimpleName()).append(')');
      }
    }
    return out.toString();
  }

  /** The Argentum capture counts (with -Dblcosmetics.argentumCheck=true). */
  static String argentum() { return blcosmetics.render.ArgentumCheck.report(); }

  /** Drops the identity (as a refresh that gave up does): nothing more can be sent; the lists stay. */
  static void signout() { blcosmetics.BadlionCosmetics.ACCOUNT.signOut(); }

  /** Opens the cosmetics menu on Your Cosmetics (true) or the Store (false). */
  static void cosmetics(boolean yours) { Minecraft.getInstance().openScreen(new blcosmetics.ui.CosmeticsScreen(!yours)); }

  /** Shows Badlion's warning notification. */
  static void toast() { blcosmetics.ui.Toasts.warning("Cosmetics", "Please wait a bit before doing this again!"); }

  /**
   * Stage 11: asks Badlion's version service (CheckForBundleUpdateV4) with the signed-in identity, on a thread of its
   * own, with the fields given as {@code field=value,...} (others empty), and logs only
   * the reply's flags and which fields it has (no reply values beyond booleans; never the JWT).
   */
  static void versions(String variant) {
    Thread t = new Thread(() -> {
      try {
        blcosmetics.net.BadlionApi.Identity id = blcosmetics.BadlionCosmetics.SIGN_IN.identity();
        com.google.gson.JsonObject r = new com.google.gson.JsonObject();
        for (String k : new String[] {"uuid", "jwt", "jarHash", "blcJarSuperHash", "blcOptifineJarSuperHash", "mcVersion", "buildType", "optifineSuperHash", "launcherVersion"})
          r.addProperty(k, "");
        r.addProperty("mcVersion", "1.8.9");
        r.addProperty("buildType", "PRODUCTION4");
        r.addProperty("launcherVersion", "4.5.13");
        for (String kv : variant.split(",")) { // field=value pairs, e.g. jarHash=3870...
          String[] p = kv.split("=", 2);
          if (p.length == 2) r.addProperty(p[0], p[1]);
        }
        String sealed = blcosmetics.BadlionCosmetics.API.call("versionservice.MinecraftPatcherService/CheckForBundleUpdateV4", id, r);
        javax.crypto.Cipher aes = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
        aes.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(
            java.util.HexFormat.of().parseHex("CE4DA329622C0FA7CDD2FB6777D8E227F7CAF20ABD911F8FAEE4F5B9AD6F5D3F"), "AES"));
        com.google.gson.JsonObject reply = new com.google.gson.JsonParser().parse(new String(aes.doFinal(java.util.Base64.getDecoder().decode(sealed.trim())),
            java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        StringBuilder out = new StringBuilder();
        for (var e : reply.entrySet())
          out.append(e.getKey()).append(e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isBoolean() ? "=" + e.getValue() : "").append(' ');
        blcosmetics.BadlionCosmetics.LOG.info("[probe] version service ({}): {}", variant, out);
      } catch (Exception e) {
        blcosmetics.BadlionCosmetics.LOG.warn("[probe] version service ({}) failed: {}", variant, e.toString());
      }
    }, "probe versions");
    t.setDaemon(true);
    t.start();
  }

  // ---- Stage 12: in-game account switch, the way OneClient's switcher (Poly+ AccountSwitch.apply) does it ----

  /** The session before the first switch, restored by {@link #restoreAccount}. */
  private static volatile net.minecraft.client.Session original;

  /**
   * Switches the running game to another OneClient account: its Minecraft token comes from the harness's stdin
   * ({@code ctl.StdinMain.ACCOUNTS}, minted on another machine) or, on a machine with OneClient's {@code auth.json},
   * is minted here from the stored refresh token (nothing is printed or written). The session is then replaced by
   * Poly+'s own {@code AccountSwitch.apply} (OneClient's in-game switcher: profile properties fetched, the session set
   * on the client thread, Poly+'s own refresh), without saving the selected account. Without Poly+ the session is set
   * directly. Runs on its own thread; the log says "[probe] switched account to NAME".
   */
  static void switchAccount(String name) {
    Thread t = new Thread(() -> switchNow(name), "probe account switch");
    t.setDaemon(true);
    t.start();
  }

  /** Puts the original account back the same way (Poly+'s switch with the original session's token). */
  static void restoreAccount() {
    Thread t = new Thread(ParityProbe::restoreNow, "probe account restore");
    t.setDaemon(true);
    t.start();
  }

  /** {@code name}, then back to the original after {@code ms}: two switches within a few seconds (scenario d). */
  static void switchAndBack(String name, int ms) {
    Thread t = new Thread(() -> {
      switchNow(name);
      try {
        Thread.sleep(ms);
      } catch (InterruptedException e) {
        return;
      }
      restoreNow();
    }, "probe account switch and back");
    t.setDaemon(true);
    t.start();
  }

  private static void switchNow(String name) {
    try {
      String[] account = token(name); // {uuid, token}
      net.minecraft.client.Session now = Minecraft.getInstance().getSession();
      if (original == null) original = now;
      apply(name, account[0], account[1]);
    } catch (Throwable failed) {
      System.out.println("[probe] account switch failed: " + failed.getClass().getSimpleName() + " " + failed.getMessage());
    }
  }

  private static void restoreNow() {
    net.minecraft.client.Session s = original;
    if (s == null) {
      System.out.println("[probe] nothing to restore");
      return;
    }
    try {
      apply(s.getUsername(), s.getProfile().getId().toString(), s.getAccessToken());
      original = null;
    } catch (Throwable failed) {
      System.out.println("[probe] account restore failed: " + failed.getClass().getSimpleName() + " " + failed.getMessage());
    }
  }

  private static void apply(String name, String uuid, String token) throws Exception {
    long start = System.currentTimeMillis();
    try {
      Class<?> stored = Class.forName("org.polyfrost.polyplus.client.launcher.LauncherAccountStore$StoredAccount");
      Object account = stored.getConstructor(String.class, String.class, String.class, String.class, String.class, String.class)
          .newInstance(uuid, name, token, "", "", "microsoft");
      Class<?> sw = Class.forName("org.polyfrost.polyplus.client.launcher.AccountSwitch");
      Object ok = sw.getMethod("apply", stored).invoke(sw.getField("INSTANCE").get(null), account);
      System.out.println("[probe] switched account to " + name + " via Poly+ AccountSwitch.apply: " + ok + " ("
          + (System.currentTimeMillis() - start) + " ms)");
    } catch (ClassNotFoundException | NoSuchMethodException noPolyPlus) {
      Minecraft mc = Minecraft.getInstance();
      net.minecraft.client.Session session = new net.minecraft.client.Session(name, uuid.replace("-", ""), token, "mojang");
      java.util.concurrent.CompletableFuture<Void> set = new java.util.concurrent.CompletableFuture<>();
      mc.executeTask(() -> {
        setSession(session);
        set.complete(null);
      });
      set.get();
      System.out.println("[probe] switched account to " + name + " directly (no Poly+)");
    }
  }

  /** Minecraft's session field is final: set through Unsafe (only without Poly+). */
  private static void setSession(net.minecraft.client.Session session) {
    try {
      java.lang.reflect.Field field = null;
      for (java.lang.reflect.Field f : Minecraft.class.getDeclaredFields())
        if (f.getType() == net.minecraft.client.Session.class) field = f;
      java.lang.reflect.Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
      unsafe.putObject(Minecraft.getInstance(), unsafe.objectFieldOffset(field), session);
    } catch (ReflectiveOperationException failed) {
      throw new IllegalStateException(failed);
    }
  }

  /** {uuid, token} for a OneClient account: from the harness's stdin if it passed one, else minted from auth.json. */
  private static String[] token(String name) throws Exception {
    try {
      @SuppressWarnings("unchecked")
      java.util.Map<String, String[]> piped = (java.util.Map<String, String[]>) ClassLoader.getSystemClassLoader()
          .loadClass("ctl.StdinMain").getField("ACCOUNTS").get(null);
      String[] a = piped.get(name);
      if (a != null) return a;
    } catch (ClassNotFoundException notPiped) {
      // a test machine: mint below
    }
    return mint(name);
  }

  /** Refresh token -> Xbox Live -> XSTS -> Minecraft, as the harness's mc_token.py (OneClient's app id). */
  private static String[] mint(String name) throws Exception {
    java.nio.file.Path auth = java.nio.file.Paths.get(System.getProperty("user.home"),
        "Library/Application Support/Polyfrost/OneClient/auth.json");
    com.google.gson.JsonObject users = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(auth))
        .getAsJsonObject().getAsJsonObject("users");
    com.google.gson.JsonObject user = null;
    for (var e : users.entrySet())
      if (e.getValue().getAsJsonObject().get("username").getAsString().equals(name)) user = e.getValue().getAsJsonObject();
    if (user == null) throw new java.io.IOException("no such account");
    String form = "client_id=9419b7ee-1448-4d1b-b52a-550d8f36ab56&grant_type=refresh_token&scope="
        + java.net.URLEncoder.encode("XboxLive.signin XboxLive.offline_access", "UTF-8")
        + "&refresh_token=" + java.net.URLEncoder.encode(user.get("refresh_token").getAsString(), "UTF-8");
    String ms = post("https://login.microsoftonline.com/consumers/oauth2/v2.0/token", form, true).get("access_token").getAsString();
    com.google.gson.JsonObject xbl = post("https://user.auth.xboxlive.com/user/authenticate",
        "{\"Properties\":{\"AuthMethod\":\"RPS\",\"SiteName\":\"user.auth.xboxlive.com\",\"RpsTicket\":\"d=" + ms
            + "\"},\"RelyingParty\":\"http://auth.xboxlive.com\",\"TokenType\":\"JWT\"}", false);
    String uhs = xbl.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();
    com.google.gson.JsonObject xsts = post("https://xsts.auth.xboxlive.com/xsts/authorize",
        "{\"Properties\":{\"SandboxId\":\"RETAIL\",\"UserTokens\":[\"" + xbl.get("Token").getAsString()
            + "\"]},\"RelyingParty\":\"rp://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}", false);
    String token = post("https://api.minecraftservices.com/authentication/login_with_xbox",
        "{\"identityToken\":\"XBL3.0 x=" + uhs + ";" + xsts.get("Token").getAsString() + "\"}", false)
        .get("access_token").getAsString();
    return new String[] {user.get("id").getAsString(), token};
  }

  private static com.google.gson.JsonObject post(String url, String body, boolean form) throws java.io.IOException {
    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
    c.setRequestMethod("POST");
    c.setDoOutput(true);
    c.setConnectTimeout(20000);
    c.setReadTimeout(20000);
    c.setRequestProperty("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json");
    c.setRequestProperty("Accept", "application/json");
    c.getOutputStream().write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    if (c.getResponseCode() / 100 != 2) throw new java.io.IOException("HTTP " + c.getResponseCode());
    try (java.io.InputStream in = c.getInputStream()) {
      return com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    }
  }

  /**
   * The account-dependent state in one line: session name, the mod's account and identity (UUID prefixes only), the
   * owned/active counts, store size, the runtime emote and spray slots, the playing emote, the open screen, the
   * sign-in, lookup and tracker status. Never a token.
   */
  static String accountState() {
    Minecraft mc = Minecraft.getInstance();
    var acc = blcosmetics.BadlionCosmetics.ACCOUNT;
    var id = acc.identity();
    var owned = acc.owned();
    var store = acc.store();
    java.util.UUID self = blcosmetics.BadlionCosmetics.self();
    var eq = acc.equipped(self);
    String player = mc.player == null ? "none" : mc.player.getUuid().toString().substring(0, 8);
    return "session=" + mc.getSession().getUsername() + " self=" + (self == null ? null : self.toString().substring(0, 8))
        + " player=" + player + " identity=" + (id == null ? null : id.uuid().toString().substring(0, 8))
        + " owned=" + (owned == null ? null : owned.size() - 1 + "/" + owned.stream().filter(c -> c.active).count())
        + " equipped=" + (eq == null ? null : eq.size()) + " store=" + (store == null ? null : store.size())
        + " version=" + acc.version() + " emoting=" + emoting() + " emoteSlots=" + emoteSlots() + " sprays=" + spraySlots()
        + " screen=" + (mc.screen == null ? null : mc.screen.getClass().getSimpleName())
        + " | " + blcosmetics.BadlionCosmetics.debugLine();
  }

  private static boolean emoting() {
    var c = blcosmetics.emote.Emotes.existing(Minecraft.getInstance().player);
    return c != null && c.active();
  }

  private static String emoteSlots() {
    var slots = blcosmetics.emote.Emotes.slots();
    if (slots == null) return "-";
    StringBuilder b = new StringBuilder("[");
    for (int i = 0; i < slots.count(); i++) b.append(i == 0 ? "" : ",").append(slots.slot(i));
    return b.append(']').toString();
  }

  private static String spraySlots() {
    var s = blcosmetics.spray.SpraySlots.get();
    if (s == null) return "none";
    try {
      java.lang.reflect.Field f = s.getClass().getDeclaredField("runtime");
      f.setAccessible(true);
      Object v = f.get(s);
      return v instanceof Object[] a ? java.util.Arrays.deepToString(a) : String.valueOf(v);
    } catch (ReflectiveOperationException e) {
      return "?";
    }
  }

  /**
   * Writes your loaded Badlion cosmetics (the sign-in's AvailableCosmeticsPlain reply as parsed, without the appended
   * BLC icon) to {@code path} as {@code {"cosmetics":[{cosmeticId, cosmeticType, active, cosmeticData, globalData,
   * sourceData}]}}, sorted, for the account snapshot. No token, nothing sent.
   */
  static String ownDump(String path) throws java.io.IOException {
    var owned = blcosmetics.BadlionCosmetics.ACCOUNT.owned();
    if (owned == null) return "not loaded";
    java.util.List<com.google.gson.JsonObject> out = new java.util.ArrayList<>();
    for (var c : owned.subList(0, owned.size() - 1)) { // the last is the BLC icon Account.load appends
      com.google.gson.JsonObject o = new com.google.gson.JsonObject();
      o.addProperty("cosmeticId", c.id);
      o.addProperty("cosmeticType", c.type.name());
      o.addProperty("active", c.active);
      if (c.data != null) o.add("cosmeticData", c.data);
      if (c.global != null) o.add("globalData", c.global);
      o.addProperty("source", c.source());
      out.add(o);
    }
    out.sort(java.util.Comparator.comparing(o -> o.get("cosmeticType").getAsString() + ":" + o.get("cosmeticId").getAsInt()));
    com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
    out.forEach(arr::add);
    com.google.gson.JsonObject root = new com.google.gson.JsonObject();
    root.addProperty("account", Minecraft.getInstance().getSession().getUsername());
    root.add("cosmetics", arr);
    java.nio.file.Files.writeString(java.nio.file.Path.of(path), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root));
    return out.size() + " owned written";
  }
}
