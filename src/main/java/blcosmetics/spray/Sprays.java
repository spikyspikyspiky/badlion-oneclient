package blcosmetics.spray;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.account.Cosmetic;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;
import net.minecraft.world.HitResult;
import net.minecraft.util.math.BlockPos;

/**
 * The spray manager {@code aFM} (research/src/net/badlion/a/aFM.java): every catalog spray ({@code aFK}, 1.5 x 1.5
 * blocks), the one you picked from the wheel or a spray keybind, and the sprays placed in the world, at most one per
 * spray id, each for 200 ticks. While a spray is picked its ghost follows the crosshair; a left click places it
 * (sound, then {@code playCosmetic} with the spray as {@code extraData}), ESC drops it. Other players' sprays arrive as
 * Track SPRAY messages ({@code aBF.java:74-86}).
 */
public final class Sprays {
  private Sprays() {}

  /** {@code aFK}: one catalog spray. */
  public record Def(int id, String name, double width, double height) {}

  /**
   * {@code aFM.cyO}: the catalog's sprays by id. A {@code HashMap<Integer, aFK>} of ids 0-252 iterates in ascending
   * order, which is the order the Spray menu lists them in.
   */
  private static volatile Map<Integer, Def> defs = Map.of();
  /** {@code aFM.cyP}: placed sprays by spray id. */
  private static final Map<Integer, Spray> placed = new ConcurrentHashMap<>();
  /** {@code cyQ}: the picked spray; {@code cyR}: a click asked to place it. */
  private static Def picked;
  private static boolean placing;
  /** {@code cyT}: when the last click or ESC handled a spray. */
  private static long handledAt;

  /** {@code aFM.a(aCY)} (from {@code db_2}'s start-up, "spray-render"): one {@code aFK} per catalog SPRAY. */
  public static void load(Catalog catalog) {
    Map<Integer, Def> out = new java.util.TreeMap<>();
    for (Catalog.Def d : catalog.defs(CosmeticType.SPRAY)) out.put(d.cosmeticId, new Def(d.cosmeticId, d.name, 1.5, 1.5));
    defs = out;
  }

  public static Def def(int id) {
    return defs.get(id);
  }

  /** {@code bwK().keySet()}: every spray id ({@code ed_2.iU}). */
  public static Collection<Integer> ids() {
    return defs.keySet();
  }

  /** {@code aFM.X(id)}: spray 40 is everyone's; others when your list has them. */
  public static boolean owns(int id) {
    if (id == 40) return true;
    List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
    if (owned == null) return false;
    for (Cosmetic c : owned) if (c.type == CosmeticType.SPRAY && c.id == id) return true;
    return false;
  }

  /** {@code aFM.a(aFK)}: picks a spray (null drops it). */
  public static void pick(Def def) {
    placing = false;
    picked = def;
  }

  public static Def picked() {
    return picked;
  }

  /**
   * {@code aFM.bwB()} on the world-render event (bfk.java:1193-1194, before the hand): the picked spray's ghost at the
   * crosshair ({@code ar_2.cZ}) and, after a click, placing it; then every placed spray unless Disable Sprays is on.
   */
  public static void render() {
    Minecraft mc = Minecraft.getInstance();
    if (mc.world == null) return;
    if (picked == null && (!BadlionConfig.sprays || placed.isEmpty())) return; // nothing to aim or draw (stage 14)
    SprayRenderer.Blocks blocks = SprayRenderer.world(mc.world);
    SprayRenderer.Camera camera = SprayRenderer.camera();
    if (picked != null) {
      Spray aimed = aim(mc, blocks, camera);
      if (picked != null && placing) {
        if (aimed != null) place(aimed);
        else pick(null);
      }
    }
    if (!BadlionConfig.sprays || placed.isEmpty()) return;
    for (Spray s : placed.values()) {
      Def def = defs.get(s.sprayId);
      if (def != null) SprayRenderer.draw(s, def, blocks, camera);
    }
  }

  /**
   * {@code ar_2.cZ()}: the crosshair's block face, when it's a solid block inside the world border, with the ghost drawn
   * there; the spray that would be placed, or null.
   */
  private static Spray aim(Minecraft mc, SprayRenderer.Blocks blocks, SprayRenderer.Camera camera) {
    HitResult hit = mc.crosshairTarget;
    if (hit == null || hit.type != HitResult.Type.BLOCK) return null;
    BlockPos pos = hit.getPos();
    Block block = mc.world.getBlockState(pos).getBlock();
    if (block.getMaterial() == Material.AIR || !mc.world.getWorldBorder().contains(pos)) return null;
    if (!block.isSolid()) return null;
    Def def = picked;
    if (def == null) return null;
    Spray.Face side = Spray.Face.values()[hit.face.ordinal()];
    double x = hit.facePos.x, y = hit.facePos.y, z = hit.facePos.z;
    if (SprayRenderer.draw(x, y, z, side, pos.getX(), pos.getY(), pos.getZ(), def, true, blocks, camera))
      return new Spray(x, y, z, side, pos.getX(), pos.getY(), pos.getZ(), def.id());
    return null;
  }

  /** {@code aFM.a(aFL)}: drop the pick, play the sound, keep the spray for 200 ticks and send it. */
  private static void place(Spray s) {
    picked = null;
    placing = false;
    if (BadlionConfig.spraySound) sound(s);
    s.ticksToLive = 200L;
    placed.put(s.sprayId, s);
    BadlionCosmetics.LOG.info("Sending spray to server: {}", s.sprayId);
    BadlionCosmetics.ACCOUNT.play(CosmeticType.SPRAY.name(), s.sprayId, s.json());
  }

  /** {@code aFM.b(aFL)}: another player's spray (sound on the client thread, as {@code db_2.minecraft.q}). */
  public static void receive(com.google.gson.JsonElement extraData, Float tickOffset) {
    Spray s = Spray.parse(extraData);
    if (s == null) {
      BadlionCosmetics.LOG.warn("Got incomplete spray data.");
      return;
    }
    s.ticksToLive = tickOffset != null ? (long) (200.0f - tickOffset) : 200L;
    Minecraft mc = Minecraft.getInstance();
    if (BadlionConfig.spraySound) mc.executeTask(() -> sound(s));
    placed.put(s.sprayId, s);
  }

  /** {@code aom_0.n(x, y, z)}: {@code badlion.spray} at the spray, volume 1, pitch 1. */
  private static void sound(Spray s) {
    Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(SOUND, 1.0f, 1.0f, (float) s.x, (float) s.y, (float) s.z));
  }

  /** {@code new jy("badlion.spray")} (aom_0.java:175); Badlion's sounds.json maps it to {@code sounds/spray.ogg}. */
  public static final Identifier SOUND = new Identifier("badlion.spray");

  /** {@code aFM.bwF()} from {@code aCY.brY} (each client tick, not while paused): ages placed sprays. */
  public static void tick() {
    Iterator<Spray> it = placed.values().iterator();
    while (it.hasNext()) {
      Spray s = it.next();
      long left = s.ticksToLive;
      if (left <= 0L) it.remove();
      s.ticksToLive = left - 1L;
    }
  }

  /**
   * {@code aFM.bwD()} for a left click (the attack key's press event, ave.java:1971-1975): with a spray picked, the click
   * places it and doesn't attack.
   */
  public static boolean click() {
    if (picked != null) {
      handledAt = System.currentTimeMillis();
      placing = true;
      return true;
    }
    return false;
  }

  /**
   * {@code aFM.bwE()} for ESC (ym_0.java:838-841): within 500 ms of handling a click it's swallowed; with a spray picked it
   * drops the pick. Either way the pause menu doesn't open (ave.java:1803 checks {@code aA(500)} after it).
   */
  public static boolean escape() {
    long now = System.currentTimeMillis();
    if (now - handledAt < 500L) return true;
    if (picked != null) {
      handledAt = now;
      pick(null);
      return true;
    }
    return false;
  }

  /** {@code aFM.aA(ms)}: a spray was handled in the last {@code ms} (the held attack waits 500 ms, ave.java:1988). */
  public static boolean handledWithin(long ms) {
    return System.currentTimeMillis() - handledAt < ms;
  }

  /** Switched off ({@link blcosmetics.ModSwitch}): the pick and every placed spray go (client thread). */
  public static void clear() {
    dropPick();
    placed.clear();
  }

  /** ym_0.java:842-844: a world change or your own player joining a world drops the pick. */
  public static void dropPick() {
    pick(null);
  }
}
