package blcosmetics.net;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import com.google.gson.JsonObject;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** A list given through {@code put} (the parity probes) sticks: that player leaves the lookup queue and isn't queued again. */
public final class LocalLookupTest {
  public static void main(String[] args) throws Exception {
    CosmeticLookup lookup = new CosmeticLookup(org.slf4j.LoggerFactory.getLogger("LocalLookupTest"), false);
    var field = CosmeticLookup.class.getDeclaredField("queue");
    field.setAccessible(true);
    Collection<?> queue = (Collection<?>) field.get(lookup);
    UUID npc = UUID.fromString("00000000-0000-4000-8000-000000000001");

    lookup.request(npc); // seen in the tab list before the probe gives its loadout
    check(queue.contains(npc), "a new player is queued");
    lookup.put(npc, List.of(new Equipped(313, CosmeticType.CAPE, new JsonObject(), new JsonObject())));
    check(queue.isEmpty(), "put takes the player out of the queue");
    lookup.refresh(npc);
    lookup.request(npc);
    check(queue.isEmpty(), "a put player is never queued");
    check(lookup.get(npc).size() == 1, "the put list is kept");

    lookup.clear(); // world unload: back to a normal player
    lookup.request(npc);
    check(queue.contains(npc), "queued again after clear");
    System.out.println("LocalLookupTest ok");
  }

  static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
