package blcosmetics.spray;

import blcosmetics.BadlionCosmetics;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Your spray slots, {@code ed_2} (research/src/net/badlion/a/ed_2.java): the {@code sprays} array (default
 * {@code ["40","","","","",""]}) and its runtime copy with sprays you don't own blanked and trailing blanks trimmed
 * ({@code validate()}). Badlion keeps them in the mod profile's {@code spraySettings}; the mod keeps its own copy in
 * {@code config/blcosmetics/sprays.json}, imported once from Badlion's active profile as the emote slots are, with
 * the per-spray binds ({@code sprayKeybindConfigs}).
 */
public final class SpraySlots {
  static final String[] DEFAULT = {"40", "", "", "", "", ""};
  private static SpraySlots instance;

  private final Path file;
  private String[] sprays = Arrays.copyOf(DEFAULT, DEFAULT.length);
  private volatile String[] runtime = Arrays.copyOf(DEFAULT, DEFAULT.length);
  /** {@code sprayKeybindConfigs}: each spray's own bind ({@link blcosmetics.ui.ItemBinds}). */
  private final blcosmetics.ui.ItemBinds.Store binds = new blcosmetics.ui.ItemBinds.Store(this::save);

  private SpraySlots(Path file) {
    this.file = file;
  }

  /** Loads (or imports) the slots; called once the catalog is up. */
  public static synchronized void init(Path dir, Path badlionGameDir) {
    SpraySlots s = new SpraySlots(dir.resolve("sprays.json"));
    s.load(badlionGameDir);
    s.validate(); // the runtime slots against what is owned so far; sign-in checks them again
    instance = s;
  }

  /** The slots, or null before {@link #init}. */
  public static SpraySlots get() {
    return instance;
  }

  private void load(Path minecraft) {
    try {
      if (Files.exists(file)) {
        read(new JsonParser().parse(Files.readString(file)).getAsJsonObject());
        return;
      }
      JsonObject badlion = badlionSpraySettings(minecraft);
      if (badlion != null) {
        read(badlion);
        BadlionCosmetics.LOG.info("Imported Badlion's spray slots");
      }
      save();
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't load spray slots: {}", e.getClass().getSimpleName());
    }
  }

  private void read(JsonObject o) {
    if (o.get("sprays") instanceof JsonArray a) {
      sprays = new String[a.size()];
      for (int i = 0; i < a.size(); i++) sprays[i] = a.get(i).isJsonNull() ? "" : a.get(i).getAsString();
    }
    binds.read(o.get("sprayKeybindConfigs"));
  }

  /** The per-spray binds. */
  public blcosmetics.ui.ItemBinds.Store binds() {
    return binds;
  }

  /** Badlion's {@code spraySettings} from the active mod profile (read only), as {@code EmoteSlots} reads emotes. */
  private static JsonObject badlionSpraySettings(Path minecraft) throws Exception {
    if (minecraft == null) return null;
    Path profiles = minecraft.resolve("BLClient-Mod-Profiles");
    String name = "Vanilla";
    Path settings = minecraft.resolve("badlion_settings.json");
    if (Files.exists(settings)) {
      JsonElement s = new JsonParser().parse(Files.readString(settings));
      if (s.isJsonObject() && s.getAsJsonObject().get("activeModProfile") instanceof com.google.gson.JsonPrimitive p) name = p.getAsString();
    }
    Path zip = profiles.resolve(name + ".zip");
    if (!Files.exists(zip)) zip = profiles.resolve("Vanilla.zip");
    if (!Files.exists(zip)) return null;
    try (ZipFile z = new ZipFile(zip.toFile())) {
      ZipEntry data = z.getEntry("data.json");
      if (data == null) return null;
      try (InputStream in = z.getInputStream(data)) {
        JsonObject root = new JsonParser().parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        return root.get("spraySettings") instanceof JsonObject e ? e : null;
      }
    }
  }

  private synchronized void save() {
    try {
      JsonObject o = new JsonObject();
      JsonArray a = new JsonArray();
      for (String s : sprays) a.add(s);
      o.add("sprays", a);
      o.add("sprayKeybindConfigs", binds.write());
      blcosmetics.AtomicFiles.write(file, new GsonBuilder().setPrettyPrinting().create().toJson(o)); // A8-L8
    } catch (Exception ex) {
      BadlionCosmetics.LOG.warn("Couldn't save spray slots: {}", ex.getClass().getSimpleName());
    }
  }

  /** {@code ed_2.V(id)}: the id parses and you own the spray ({@code aFM.X}). */
  public static boolean usable(String id) {
    try {
      return Sprays.owns(Integer.parseInt(id));
    } catch (NumberFormatException e) {
      return false;
    }
  }

  /** {@code ed_2.validate()}: sprays you don't own blank, trailing blanks trimmed. */
  public void validate() {
    String[] s = Arrays.copyOf(sprays, sprays.length);
    for (int i = 0; i < s.length; ++i) if (!usable(s[i])) s[i] = "";
    int n = s.length - 1;
    while (n >= 0 && s[n].isEmpty()) --n;
    if (n != s.length - 1) s = Arrays.copyOf(s, n + 1);
    runtime = s;
  }

  /** {@code ed_2.U(n)}: the runtime slot's spray id, or "". */
  public String slot(int n) {
    String[] r = runtime;
    return n < 0 || n >= r.length ? "" : r[n];
  }

  /** {@code ed_2.iT()}. */
  public int count() {
    return runtime.length;
  }

  /** {@code ed_2.d(n, id)}: sets a slot (growing the array with blanks) to a spray you own, or clears it with "". */
  public void set(int n, String id) {
    if (n < 0) return;
    if (!usable(id) && !id.isEmpty()) return;
    if (n >= sprays.length) {
      String[] grown = Arrays.copyOf(sprays, n + 1);
      for (int i = sprays.length; i < grown.length; ++i) grown[i] = "";
      sprays = grown;
    }
    sprays[n] = id;
    validate();
    save();
  }

  /** {@code ed_2.W(n)}: the slot's spray, or null. */
  public Sprays.Def spray(int n) {
    try {
      return Sprays.def(Integer.parseInt(slot(n)));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** {@code ed_2.T(id)}: the spray's name, else the id itself. */
  public static String title(String id) {
    try {
      Sprays.Def d = Sprays.def(Integer.parseInt(id));
      return d == null ? id : d.name();
    } catch (NumberFormatException e) {
      return id;
    }
  }
}
