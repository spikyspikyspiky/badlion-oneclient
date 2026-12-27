package blcosmetics.emote;

import blcosmetics.BadlionCosmetics;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Your emote slots, {@code di_1} (research/src/net/badlion/a/di_1.java): the {@code emotes} array (default
 * {@code ["default","","","","",""]}), the runtime copy with unowned slots blanked and trailing blanks trimmed
 * ({@code validate()}, di_1.java:84-104), and {@code infiniteEmotes}. Badlion keeps this in the mod profile
 * ({@code BLClient-Mod-Profiles/<profile>.zip} data.json {@code emoteSettings}); the mod keeps its own copy in
 * {@code config/blcosmetics/emotes.json}, imported once from Badlion's active profile when a Badlion install has one.
 * Badlion's favourites live in the same file here ({@code favoriteEmotes}).
 */
public final class EmoteSlots {
  static final String[] DEFAULT = {"default", "", "", "", "", ""};
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

  private final Path file;
  private String[] emotes = Arrays.copyOf(DEFAULT, DEFAULT.length);
  private volatile String[] runtime = Arrays.copyOf(DEFAULT, DEFAULT.length);
  private final List<String> infinite = new ArrayList<>();
  private final List<String> favorites = new ArrayList<>();
  /** {@code emoteKeybindConfigs}: each emote's own bind ({@link blcosmetics.ui.ItemBinds}). */
  private final blcosmetics.ui.ItemBinds.Store binds = new blcosmetics.ui.ItemBinds.Store(this::save);

  EmoteSlots(Path file) {
    this.file = file;
  }

  /** Loads the mod's copy, or imports Badlion's slots once ({@code minecraft} = Badlion's game dir) and saves them. */
  void load(Path minecraft) {
    try {
      if (Files.exists(file)) {
        read(new JsonParser().parse(Files.readString(file)).getAsJsonObject());
        return;
      }
      JsonObject badlion = badlionEmoteSettings(minecraft);
      if (badlion != null) {
        read(badlion);
        BadlionCosmetics.LOG.info("Imported Badlion's emote slots");
      }
      save();
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't load emote slots: {}", e.getClass().getSimpleName());
    }
  }

  private void read(JsonObject o) {
    if (o.get("emotes") instanceof JsonArray a) {
      emotes = new String[a.size()];
      for (int i = 0; i < a.size(); i++) emotes[i] = a.get(i).isJsonNull() ? "" : a.get(i).getAsString();
    }
    infinite.clear();
    if (o.get("infiniteEmotes") instanceof JsonArray a) for (JsonElement e : a) infinite.add(e.getAsString());
    favorites.clear();
    if (o.get("favoriteEmotes") instanceof JsonArray a) for (JsonElement e : a) favorites.add(e.getAsString());
    binds.read(o.get("emoteKeybindConfigs"));
  }

  /** The per-emote binds. */
  public blcosmetics.ui.ItemBinds.Store binds() {
    return binds;
  }

  /**
   * Badlion's {@code emoteSettings} from the profile named in {@code badlion_settings.json} ({@code activeModProfile},
   * else Vanilla), read only.
   */
  static JsonObject badlionEmoteSettings(Path minecraft) throws Exception {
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
        return root.get("emoteSettings") instanceof JsonObject e ? e : null;
      }
    }
  }

  synchronized void save() {
    try {
      JsonObject o = new JsonObject();
      JsonArray e = new JsonArray();
      for (String s : emotes) e.add(s);
      o.add("emotes", e);
      o.add("infiniteEmotes", GSON.toJsonTree(infinite));
      o.add("favoriteEmotes", GSON.toJsonTree(favorites));
      o.add("emoteKeybindConfigs", binds.write());
      blcosmetics.AtomicFiles.write(file, GSON.toJson(o)); // a crash mid-write can't truncate the slots (A8-L8)
    } catch (Exception ex) {
      BadlionCosmetics.LOG.warn("Couldn't save emote slots: {}", ex.getClass().getSimpleName());
    }
  }

  /** {@code validate()}: unowned slots blank, trailing blanks trimmed. */
  void validate(Predicate<String> owned) {
    String[] s = Arrays.copyOf(emotes, emotes.length);
    for (int i = 0; i < s.length; ++i) if (!owned.test(s[i])) s[i] = "";
    int n = s.length - 1;
    while (n >= 0 && s[n].isEmpty()) --n;
    if (n != s.length - 1) s = Arrays.copyOf(s, n + 1);
    runtime = s;
  }

  /** {@code T(n)}: the runtime slot's emote id, or "". */
  public String slot(int n) {
    String[] r = runtime;
    return n < 0 || n >= r.length ? "" : r[n];
  }

  /** {@code iT()}: runtime slot count. */
  public int count() {
    return runtime.length;
  }

  /**
   * {@code b(n, id)} (di_1.java:142-163): sets a slot (growing the array with blanks) if the emote is owned and playable,
   * or clears it with "".
   */
  void set(int n, String id, Predicate<String> owned, java.util.Set<String> playable) {
    if (n < 0) return;
    if (!owned.test(id) && !id.isEmpty()) return;
    if (n >= emotes.length) {
      String[] grown = Arrays.copyOf(emotes, n + 1);
      for (int i = emotes.length; i < grown.length; ++i) grown[i] = "";
      emotes = grown;
    }
    if (playable.contains(id) || id.isEmpty()) {
      emotes[n] = id;
      validate(owned);
      save();
    }
  }

  /** {@code W(id)} without the "all infinite" setting: the per-emote infinite flag. */
  public boolean infinite(String id) {
    return infinite.contains(id);
  }

  void setInfinite(String id, boolean on) {
    if (on) infinite.add(id);
    else infinite.remove(id);
    save();
  }

  public boolean favorite(String id) {
    return favorites.contains(id);
  }

  void setFavorite(String id, boolean on) {
    if (on) favorites.add(id);
    else favorites.remove(id);
    save();
  }
}
