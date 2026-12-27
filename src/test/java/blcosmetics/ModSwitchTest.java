package blcosmetics;

import blcosmetics.net.BadlionApi;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@link ModSwitch}: a change runs once (a repeat does nothing), background threads park while off and go on when
 * switched on, an entry point returns before touching anything while off, and a gRPC call while off fails at once with
 * {@link ModSwitch.Off} instead of connecting. No game here, so {@link ModSwitch#set} applies at once.
 */
public final class ModSwitchTest {
  public static void main(String[] args) throws Exception {
    List<Boolean> changes = new ArrayList<>();
    ModSwitch.changed = enabled -> {
      changes.add(enabled);
      BadlionApi.setOn(enabled); // as BadlionCosmetics.switched does, through switchedOff/switchedOn
    };

    check(ModSwitch.on && ModSwitch.live(), "on by default");
    ModSwitch.set(true);
    check(changes.isEmpty(), "switching on while on does nothing");
    ModSwitch.set(false);
    check(!ModSwitch.on && !ModSwitch.live() && changes.equals(List.of(false)), "off: one change");
    ModSwitch.set(false);
    check(changes.equals(List.of(false)), "off again does nothing");
    check(new ModSwitch().isEnabled() == ModSwitch.on, "the card reads the field");

    // A background loop parks while off and goes on once switched on.
    Thread parked = new Thread(() -> {
      try {
        ModSwitch.awaitOn();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    });
    parked.start();
    parked.join(200);
    check(parked.isAlive(), "a background thread waits while off");

    // The early return: an entry point other mods call answers "nothing" without touching the (absent) game.
    check(BadlionCosmetics.cosmetics(UUID.randomUUID()) == null, "off: no cosmetics for anyone, nothing touched");

    // No connection: the shared gRPC channel refuses before connecting.
    long start = System.nanoTime();
    try {
      new BadlionApi(false).menu();
      throw new AssertionError("off: a call went through");
    } catch (ModSwitch.Off expected) {
      check(System.nanoTime() - start < 100_000_000L, "off: refused at once, no connect");
    }

    new ModSwitch().setEnabled(true);
    check(ModSwitch.on && changes.equals(List.of(false, true)), "the card switches it on: one change");
    parked.join(1_000);
    check(!parked.isAlive(), "switched on: the background thread goes on");

    // On, the same entry point goes on to the game (absent here), so it got past the switch.
    try {
      BadlionCosmetics.cosmetics(UUID.randomUUID());
      throw new AssertionError("on: expected the absent game to be touched");
    } catch (NullPointerException expected) {
      // Minecraft.getInstance() is null without a game
    }
    System.out.println("ModSwitchTest ok");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
