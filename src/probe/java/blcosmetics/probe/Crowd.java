package blcosmetics.probe;

import net.minecraft.client.Minecraft;

/**
 * Test-only: the frame-time trace's players and the world opener, with no compile-time reference to the mod, so the
 * no-mod baseline can load it ({@code ParityProbe} references the mod's classes and fails verification without it).
 */
public final class Crowd {
  private Crowd() {}

  /** As {@link ParityProbe#world}. */
  static void world(String name) {
    Minecraft mc = Minecraft.getInstance();
    boolean exists = new java.io.File(mc.gameDir, "saves/" + name).isDirectory();
    net.minecraft.world.WorldSettings settings = exists ? null
        : new net.minecraft.world.WorldSettings(404L, net.minecraft.world.WorldSettings.GameMode.CREATIVE, false, false,
            net.minecraft.world.gen.WorldGeneratorType.FLAT).enableCommands();
    mc.options.pauseOnUnfocus = false;
    mc.startGame(name, name, settings);
  }

  static void chat(String text) { Minecraft.getInstance().player.sendChat(text.replace('~', ' ')); }

  static void close() { Minecraft.getInstance().openScreen(null); }

  static void perspective(int view) { Minecraft.getInstance().options.perspective = view; }

  static void hud(boolean on) { Minecraft.getInstance().options.hideGui = !on; }

  private static final java.util.List<net.minecraft.client.entity.living.player.RemoteClientPlayerEntity> crowd = new java.util.ArrayList<>();

  /**
   * {@code n} offline Badlion players for the frame-time trace: in rows of 8 from 4 blocks ahead, 1.5 apart, each
   * wearing the next of the {@code |}-separated loadouts ({@code TYPE:id,...}, "-" for none) through the lookup cache.
   * {@code crowd 0 -} removes them. Without the mod loaded they are plain players (the frame-time baseline).
   */
  public static String crowd(int n, String loadouts) throws Exception {
    Minecraft mc = Minecraft.getInstance();
    var me = mc.player;
    for (var p : crowd) mc.world.removeEntity(p);
    crowd.clear();
    String[] sets = loadouts.split("\\|");
    double r = Math.toRadians(me.yaw);
    for (int i = 0; i < n; i++) {
      java.util.UUID id = java.util.UUID.randomUUID();
      var p = new net.minecraft.client.entity.living.player.RemoteClientPlayerEntity(mc.world, new com.mojang.authlib.GameProfile(id, "Npc" + i)) {
        @Override public net.minecraft.resource.Identifier getSkinTextureLocation() { return me.getSkinTextureLocation(); }
        @Override public String getModelType() { return me.getModelType(); }
      };
      double ahead = 4 + (i / 8) * 1.5, side = (i % 8 - 3.5) * 1.5;
      double x = me.x - Math.sin(r) * ahead + Math.cos(r) * side, z = me.z + Math.cos(r) * ahead + Math.sin(r) * side;
      float facing = me.yaw + 180 + i * 25;
      p.setPositionAndAngles(x, me.y, z, facing, 0);
      p.headYaw = p.lastHeadYaw = p.bodyYaw = p.lastBodyYaw = facing;
      mc.world.forceEntity(-5000 - i, p);
      crowd.add(p);
      String ids = sets[i % sets.length];
      // without the mod (the frame-time baseline) the players stay plain
      if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("blcosmetics")) continue;
      Class<?> lookup = Class.forName("blcosmetics.net.CosmeticLookup");
      StringBuilder records = new StringBuilder();
      if (!ids.equals("-"))
        for (String c : ids.split(",")) {
          String[] tid = c.split(":");
          if (records.length() > 0) records.append(',');
          records.append("{\"i\":").append(Integer.parseInt(tid[1])).append(",\"t\":\"").append(tid[0]).append("\",\"o\":{},\"h\":{}}");
        }
      java.util.List<?> reply = (java.util.List<?>) lookup.getMethod("parse", String.class, int.class).invoke(null, "{\"d\":[{\"d\":[" + records + "]}]}", 1);
      java.lang.reflect.Method put = lookup.getDeclaredMethod("put", java.util.UUID.class, java.util.List.class);
      put.setAccessible(true);
      put.invoke(Class.forName("blcosmetics.BadlionCosmetics").getField("LOOKUP").get(null), id, reply.get(0));
    }
    return crowd.size() + " npcs";
  }


  /**
   * Stage 19 bench: gives one player a Badlion loadout in the preview spec ({@code TYPE:id[:STYLE],...}, a cape's third
   * field its cloak style, "-" for none) through the lookup cache, local-only like {@link #crowd}. {@code who}: "self" or
   * a player's UUID (the perf scene's NPCs).
   */
  public static String dress(String who, String spec) throws Exception {
    Minecraft mc = Minecraft.getInstance();
    java.util.UUID id = who.equals("self") ? mc.player.getUuid() : java.util.UUID.fromString(who);
    java.lang.reflect.Method parse = Class.forName("blcosmetics.BadlionCosmetics").getDeclaredMethod("parsePreview", String.class);
    parse.setAccessible(true);
    Object list = spec.equals("-") ? java.util.List.of() : parse.invoke(null, spec);
    Class<?> lookup = Class.forName("blcosmetics.net.CosmeticLookup");
    java.lang.reflect.Method put = lookup.getDeclaredMethod("put", java.util.UUID.class, java.util.List.class);
    put.setAccessible(true);
    put.invoke(Class.forName("blcosmetics.BadlionCosmetics").getField("LOOKUP").get(null), id, list);
    return who + " " + spec;
  }

  /**
   * Stage 19 shots: the game timer's speed (0 stops client ticks: particles, NPCs and tick-driven animation hold still
   * while frames keep drawing; 1 is normal). Through the mod's accessor, so only with the mod loaded.
   */
  public static String timer(float speed) {
    ((blcosmetics.mixin.TimerAccessor) Minecraft.getInstance()).blcosmetics$timer().tpsScale = speed;
    return "timer " + speed;
  }

  /** Stage 19 bench: one of the mod's boolean settings ({@code BadlionConfig.<field>}), in memory only (not saved). */
  public static String config(String field, String value) throws Exception {
    java.lang.reflect.Field f = Class.forName("blcosmetics.BadlionConfig").getField(field);
    f.setBoolean(null, Boolean.parseBoolean(value));
    return field + "=" + f.getBoolean(null);
  }
}
