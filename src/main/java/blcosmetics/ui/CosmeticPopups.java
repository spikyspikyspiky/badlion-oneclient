package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.account.Cosmetic;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.text.DecimalFormat;
import java.util.Locale;

/**
 * What a card's settings button does ({@code BK.D(aCV)}, research/src/net/badlion/a/BK.java:40-82; the handlers in
 * research/notes-ui/cfr/BL..BV): capes open Cloak Settings ({@code ka_2}), bandanas and masks/noses/eyes a location
 * popup ({@code kb_2}), shields and bows an arm/back popup ({@code jZ}), pets Companion Settings ({@code kh_2}), arm bands
 * {@code jY}, anything else that allows saturation Saturation Settings ({@code ki_2}). Boots with a default colour get
 * the {@code arrow-circle} button instead, which resets the colour and sends it at once ({@code BT}). Every popup edits
 * the live item as Badlion's do and sends on close: the type's global data through {@code aCY.a(type, json)} when a
 * global setting changed, the item's own data through {@code aCY.P(aCV)} when its saturation (or own data) changed.
 */
final class CosmeticPopups {
  private CosmeticPopups() {}

  private static final Gson GSON = new Gson();
  /** {@code kh_2.Ct}: a companion name kept as typed. */
  private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("^[\\w| ]{1,16}");

  /** The card's settings action, or null when it has none ({@code BK.D} returning null hides the button). */
  static Action of(Cosmetic c) {
    Catalog cat = BadlionCosmetics.catalog();
    Catalog.Def def = cat == null ? null : cat.def(c.type, c.id);
    boolean saturation = cat != null && c.saturationCustomizable(cat);
    return switch (c.type) {
      case CAPE -> new Action(false, () -> cloak(c, def, saturation));
      case BANDANA -> new Action(false, () -> location(c, "Bandana Settings", "Bandana Location", saturation));
      case MASK, NOSE, EYES -> new Action(false, () -> location(c, "Location Settings", "Face Location", saturation));
      case SHIELD -> new Action(false, () -> armOrBack(c, "Shield Settings", "Shield Location", saturation));
      case BOW -> new Action(false, () -> armOrBack(c, "Bow Settings", "Bow Location", saturation));
      case PLAYER_PET, PET -> new Action(false, () -> companion(c, saturation));
      case BOOTS -> def != null && def.defaultColor != null ? new Action(true, () -> {
        resetColor(c, def);
        return null;
      }) : saturation ? new Action(false, () -> saturation(c)) : null;
      case ARM_BAND -> new Action(false, () -> armBand(c, saturation));
      default -> saturation ? new Action(false, () -> saturation(c)) : null;
    };
  }

  /** A settings action: {@code reset} draws {@code arrow-circle.png} instead of the cog ({@code BT.getTexture}). */
  record Action(boolean reset, java.util.function.Supplier<Popup> open) {
    String icon() {
      return reset ? "blc/textures/gui/icon/arrow-circle.png" : "blc/textures/gui/icon/settings.png";
    }
  }

  private static JsonObject data(Cosmetic c) {
    JsonObject d = c.data;
    if (d == null) c.data = d = new JsonObject();
    return d;
  }

  /** The type's global data, created when missing ({@code BS.q(new JsonObject())} in BO/BP/BQ/BR). */
  private static JsonObject global(Cosmetic c) {
    JsonObject g = c.global;
    if (g == null) {
      g = new JsonObject();
      for (Cosmetic o : owned()) if (o.type == c.type) o.global = g;
      c.global = g;
    }
    return g;
  }

  private static java.util.List<Cosmetic> owned() {
    java.util.List<Cosmetic> o = BadlionCosmetics.ACCOUNT.owned();
    return o == null ? java.util.List.of() : o;
  }

  /** The Saturation label and its 0-120 % slider (step 1), shared by every popup when {@code brs()}. */
  private static void saturationRows(Popup p, Cosmetic c, boolean[] changed) {
    float[] value = {c.saturation() * 100.0f};
    p.row(Popup.text("Saturation", () -> String.format(Locale.ROOT, "%d", (int) value[0]) + "%"));
    p.row(Popup.slider(0, 120, 1, value[0], v -> {
      value[0] = v;
      data(c).addProperty("saturation", v / 100.0f); // tick(): av(Cg / 100) on the live item
      changed[0] = true;
    }));
  }

  /** The close half every popup shares: {@code Ci} -> {@code av(Cg / 100)} then {@code aCY.P(aCV)}. */
  private static void sendData(Cosmetic c, boolean[] changed) {
    if (changed[0] && BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateData(c);
  }

  /**
   * {@code ka_2} (ka_2.java:24-147), opened by {@code BL} with the cape's cloak global data or {@code new adj_0()}
   * (DYNAMIC_CURVE, shoulders on): Cloak Type, Cloak Shoulders, Saturation, Show Particles (when the cloak has particle
   * data). On close a type/shoulder change goes out as {@code aCY.a(CAPE, adj)}, a particles change and a saturation
   * change as {@code aCY.P(aCV)}. Glint and Glint Color appear only with the {@code premiumplus} permission, which the
   * sign-in doesn't read, so they aren't shown (see DESIGN).
   */
  private static Popup cloak(Cosmetic c, Catalog.Def def, boolean saturation) {
    String[] types = {"RECTANGLE", "CURVED_RECTANGLE", "DYNAMIC_CURVE"}, names = {"Rectangle", "Curved Rectangle", "Dynamic Curved"};
    String t = "DYNAMIC_CURVE";
    boolean s = true;
    if (c.global != null) {
      if (c.global.get("cloakRenderType") instanceof JsonPrimitive v) t = v.getAsString();
      if (c.global.get("shoulders") instanceof JsonPrimitive v) s = v.getAsBoolean();
    }
    int[] type = {Math.max(0, java.util.Arrays.asList(types).indexOf(t))};
    boolean[] shoulders = {s}, styleChanged = {false}, dataChanged = {false}, satChanged = {false};
    Popup p = new Popup("Cloak Settings", true);
    // ka_2 edits the cape's live adj_0 (Cm), so the preview and your cape change while the popup is open (A4-L2)
    // It edits Cm's two fields in place (Cm.c, Cm.hj), so each cape keeps the rest of its global object (A5-L3).
    Runnable live = () -> {
      for (Cosmetic o : owned()) if (o.type == CosmeticType.CAPE) o.global = withStyle(o.global, types[type[0]], shoulders[0]);
      c.global = withStyle(c.global, types[type[0]], shoulders[0]);
      BadlionCosmetics.ACCOUNT.refreshEquipped();
    };
    p.row(Popup.dropdown("Cloak Type", names, type[0], i -> {
      type[0] = i;
      styleChanged[0] = true;
      live.run();
    }));
    p.row(Popup.toggle("Cloak Shoulders", s, on -> {
      shoulders[0] = on;
      styleChanged[0] = true;
      live.run();
    }));
    if (saturation) saturationRows(p, c, satChanged);
    if (def != null && def.cloakParticleData != null && !def.cloakParticleData.isJsonNull())
      p.row(Popup.toggle("Show Particles", c.showCloakParticles(), on -> {
        data(c).addProperty("show_cloak_particles", on);
        dataChanged[0] = true;
      }));
    return p.onClose(() -> {
      if (styleChanged[0] && BadlionCosmetics.ACCOUNT.identity() != null) {
        JsonObject adj = new JsonObject();
        adj.addProperty("cloakRenderType", types[type[0]]);
        adj.addProperty("shoulders", shoulders[0]);
        BadlionCosmetics.ACCOUNT.updateGlobal(CosmeticType.CAPE, adj);
      }
      // ka_2.close: the particles change (Cq) and the saturation change (Ci) each call aCY.P (A5-L4)
      if (dataChanged[0]) sendData(c, new boolean[] {true});
      if (satChanged[0]) sendData(c, new boolean[] {true});
    });
  }

  /** A copy of a cape's global data with the cloak style set. */
  private static JsonObject withStyle(JsonObject global, String type, boolean shoulders) {
    JsonObject adj = global == null ? new JsonObject() : global.deepCopy();
    adj.addProperty("cloakRenderType", type);
    adj.addProperty("shoulders", shoulders);
    return adj;
  }

  /**
   * {@code kb_2} (kb_2.java:33-110 and its listeners kc..kg): the location label with its value ({@code %.2f}), the lite
   * slider -1..1 (step 0.01), Saturation, and Cancel / Save. Save writes {@code location} into the global data and sends
   * {@code aCY.a(type, global)}; a saturation change is sent on close either way.
   */
  private static Popup location(Cosmetic c, String title, String label, boolean saturation) {
    JsonObject global = global(c);
    float[] loc = {global.get("location") instanceof JsonPrimitive v && v.isNumber() ? v.getAsFloat() : 0.0f};
    boolean[] satChanged = {false};
    Popup p = new Popup(title, false);
    p.row(Popup.text(label, 22, () -> String.format(Locale.ROOT, "%.2f", loc[0])));
    p.row(Popup.slider(-1.0f, 1.0f, 0.01f, loc[0], v -> loc[0] = v));
    if (saturation) saturationRows(p, c, satChanged);
    p.button("Cancel", false, p::close);
    p.button("Save", true, () -> {
      global.addProperty("location", loc[0]);
      if (BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateGlobal(c.type, global);
      p.close();
    });
    return p.onClose(() -> sendData(c, satChanged));
  }

  /**
   * {@code jZ} (jz_1.java:28-110): the location dropdown (Arm / Back, {@code adh_0}, default Arm), Saturation, and for
   * shields Height ({@code %.2f}) with its slider -0.5..1.5 (step 0.01). On close a location or height change sends the
   * global data ({@code aCY.a(type, global)}, {@code shield_height} written first), a saturation change the item's.
   */
  private static Popup armOrBack(Cosmetic c, String title, String label, boolean saturation) {
    JsonObject global = global(c);
    String[] values = {"ARM", "BACK"}, names = {"Arm", "Back"};
    int start = global.get("location") instanceof JsonPrimitive v && "BACK".equals(v.getAsString()) ? 1 : 0;
    float[] height = {global.get("shield_height") instanceof JsonPrimitive v && v.isNumber() ? v.getAsFloat() : 0.0f};
    boolean[] changed = {false}, satChanged = {false};
    Popup p = new Popup(title, false);
    p.row(Popup.dropdown(label, names, start, i -> {
      global.addProperty("location", values[i]);
      changed[0] = true;
    }));
    if (saturation) saturationRows(p, c, satChanged);
    if (c.type == CosmeticType.SHIELD) {
      p.row(Popup.text("Height", () -> String.format(Locale.ROOT, "%.2f", height[0])));
      p.row(Popup.slider(-0.5f, 1.5f, 0.01f, height[0], v -> {
        height[0] = v;
        changed[0] = true;
      }));
    }
    return p.onClose(() -> {
      if (changed[0]) {
        if (c.type == CosmeticType.SHIELD) global.addProperty("shield_height", height[0]);
        if (BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateGlobal(c.type, global);
      }
      sendData(c, satChanged);
    });
  }

  /** {@code ki_2} (ki_2.java:23-70): Saturation Settings, sent on close when changed. */
  private static Popup saturation(Cosmetic c) {
    boolean[] changed = {false};
    Popup p = new Popup("Saturation Settings", false);
    saturationRows(p, c, changed);
    return p.onClose(() -> sendData(c, changed));
  }

  /**
   * {@code jY} (jy_1.java:25-80): Arm Band Position (Left / Right, {@code adi_0.a}, default Right), which is written
   * into {@code armBandData} and sent at once ({@code aCY.P}); Saturation, sent on close.
   */
  private static Popup armBand(Cosmetic c, boolean saturation) {
    String hand = "RIGHT";
    if (c.data != null && c.data.get("armBandData") instanceof JsonPrimitive raw) {
      try {
        JsonObject o = GSON.fromJson(raw.getAsString(), JsonObject.class);
        if (o != null && o.get("hand") instanceof JsonPrimitive h) hand = h.getAsString();
      } catch (RuntimeException bad) {
        // Badlion logs and keeps the default
      }
    }
    String[] values = {"LEFT", "RIGHT"}, names = {"Left", "Right"};
    boolean[] satChanged = {false};
    Popup p = new Popup("Arm Band Settings", false);
    p.row(Popup.dropdown("Arm Band Position", names, "LEFT".equals(hand) ? 0 : 1, i -> {
      JsonObject band = new JsonObject();
      band.addProperty("hand", values[i]);
      data(c).addProperty("armBandData", band.toString());
      if (BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateData(c);
    }));
    if (saturation) saturationRows(p, c, satChanged);
    return p.onClose(() -> sendData(c, satChanged));
  }

  /**
   * {@code adn_0}: a companion's settings, the {@code petData} JSON string in the item's data ({@code aCV.a(adn_0)},
   * aCV.java:359-373), with {@code adn_0()}'s defaults.
   */
  private static final class PetData {
    boolean animationEnabled = true;
    long animationDelay = 0L;
    String side = "RIGHT";
    String pose = "SHOULDER";
    String petName = "";
    JsonElement petSkin;
    float nameTagScale = 1.0f;
    float offsetX, offsetY, offsetZ;
  }

  /**
   * {@code kh_2} (kh_2.java:54-290), Companion Settings: Companion Name (up to 16 letters, digits, {@code _} and spaces),
   * Saturation, Tag Scale (0.5-1.5), Animation Enabled, Animation Delay (0-5 s, pets only), the "Mini Me will be
   * opposite" note when a Mini Me sits beside an active pet, Pose (Shoulder Left/Right, Floating Left/Right, Head; side
   * only for pets), X/Y/Z Offset (-0.3..0.3). Every edit is written into {@code petData} at once ({@code qw()}) and sent
   * on close. Not ported (see DESIGN): the Mini Me's Companion Skin field and its Reload Skin Automatically toggle (a
   * Mojang profile lookup for another player's skin), and the per-pet emote keybinds ({@code fe_0}).
   */
  private static Popup companion(Cosmetic c, boolean saturation) {
    boolean mini = c.type == CosmeticType.PLAYER_PET;
    PetData pet = null;
    if (c.data != null && c.data.get("petData") instanceof JsonPrimitive raw) {
      try {
        pet = GSON.fromJson(raw.getAsString(), PetData.class);
      } catch (RuntimeException bad) {
        // defaults
      }
    }
    PetData d = pet == null ? new PetData() : pet;
    // Cj starts true: the name field's listener runs when its text is first set (ck(petData.buz()) -> lA, qw), so
    // Badlion sends the companion data on every close (seen live: updateCosmetic with petData after an unchanged close)
    boolean[] changed = {true}, satChanged = {false};
    Runnable write = () -> { // qw(): aCV.a(petData), Cj = true
      data(c).addProperty("petData", GSON.toJson(d));
      changed[0] = true;
    };
    boolean opposite = mini && owned().stream().anyMatch(o -> o.type == CosmeticType.PET && o.active);
    DecimalFormat two = new DecimalFormat("0.00");
    Popup p = new Popup("Companion Settings", true);
    data(c).addProperty("petData", GSON.toJson(d)); // qw() from the name field's first set
    p.row(Popup.spaced(Popup.field("Companion Name", "No name", d.petName, 16, name -> {
      // kh_2.java:58, 101-104: a name matching ^[\w| ]{1,16} is kept as typed ('|' allowed); others lose what isn't \w or space
      d.petName = NAME.matcher(name).matches() ? name : name.replaceAll("[^\\w ]", "");
      write.run();
    })));
    if (saturation) saturationRows(p, c, satChanged);
    if (mini) { // kh_2 rows 3-4, Mini Me only
      p.row(Popup.spaced(skinRow(c, d, write)));
      p.row(Popup.spaced(Popup.toggle("Reload Skin Automatically", blcosmetics.BadlionConfig.autoUpdatePlayerPetSkin, on -> {
        blcosmetics.BadlionConfig.autoUpdatePlayerPetSkin = on; // de_1.iu(), saved with the settings (fB)
        blcosmetics.BadlionConfig.saveNow();
      })));
    }
    p.row(Popup.spaced(Popup.handleSlider("Tag Scale", 0.5f, 0.5f, 1.5f, d.nameTagScale, v -> { d.nameTagScale = v; write.run(); }, () -> two.format(d.nameTagScale))));
    p.row(Popup.spaced(Popup.toggle("Animation Enabled", d.animationEnabled, on -> {
      d.animationEnabled = on;
      write.run();
    })));
    if (!mini) {
      p.row(Popup.spaced(Popup.handleSlider("Animation Delay", 0.35f, 0.0f, 5.0f, d.animationDelay / 1000.0f, v -> { d.animationDelay = (long) (v * 1000.0f); write.run(); },
          () -> two.format(d.animationDelay / 1000.0f))));
    }
    p.row(Popup.spaced(opposite ? Popup.note("Mini Me will be opposite to your other companion!") : Popup.blank()));
    // ad()/ae(): side-changeable poses list both sides unless this is a Mini Me beside a pet
    java.util.List<String> poses = new java.util.ArrayList<>();
    String[][] all = {{"SHOULDER", "Shoulder"}, {"AIR", "Floating"}, {"HEAD", "Head"}};
    for (String[] pose : all) {
      if (!pose[0].equals("HEAD") && !opposite) {
        poses.add(pose[1] + " Left");
        poses.add(pose[1] + " Right");
      } else poses.add(pose[1]);
    }
    String current = java.util.Arrays.stream(all).filter(a -> a[0].equals(d.pose)).findFirst().orElse(all[0])[1];
    if (!d.pose.equals("HEAD") && !opposite) current += " " + ("LEFT".equals(d.side) ? "Left" : "Right");
    p.row(Popup.spaced(Popup.dropdown("Pose", poses.toArray(String[]::new), poses.indexOf(current), i -> {
      String[] parts = poses.get(i).split(" ");
      for (String[] pose : all) if (pose[1].equals(parts[0])) d.pose = pose[0];
      if (parts.length > 1) d.side = parts[1].toUpperCase(Locale.ROOT);
      write.run();
    })));
    p.row(Popup.spaced(Popup.handleSlider("X Offset", 0.5f, -0.3f, 0.3f, d.offsetX, v -> { d.offsetX = v; write.run(); }, () -> two.format(d.offsetX))));
    p.row(Popup.spaced(Popup.handleSlider("Y Offset", 0.5f, -0.3f, 0.3f, d.offsetY, v -> { d.offsetY = v; write.run(); }, () -> two.format(d.offsetY))));
    p.row(Popup.spaced(Popup.handleSlider("Z Offset", 0.5f, -0.3f, 0.3f, d.offsetZ, v -> { d.offsetZ = v; write.run(); }, () -> two.format(d.offsetZ))));
    return p.onClose(() -> {
      if (changed[0] || satChanged[0]) sendData(c, new boolean[] {true});
    });
  }

  /** {@code kh_2.Cv} / {@code Cu}: what the skin field keeps, and the names it looks up. */
  private static final java.util.regex.Pattern SKIN_NAME = java.util.regex.Pattern.compile("^\\w{3,16}$");
  /** {@code kh_2}'s reload tooltip (kh_2.java:91). */
  private static final String RELOAD_HELP = "If the player whose skin your companion is using changes their username or their skin,\n"
      + "the changes will not automatically be reflected on your companion (the old skin is used),\n"
      + "a reload is required to stay up to date. You can also enable the 'Reload Skin Automatically'\n"
      + "option in order to do this automatically, every time you launch the game.\n"
      + "This option will ensure that the skin of your companion always matches the skin of the target player.";
  /** {@code adn_0.skinLoading}. */
  private static volatile boolean skinLoading;

  /**
   * {@code kh_2} row 3 (kh_2.java:127-146, 207-232): "Companion Skin", the reload button ({@code qv}: the current skin
   * looked up again) and the name field (16 letters; non-word characters dropped as typed). Enter submits: empty or your
   * own name goes back to your skin (sent on close); a name of 3-16 word characters is looked up and, once found, written
   * and sent at once ({@code aCY.P}); a failed lookup leaves everything as it was, with Badlion's warning.
   */
  private static Popup.Row skinRow(Cosmetic c, PetData d, Runnable write) {
    return new Popup.Row() {
      final Widgets.Search field = new Widgets.Search("", 16, skinName(d));
      int fieldColor = Widgets.WHITE;

      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        label("Companion Skin", x, y, w);
        float lw = Fonts.width(Fonts.Face.MENU, Gui.px(22), "Companion Skin"), is = Gui.px(18);
        float ix = x + lw + Gui.px(8), iy = y + (Gui.px(50) - is) / 2;
        Gui.texture("blc/textures/gui/icon/reload.png", ix, iy, is, is, Widgets.WHITE);
        screen.click(ix, iy, is, is, () -> {
          if (d.petSkin instanceof JsonObject skin && skin.has("uuid") && skin.has("name"))
            lookup(java.util.UUID.fromString(skin.get("uuid").getAsString()), skin.get("name").getAsString());
        });
        Gui3Screen.tooltip(RELOAD_HELP, ix, iy, is, is, mx, my);
        float sub = (w - Gui.px(16)) * 0.5f, fw = sub - Gui.px(16), fh = Gui.px(34);
        float fx = x + w - Gui.px(8) - sub + Gui.px(8), fy = y + (Gui.px(50) - fh) / 2;
        field.draw(fx, fy, fw, fh, mx, my);
        if (fieldColor != Widgets.WHITE) Gui.outline(fx, fy, fw, fh, 1, Gui.px(5), fieldColor);
        screen.click(fx, fy, fw, fh, () -> field.click(fx, fy, fw, fh, mx, my));
        if (field.focused()) Popup.focus = (ch, k) -> {
          if (k == org.lwjgl.input.Keyboard.KEY_RETURN) {
            submit(field.query());
            return;
          }
          if (field.key(ch, k)) { // z(...): trimmed, non-word characters dropped, the field white again
            String kept = field.query().trim().replaceAll("\\W", "");
            if (!kept.equals(field.query())) field.set(kept);
            fieldColor = Widgets.WHITE;
          }
        };
      }

      private void submit(String name) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (name.isEmpty() || name.equalsIgnoreCase(mc.getSession().getUsername())) {
          d.petSkin = null; // petData.a(null), qw()
          write.run();
          return;
        }
        if (SKIN_NAME.matcher(name).matches()) lookup(null, name);
      }

      /** {@code kh_2.b(uuid, name)} → {@code adn_0.a(...)}. */
      private void lookup(java.util.UUID uuid, String name) {
        if (skinLoading) {
          Toasts.show(Toasts.Kind.INFO, "Player Companion", "Your Player Companion's skin is already being loaded, please wait.", 5000L);
          return;
        }
        skinLoading = true;
        blcosmetics.account.PetSkins.resolve(uuid, name).whenComplete((skin, error) -> net.minecraft.client.Minecraft.getInstance().executeTask(() -> {
          skinLoading = false;
          if (skin != null) {
            d.petSkin = skin;
            write.run();
            sendData(c, new boolean[] {true});
            field.set(skin.get("name").getAsString());
          } else {
            Throwable t = error instanceof java.util.concurrent.CompletionException ce && ce.getCause() != null ? ce.getCause() : error;
            Toasts.warning("Warning", "An unknown error occurred while loading your Player Companion's skin (does the player '" + name
                + "' exist?), changes have not been saved.\nError: " + (t == null ? "Unable to fetch skin data, check logs for more info" : t.getMessage()));
            fieldColor = 0xFFFF0000;
          }
        }));
      }
    };
  }

  private static String skinName(PetData d) {
    return d.petSkin instanceof JsonObject skin && skin.has("name") ? skin.get("name").getAsString() : "";
  }

  /**
   * {@code BT.d(aCV)}: the colour back to the catalog default, static, written into the data ({@code awr()}) and sent
   * ({@code aCY.P}).
   */
  private static void resetColor(Cosmetic c, Catalog.Def def) {
    data(c).addProperty("color", def.defaultColor.argb()); // BT.d: (int) (x * 255f) per channel
    if (BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateData(c);
  }
}
