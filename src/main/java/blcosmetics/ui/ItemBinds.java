package blcosmetics.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.lwjgl.input.Keyboard;

/**
 * Badlion's per-item binds, the menus' "Auto Keybind": {@code ed_2.sprayKeybindConfigs} (ed_2.java:63, 168-179, 211-224)
 * and {@code di_1.emoteKeybindConfigs} (di_1.java:66, 170-180, 215-233). One {@code gm_2} per spray or emote id, unbound
 * by default. Badlion registers them with its keybind manager hidden from its Controls page ({@code gn_2(..., false)}:
 * {@code mt()} is false, gq_1.java:93), so they are set only from the menu's Auto Keybind field ({@code fe_0}). Pressed,
 * a bind uses its item only while the item is in a slot ({@code eg}/{@code dL}: a loop over
 * {@code runtimeSprays}/{@code runtimeEmotes}, then {@code aFM.a(aFK)} / {@code t_0.r(id)}).
 *
 * <p>Codes are Badlion's ({@code xw_0} -> LWJGL 2): a key's LWJGL code, a mouse button as {@code button - 100}, 0 for
 * none. The mod keeps them in {@code sprays.json}/{@code emotes.json} in Badlion's own JSON shape, so Badlion's are
 * imported with the slots. Unbound ids aren't stored: an unbound bind does nothing, so Badlion's eager creation of
 * empty entries ({@code jG}/{@code iS}) has no visible effect.
 */
public final class ItemBinds {
  /** One {@code gm_2}: the key code and its CTRL/ALT/SHIFT flags. */
  public record Bind(int code, boolean ctrl, boolean alt, boolean shift) {
    public static final Bind NONE = new Bind(0, false, false, false);

    /** {@code gm_2.a(n, ctrl, alt, shift)} (gm_2.java:107-110): the code, and every flag that is set is held. */
    boolean matches(int n) {
      return code != 0 && code == n && (!ctrl || ctrlDown()) && (!alt || altDown()) && (!shift || shiftDown());
    }

    /** {@code gm_2.getName()} (gm_2.java:144-157): the modifier, then {@code getKeyName}; 0 reads NONE. */
    public String name() {
      String prefix = ctrl ? "CTRL + " : alt ? "ALT + " : shift ? "SHIFT + " : "";
      return prefix + net.minecraft.client.options.GameOptions.getKeyName(code);
    }
  }

  /** The spray binds: the spray must be in a runtime slot ({@code eg}), then it is picked ({@code aFM.a(aFK)}). */
  public static final ItemBinds SPRAY = new ItemBinds(
      () -> { blcosmetics.spray.SpraySlots s = blcosmetics.spray.SpraySlots.get(); return s == null ? null : s.binds(); },
      id -> slotOf(MenuKind.SPRAY, id), id -> blcosmetics.spray.Sprays.pick(sprayDef(id)));
  /** The emote binds: the emote must be in a runtime slot ({@code dL}), then it plays ({@code t_0.r}). */
  public static final ItemBinds EMOTE = new ItemBinds(
      () -> { blcosmetics.emote.EmoteSlots s = blcosmetics.emote.Emotes.slots(); return s == null ? null : s.binds(); },
      id -> slotOf(MenuKind.EMOTE, id), blcosmetics.emote.Emotes::play);

  private final Supplier<Store> store;
  private final java.util.function.Predicate<String> inSlots;
  private final Consumer<String> use;

  private ItemBinds(Supplier<Store> store, java.util.function.Predicate<String> inSlots, Consumer<String> use) {
    this.store = store;
    this.inSlots = inSlots;
    this.use = use;
  }

  /** {@code ed_2.Z(id)}: the spray, or null (a blank slot's bind drops the pick, as {@code aFM.a(null)} does). */
  private static blcosmetics.spray.Sprays.Def sprayDef(String id) {
    try {
      return blcosmetics.spray.Sprays.def(Integer.parseInt(id));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static boolean slotOf(MenuKind kind, String id) {
    for (int i = 0; i < kind.count(); i++) if (kind.slot(i).equals(id)) return true;
    return false;
  }

  /** {@code S(n)}'s bind for an item id, NONE when unset or before the slots load. */
  public Bind get(String id) {
    Store s = store.get();
    return s == null ? Bind.NONE : s.get(id);
  }

  /** {@code fe_0.save()}: sets an item's bind (NONE clears it) and saves the slot file. */
  public void set(String id, Bind bind) {
    Store s = store.get();
    if (s != null) s.set(id, bind);
  }

  /**
   * While the menu's Auto Keybind field listens for a key, no bind fires ({@code yq_1.Ai()}, gj_2.java:226), OneConfig's
   * included.
   */
  static volatile boolean capturing;

  static {
    org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindManager.addInputCapture(() -> capturing);
  }

  /**
   * Badlion's "a text field has focus" flag ({@code yq_1.UD}, set by {@code yq_1.bc}): true from a vanilla text field
   * gaining focus ({@code avw.b}, avw.java:459-469; chat's field from {@code awv.b}) or one of the menus' fields ({@code EC},
   * {@link Widgets.Search}), false when that field loses focus and whenever a screen opens ({@code ave.a(axu)},
   * ave.java:924). While it is set no per-item bind fires ({@code yq_1.Ai() && !gn_2.mu()}, gj_2.java:226; these binds
   * are built with {@code mu()} false, ed_2.java:221).
   */
  public static volatile boolean textFocused;

  /** OneConfig's own "typing" state (a focused Compose text field), which its keybinds also respect; false without it. */
  private static final java.util.function.BooleanSupplier ONECONFIG_TYPING = oneConfigTyping();

  private static java.util.function.BooleanSupplier oneConfigTyping() {
    try {
      return org.polyfrost.oneconfig.api.ui.v1.keybind.TextInputFocus::isTyping;
    } catch (LinkageError olderOneConfig) {
      return () -> false;
    }
  }

  /**
   * {@code gj_2.e(code, down)} for these binds: on a press, the first bind of {@code code} whose item is in a slot is
   * used. Returns whether one was (Badlion's screens then don't see the key, axu.java:477). Nothing fires while a text
   * field has focus or the Auto Keybind field listens.
   */
  public static boolean key(int code, boolean down) {
    if (!down || code == 0 || capturing || textFocused || ONECONFIG_TYPING.getAsBoolean()) return false;
    return SPRAY.fire(code) || EMOTE.fire(code);
  }

  private boolean fire(int code) {
    Store s = store.get();
    if (s == null) return false;
    for (Map.Entry<String, Bind> e : s.entries())
      if (e.getValue().matches(code) && inSlots.test(e.getKey())) {
        use.accept(e.getKey());
        return true;
      }
    return false;
  }

  private static boolean ctrlDown() {
    return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL); // aP.bBF
  }

  private static boolean altDown() { // aP.bBI
    return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
  }

  private static boolean shiftDown() { // aP.bBG
    return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
  }

  /**
   * One slot file's binds ({@code sprayKeybindConfigs} / {@code emoteKeybindConfigs}), read from and written to its
   * JSON. The owner saves the file when a bind changes.
   */
  public static final class Store {
    private final Map<String, Bind> binds = new LinkedHashMap<>();
    private final Runnable save;

    public Store(Runnable save) {
      this.save = save;
    }

    synchronized Bind get(String id) {
      return binds.getOrDefault(id, Bind.NONE);
    }

    synchronized void set(String id, Bind bind) {
      if (bind.code() == 0) binds.remove(id);
      else binds.put(id, bind);
      save.run();
    }

    synchronized java.util.List<Map.Entry<String, Bind>> entries() {
      return java.util.List.copyOf(binds.entrySet());
    }

    /** Reads Badlion's {@code {id: {keyCode: "KEY_X", ctrlDown: {value}, altDown: {value}, shiftDown: {value}}}}. */
    public synchronized void read(JsonElement configs) {
      binds.clear();
      if (!(configs instanceof JsonObject o)) return;
      for (Map.Entry<String, JsonElement> e : o.entrySet()) {
        if (!(e.getValue() instanceof JsonObject b) || !(b.get("keyCode") instanceof com.google.gson.JsonPrimitive k)) continue;
        int code = code(k.getAsString());
        if (code != 0) binds.put(e.getKey(), new Bind(code, flag(b, "ctrlDown"), flag(b, "altDown"), flag(b, "shiftDown")));
      }
    }

    /** The same shape back, for the slot file. */
    public synchronized JsonObject write() {
      JsonObject out = new JsonObject();
      for (Map.Entry<String, Bind> e : binds.entrySet()) {
        Bind b = e.getValue();
        JsonObject o = new JsonObject();
        o.addProperty("keyCode", keyName(b.code()));
        o.add("ctrlDown", value(b.ctrl()));
        o.add("altDown", value(b.alt()));
        o.add("shiftDown", value(b.shift()));
        out.add(e.getKey(), o);
      }
      return out;
    }

    private static boolean flag(JsonObject b, String key) {
      return b.get(key) instanceof JsonObject v && v.get("value") instanceof com.google.gson.JsonPrimitive p && p.getAsBoolean();
    }

    private static JsonObject value(boolean v) {
      JsonObject o = new JsonObject();
      o.addProperty("value", v);
      return o;
    }
  }

  /** {@code xw_0.a} names (xw_0.java:304-442): {@code KEY_<LWJGL name>}, {@code KEY_MOUSE_LEFT/RIGHT/MIDDLE/4..8} = -100..-93. */
  private static final String[] MOUSE = {"KEY_MOUSE_LEFT", "KEY_MOUSE_RIGHT", "KEY_MOUSE_MIDDLE", "KEY_MOUSE_4", "KEY_MOUSE_5", "KEY_MOUSE_6", "KEY_MOUSE_7", "KEY_MOUSE_8"};

  static int code(String name) {
    for (int i = 0; i < MOUSE.length; i++) if (MOUSE[i].equals(name)) return i - 100;
    return name.startsWith("KEY_") ? Keyboard.getKeyIndex(name.substring(4)) : 0; // KEY_UNKNOWN / unknown -> 0
  }

  static String keyName(int code) {
    if (code < 0) return code + 100 < MOUSE.length ? MOUSE[code + 100] : "KEY_UNKNOWN";
    String n = Keyboard.getKeyName(code);
    return n == null || code == 0 ? "KEY_UNKNOWN" : "KEY_" + n;
  }
}
