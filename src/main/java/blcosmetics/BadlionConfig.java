package blcosmetics;

import blcosmetics.emote.EmoteMenus;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.annotations.Button;
import org.polyfrost.oneconfig.api.config.v1.annotations.Dropdown;
import org.polyfrost.oneconfig.api.config.v1.annotations.Include;
import org.polyfrost.oneconfig.api.config.v1.annotations.Keybind;
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider;
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch;
import org.polyfrost.oneconfig.api.platform.v1.Platform;
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper;
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind;

/**
 * The mod's OneConfig page, "Badlion Cosmetics". Field order is page order. The Cosmetics and Emotes groups are Badlion's
 * own settings pages, row for row, with its labels, descriptions, defaults and order ({@code wx_2.d(df_1)} and
 * {@code wx_2.e(df_1)}, research/src/net/badlion/a/wx_2.java:660-681; defaults {@code df_1.java:70-176}). The one row
 * whose feature this mod doesn't draw (Elytras) is kept so the page is Badlion's, with "(Not drawn by this mod.)" added
 * to its description. The owned-type rows (Cloak Type ... Bandana Location, {@code wx_2.qX}) are account settings sent to
 * Badlion; they live in the cosmetics menu's settings popups ({@code BK.D}), where Badlion's menu edits them too.
 * The Name Tags and Tab rows are the icon options of Badlion's Name Tags mod ({@code afb_2.java:176}) and Tab mod
 * ({@code abg_1}). UI Scale is Badlion's Menus setting ({@code kb_0}). Fields are static so render code reads them.
 */
public final class BadlionConfig extends Config {
  /**
   * The master switch's saved state ({@link ModSwitch}, shown on the mod's OneConfig card, not on this page). Not named
   * {@code enabled}: OneConfig would take a root boolean of that name as a master switch of its own.
   */
  @Include
  public static boolean masterSwitch = true;

  // ---- Menus ----

  @Button(title = "Cosmetics", description = "Your Badlion cosmetics and the store.", text = "Open Cosmetics", subcategory = "Badlion")
  private void openCosmetics() {
    if (!ModSwitch.on) return;
    Minecraft.getInstance().executeTask(EmoteMenus::openCosmetics);
  }

  @Button(title = "Emotes", description = "Your emote slots and emotes.", text = "Open Emotes", subcategory = "Badlion")
  private void openEmotes() {
    if (!ModSwitch.on) return;
    Minecraft.getInstance().executeTask(() -> EmoteMenus.openMenu(blcosmetics.ui.MenuKind.EMOTE));
  }

  @Button(title = "Sprays", description = "Your spray slots and sprays.", text = "Open Sprays", subcategory = "Badlion")
  private void openSprays() {
    if (!ModSwitch.on) return;
    Minecraft.getInstance().executeTask(() -> EmoteMenus.openMenu(blcosmetics.ui.MenuKind.SPRAY));
  }

  /**
   * {@code kb_0} (kb_0.java:12-15): SMALL 0.5, NORMAL 1.0 (default), LARGE 1.5, EXTRA_LARGE 2.0; Badlion's row has no
   * description (wx_2.java:618). Badlion's menus draw in window pixels times this and ignore Minecraft's GUI scale.
   */
  @Dropdown(title = "UI Scale", options = {"Small", "Normal", "Large", "Extra Large"}, subcategory = "Menus")
  public static int uiScale = 1;

  /** {@code wx_2.java:651}: shows an INFO notification ({@link blcosmetics.ui.Toasts}). */
  @Button(title = "Show Example Notification", text = "Show", subcategory = "Menus")
  private void exampleNotification() {
    if (!ModSwitch.on) return;
    blcosmetics.ui.Toasts.show(blcosmetics.ui.Toasts.Kind.INFO, "Example Notification", "This is an example notification", 5000L);
  }

  /** {@code de_1.menuAnimations} (default on, wx_2.java:655): the menus' open animations. */
  @Switch(title = "Menu Animations", description = "Enable / Disable menu animations.", subcategory = "Menus")
  public static boolean menuAnimations = true;

  /** {@code de_1.menuAnimationSpeed} (0.2-2.0, step 0.1, default 1.0; wx_2.java:656): an animation lasts ms / speed. */
  @Slider(title = "Menu Animation Speed", subcategory = "Menus", min = 0.2f, max = 2.0f, step = 0.1f)
  public static float menuAnimationSpeed = 1.0f;

  /**
   * "Menu Font" ({@code df_1.defaultFont}, wx_2.java:635-646): the face of the menus' text that has no font of its own
   * ({@code Fonts.Face.MENU}): Roboto Regular, Open Sans SemiBold or Open Sans Regular, named as Badlion names them.
   */
  @Dropdown(title = "Menu Font", options = {"BLC 4.0", "BLC 3.0", "BLC 2.0"}, subcategory = "Menus")
  public static int menuFont = 0;

  // ---- Cosmetics (wx_2.java:660-666) ----

  /** {@code !df_1.disableSprays} (wx_2.java:662): placed sprays are drawn. */
  @Switch(title = "Sprays", description = "Turn on/off sprays.", subcategory = "Cosmetics")
  public static boolean sprays = true;

  /** {@code df_1.spraySound}. */
  @Switch(title = "Spray Sound", description = "Turn on/off the sound sprays make.", subcategory = "Cosmetics")
  public static boolean spraySound = true;

  /**
   * {@code de_1.autoUpdatePlayerPetSkin} ("Reload Skin Automatically", in the Mini Me's Companion Settings): at launch
   * the Mini Me's picked skin is looked up again ({@code aCY.brX}). Also a row here so OneConfig saves it.
   */
  @Switch(title = "Reload Mini Me Skin Automatically", description = "Look the Mini Me's picked skin up again at every launch.", subcategory = "Cosmetics")
  public static boolean autoUpdatePlayerPetSkin = false;

  /** Writes this config now (Badlion's {@code fB()}). */
  public static void saveNow() {
    INSTANCE.save();
  }

  @Switch(title = "Cloaks", description = "Turn on/off cloak cosmetics.", subcategory = "Cosmetics")
  public static boolean showCloaks = true;

  @Switch(title = "Elytras", description = "Turn on/off elytra cosmetics. (Not drawn by this mod.)", subcategory = "Cosmetics")
  public static boolean showElytras = true;

  @Switch(title = "Cosmetic Particles", description = "Turn on/off cosmetic particles.", subcategory = "Cosmetics")
  public static boolean cosmeticParticles = true;

  @Switch(title = "Cosmetic Particles in First Person", description = "Displays your own particles spawning in first person", subcategory = "Cosmetics")
  public static boolean ownParticlesFirstPerson = true;

  @Switch(title = "Cosmetic Effects", description = "Turn on/off cosmetic effects. Not compatible with fast render and shaders.", subcategory = "Cosmetics")
  public static boolean cosmeticEffects = true;

  @Switch(title = "Wings", description = "Turn on/off wing cosmetics.", subcategory = "Cosmetics")
  public static boolean showWings = true;

  @Switch(title = "Shields", description = "Turn on/off shield cosmetics.", subcategory = "Cosmetics")
  public static boolean showShield = true;

  @Switch(title = "Hats", description = "Turn on/off hats cosmetics.", subcategory = "Cosmetics")
  public static boolean showHats = true;

  @Switch(title = "Companions", description = "Turn on/off companions.", subcategory = "Cosmetics")
  public static boolean showPets = true;

  @Switch(title = "Boots", description = "Turn on/off boots.", subcategory = "Cosmetics")
  public static boolean showBoots = true;

  @Switch(title = "HD Skins", description = "Turn on/off HD skins.", subcategory = "Cosmetics")
  public static boolean showHdSkins = true;

  @Switch(title = "Item Cosmetics", description = "Turn on/off in-game item cosmetics.", subcategory = "Cosmetics")
  public static boolean showItemCosmetics = true;

  @Switch(title = "GUI Item Cosmetics", description = "Turn on/off item cosmetics in your inventory.", subcategory = "Cosmetics")
  public static boolean guiItemCosmetics = true;

  // The getter Badlion reads is headCosmeticsWithHelmet2 (default true); the older key (false) is unused.
  @Switch(title = "Head Cosmetics With Helmet", description = "Turn on/off head cosmetics when players are wearing helmets.", subcategory = "Cosmetics")
  public static boolean headCosmeticsWithHelmet = true;

  @Slider(title = "Item Cosmetics First-Person Scale", subcategory = "Cosmetics", min = 0.5f, max = 1.0f, step = 0.01f)
  public static float itemCosmeticsScale = 0.65f;

  /** Badlion keeps this setting as a double ({@code df_1.itemCosmeticsScale}, 0.65) on a 0.01 slider: the slider's value as that double. */
  public static double itemCosmeticsScale() {
    return Math.round(itemCosmeticsScale * 100.0) / 100.0;
  }

  /**
   * Not a Badlion setting (stage 19): particles and MD5 models drawn through vertex shaders. Off, or where shaders don't
   * work (no GLSL 1.20, a failed compile or link, another program bound), they draw on the CPU as Badlion does.
   */
  @Switch(title = "GPU Rendering", description = "Draw cosmetic particles and animated models with shaders. Turn off if they look wrong with a shader pack.", subcategory = "Cosmetics")
  public static boolean gpuRendering = true;

  @Slider(title = "Wings Scale", subcategory = "Cosmetics", min = 1.0f, max = 5.0f, step = 0.05f)
  public static float wingsScale = 5.0f;

  // ---- Emotes (wx_2.java:668-681) ----

  @Switch(title = "Emotes", description = "Turn on/off emote cosmetics.", subcategory = "Emotes")
  public static boolean emotes = true;

  @Switch(title = "Hide cosmetics in emotes", description = "Hide/show cosmetics from any player while they perform emotes.", subcategory = "Emotes")
  public static boolean hideCosmeticsInEmotes = false;

  @Switch(title = "Hide held items in emotes", description = "Hide/show held items from any player while they perform emotes.", subcategory = "Emotes")
  public static boolean hideHeldItemsInEmotes = false;

  @Switch(title = "Hide name tags in emotes", description = "Hide/show name tags from any player while they perform emotes.", subcategory = "Emotes")
  public static boolean hideNameTagsInEmotes = false;

  @Switch(title = "Hide armor in emotes", description = "Hide/show armor from any player while they perform emotes.", subcategory = "Emotes")
  public static boolean hideArmorInEmotes = false;

  @Switch(title = "Make all emotes infinite", description = "Makes all emotes infinite.", subcategory = "Emotes")
  public static boolean allEmotesInfinite = false;

  @Switch(title = "Enable running in emotes", description = "Turn on/off if you want to be able to run during emotes.", subcategory = "Emotes")
  public static boolean allowRunningInEmotes = false;

  @Switch(title = "See other players emotes while running", description = "Turn on/off if you want to see other players emotes if they are running around.", subcategory = "Emotes")
  public static boolean seeOthersRunningEmotes = true;

  /** {@code df_1.d}: the dropdown offers SECOND_PERSON then THIRD_PERSON (default). */
  @Dropdown(title = "Default Emote Perspective", description = "Set the default perspective for when you start playing an emote", options = {"Second Person", "Third Person"}, subcategory = "Emotes")
  public static int emotePerspective = 1;

  // ---- Name Tags / Tab ----

  @Switch(title = "Show Name Tag Icons", description = "Turn on/off insider and B:C user name tag icons.", subcategory = "Name Tags")
  public static boolean nameTagIcons = true;

  @Switch(title = "Show BLC Icons", subcategory = "Tab")
  public static boolean tabIcons = true;

  // L15: the "BLC Icon Position" dropdown is removed until the BEFORE_HEAD / BEFORE_HEAD_COMPACT layouts
  // (awh.java:200-373) are ported; only BEFORE_PING is drawn, so the row did nothing. It comes back with them.

  // ---- Keybinds (Controls -> Emotes, di_1.java:47-113) ----

  /** "Emotes Wheel", B: press toggles the wheel ({@code yq_1.java:402-422}); only with no screen open. */
  @Keybind(title = "Emotes Wheel", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind wheelKey = bind(Platform.compatibility().keys().getKeyB(), true, down -> { if (down) EmoteMenus.toggleWheel(blcosmetics.ui.MenuKind.EMOTE); });

  /** "Emotes Menu", H. */
  @Keybind(title = "Emotes Menu", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind menuKey = bind(Platform.compatibility().keys().getKeyH(), false, down -> { if (down) EmoteMenus.openMenuFromKey(blcosmetics.ui.MenuKind.EMOTE); });

  /** "Emote 1".."Emote 6" (di_1.java:58-65, defaults 1..6): play the wheel slot on the current page while the wheel is open. */
  @Keybind(title = "Emote 1", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote1 = bind(Platform.compatibility().keys().getKey1(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 0); });

  @Keybind(title = "Emote 2", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote2 = bind(Platform.compatibility().keys().getKey2(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 1); });

  @Keybind(title = "Emote 3", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote3 = bind(Platform.compatibility().keys().getKey3(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 2); });

  @Keybind(title = "Emote 4", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote4 = bind(Platform.compatibility().keys().getKey4(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 3); });

  @Keybind(title = "Emote 5", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote5 = bind(Platform.compatibility().keys().getKey5(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 4); });

  @Keybind(title = "Emote 6", category = "Keybinds", subcategory = "Emotes")
  public static OneConfigKeybind emote6 = bind(Platform.compatibility().keys().getKey6(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.EMOTE, 5); });

  /** The six slot binds in order. */
  public static OneConfigKeybind[] slotKeys() {
    return new OneConfigKeybind[] {emote1, emote2, emote3, emote4, emote5, emote6};
  }

  // ---- Sprays (Controls -> Sprays, ed_2.java:28-77) ----

  /** "Sprays Wheel", Y ({@code ef}: opens the spray wheel with no screen open). */
  @Keybind(title = "Sprays Wheel", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind sprayWheelKey = bind(Platform.compatibility().keys().getKeyY(), true, down -> { if (down) EmoteMenus.toggleWheel(blcosmetics.ui.MenuKind.SPRAY); });

  /** "Sprays Menu", U ({@code ee}). */
  @Keybind(title = "Sprays Menu", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind sprayMenuKey = bind(Platform.compatibility().keys().getKeyU(), false, down -> { if (down) EmoteMenus.openMenuFromKey(blcosmetics.ui.MenuKind.SPRAY); });

  /** "Spray 1".."Spray 6" (ed_2.java:32-37, defaults 1..6): pick the spray wheel's slot while it is open. */
  @Keybind(title = "Spray 1", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray1 = bind(Platform.compatibility().keys().getKey1(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 0); });

  @Keybind(title = "Spray 2", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray2 = bind(Platform.compatibility().keys().getKey2(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 1); });

  @Keybind(title = "Spray 3", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray3 = bind(Platform.compatibility().keys().getKey3(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 2); });

  @Keybind(title = "Spray 4", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray4 = bind(Platform.compatibility().keys().getKey4(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 3); });

  @Keybind(title = "Spray 5", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray5 = bind(Platform.compatibility().keys().getKey5(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 4); });

  @Keybind(title = "Spray 6", category = "Keybinds", subcategory = "Sprays")
  public static OneConfigKeybind spray6 = bind(Platform.compatibility().keys().getKey6(), true, down -> { if (down) EmoteMenus.slotKey(blcosmetics.ui.MenuKind.SPRAY, 5); });

  // ---- Pet Emotes (du_1.java:40-58: one unbound bind per companion emote in the catalog; only pet 95 has emotes) ----

  @Keybind(title = "Draw Katana", category = "Keybinds", subcategory = "Pet Emotes")
  public static OneConfigKeybind petEmoteKatana = bind(-1, false, down -> { if (down) petEmote("Draw Katana"); });

  @Keybind(title = "Launch Drone", category = "Keybinds", subcategory = "Pet Emotes")
  public static OneConfigKeybind petEmoteDrone = bind(-1, false, down -> { if (down) petEmote("Launch Drone"); });

  @Keybind(title = "Drone Swing", category = "Keybinds", subcategory = "Pet Emotes")
  public static OneConfigKeybind petEmoteSwing = bind(-1, false, down -> { if (down) petEmote("Drone Swing"); });

  /** {@code du_1}'s bind action: in a world, your companion plays that emote ({@code UQ.WB().lx(name)}). */
  private static void petEmote(String name) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.player == null || mc.world == null) return;
    PlayerData data = PlayerData.of(mc.player);
    if (data.render == null) data.render = new blcosmetics.render.RenderContext();
    data.render.petEmote = name;
  }

  public static OneConfigKeybind[] spraySlotKeys() {
    return new OneConfigKeybind[] {spray1, spray2, spray3, spray4, spray5, spray6};
  }

  /** The display name of a bind's key ({@code fe_0} shows the bound key), "NONE" when unbound. */
  public static String keyName(OneConfigKeybind bind) {
    try {
      String s = bind == null || !bind.isBound() ? null : bind.displayName();
      return s == null || s.isBlank() ? "NONE" : s;
    } catch (RuntimeException e) {
      return "NONE";
    }
  }

  // ---- Updates ----

  // Not a Badlion option: the mod's own self-updater (Updater), read at launch and when the game closes.
  @Switch(title = "Auto-update", description = "Downloads new signed releases of this mod from GitHub and installs them when the game closes", subcategory = "Updates")
  public static boolean autoUpdate = true;

  // Created after the option fields above so their initializers have run.
  static final BadlionConfig INSTANCE = new BadlionConfig();

  private BadlionConfig() {
    super("blcosmetics.json", null, "Badlion Cosmetics", Category.VISUALS);
  }

  /** Opens this page in OneConfig (the Emotes menu's "Settings"). */
  public static void openPage() {
    org.polyfrost.oneconfig.utils.v1.dsl.ScreensKt.openUI(INSTANCE);
  }

  /** {@code kb_0.getScale()}. */
  public static float uiScaleFactor() {
    return switch (uiScale) {
      case 0 -> 0.5f;
      case 2 -> 1.5f;
      case 3 -> 2.0f;
      default -> 1.0f;
    };
  }

  /** A bind whose action does nothing while the mod is switched off ({@link ModSwitch}). */
  private static OneConfigKeybind bind(int key, boolean inScreens, Consumer<Boolean> action) {
    KeybindHelper builder = KeybindHelper.builder().action(down -> {
      if (ModSwitch.on) action.accept(down);
    });
    if (key >= 0) builder.key(key);
    if (inScreens) builder.inScreens();
    return builder.build();
  }
}
