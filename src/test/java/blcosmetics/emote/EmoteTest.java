package blcosmetics.emote;

import blcosmetics.asset.LocalBadlionAssets;
import java.util.Optional;

/**
 * The emote registry against the local Badlion install (skipped without one): emotes.json registers only ids that have
 * an action (Badlion's {@code oT}), Dance Moves ("default", cosmetic 11) lasts 139 frames as its action's last keyframe,
 * the steve model's {@code *wear} meshes come last (ek_2.java:195-211), and a non-looping player shows frames 0..D for
 * D+1 ticks ({@code ew_2}).
 */
public final class EmoteTest {
  public static void main(String[] args) throws Exception {
    Optional<LocalBadlionAssets> found = LocalBadlionAssets.find();
    if (found.isEmpty()) {
      System.out.println("EmoteTest skipped (no Badlion install)");
      return;
    }
    try (LocalBadlionAssets assets = found.get()) {
      EmoteModels m = new EmoteModels(assets);
      m.load();
      check(m.ready(), "registry loads");
      check(m.cosmeticId("default") == 11 && "default".equals(m.byCosmeticId(11).id), "Dance Moves is cosmetic 11");
      // 152-156 name their id "emote_vibey" etc. and 170 has no action: 174 entries, 168 registered.
      check(m.byCosmeticId(152) == null && m.byCosmeticId(170) == null && m.all().size() == 168, "ids without an action aren't registered");
      Bobj.Action dance = m.steve.data.actions.get("emote_default");
      ActionPlayer p = new ActionPlayer(dance);
      check(p.duration == 139, "emote_default lasts 139 frames, got " + p.duration);
      int ticks = 0;
      while (!p.finished()) {
        p.update();
        ticks++;
      }
      check(ticks == 140, "non-looping: visible D+1 ticks, got " + ticks);
      int n = m.steve.meshes.size();
      check(m.steve.meshes.get(n - 1).name.endsWith("wear") && !m.steve.meshes.get(0).name.endsWith("wear"), "*wear meshes last");
    }
    System.out.println("EmoteTest ok");
  }

  private static void check(boolean condition, String what) {
    if (!condition) throw new AssertionError("EmoteTest failed: " + what);
  }
}
