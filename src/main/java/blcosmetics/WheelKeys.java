package blcosmetics;

import java.nio.file.Files;
import java.nio.file.Path;
import org.polyfrost.oneconfig.api.platform.v1.Platform;
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind;

/** The Emotes and Sprays Wheel defaults next to the Lunar mod. */
final class WheelKeys {
  private WheelKeys() {}

  /**
   * B and Y, Badlion's wheel defaults, are the Lunar mod's emote and spray wheel defaults too, so with both mods one
   * press would open two wheels. With the Lunar mod ({@code lunarviewer}) loaded, the Emotes Wheel and Sprays Wheel
   * default to G and J instead: next to H and U (this mod's menus), and bound by nothing in vanilla 1.8.9, OneClient's
   * bundled mods' binds or the Lunar, LabyMod and Dawn mods. Only a bind still at the other default moves, never a key
   * the user chose. The {@code lunar-wheel-keys} file in the mod's config folder says the substitutes are in place, so
   * a user who binds B again with the Lunar mod keeps it, and once the Lunar mod is gone, binds still on G and J go back
   * to B and Y. Runs once, on the first client tick whose binds are resolved ({@link #tick}).
   */
  static void apply(Path dir, boolean lunar) {
    try {
      var keys = Platform.compatibility().keys();
      Path marker = dir.resolve("lunar-wheel-keys");
      boolean applied = Files.exists(marker);
      boolean changed = moveDefault(BadlionConfig.wheelKey, keys.getKeyB(), keys.getKeyG(), lunar, applied)
          | moveDefault(BadlionConfig.sprayWheelKey, keys.getKeyY(), keys.getKeyJ(), lunar, applied);
      if (changed) BadlionConfig.saveNow();
      if (lunar && !applied) {
        Files.createDirectories(dir);
        Files.writeString(marker, "The Emotes and Sprays Wheel defaults are G and J while the Lunar mod is installed.\n");
      } else if (!lunar && applied) Files.delete(marker);
      if (changed) BadlionCosmetics.LOG.info("Wheel keys: {} and {} ({})", BadlionConfig.wheelKey.displayName(),
          BadlionConfig.sprayWheelKey.displayName(), lunar ? "the Lunar mod uses B and Y" : "the Lunar mod is gone");
    } catch (java.io.IOException | RuntimeException e) { // a convenience: never worth failing the game's start
      BadlionCosmetics.LOG.warn("Couldn't set the wheel key defaults: {}", e.toString());
    }
  }

  private static boolean done;

  /**
   * From the client tick: applies the defaults once both wheel binds are resolved. OneConfig loads saved keys as names
   * ({@code key.keyboard.y}) and resolves them to codes after mods start, overwriting codes set before then.
   */
  static void tick() {
    if (done || BadlionConfig.wheelKey.getHasUnresolvedInputs() || BadlionConfig.sprayWheelKey.getHasUnresolvedInputs()) return;
    done = true;
    var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
    apply(loader.getConfigDir().resolve("blcosmetics"), loader.isModLoaded("lunarviewer"));
  }

  /** Sets {@code bind}'s default (B/Y, or the substitute next to the Lunar mod) and moves it there if still on the other. */
  private static boolean moveDefault(OneConfigKeybind bind, int badlion, int substitute, boolean lunar, boolean applied) {
    OneConfigKeybind defaults = bind.getDefaultKeybind();
    if (defaults != null) bind.setDefaultKeybind(defaults.copyWith(new int[] {lunar ? substitute : badlion}, new int[0], (byte) 0));
    int from = plainKey(bind.getKeyCodes(), bind.getMouseBtns(), bind.getMods());
    if (from < 0) return false;
    int to = key(from, badlion, substitute, lunar, applied);
    if (to == from) return false;
    // OneConfig's own rebind: sets the codes and syncs the vanilla binding it mirrors, which would otherwise sync the
    // old key back
    org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindManager.rebindFromMinecraft(bind, new int[] {to}, new int[0], (byte) 0);
    return true;
  }

  /**
   * The bind's key if it is a single key with no mouse button or modifier, else -1. OneConfig's key and mouse arrays
   * are Kotlin nullable arrays: either may be null (the first stage 12 jar crashed at startup on a null mouse array).
   */
  static int plainKey(int[] codes, int[] mouse, int mods) {
    if (codes == null || codes.length != 1 || (mouse != null && mouse.length > 0) || mods != 0) return -1;
    return codes[0];
  }

  /**
   * A wheel bind's key after a start with ({@code lunar}) or without the Lunar mod, given whether the substitutes were
   * in place ({@code applied}): only a key still at the other state's default moves.
   */
  static int key(int key, int badlion, int substitute, boolean lunar, boolean applied) {
    if (lunar && !applied && key == badlion) return substitute;
    if (!lunar && applied && key == substitute) return badlion;
    return key;
  }
}
