package blcosmetics.spray;

import blcosmetics.BadlionCosmetics;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import net.minecraft.client.resource.metadata.ResourceMetadataSection;
import net.minecraft.client.resource.metadata.ResourceMetadataSerializers;
import net.minecraft.client.resource.pack.ResourcePack;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundContainer;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.system.SoundRegistry;
import net.minecraft.resource.Identifier;

/**
 * The spray sound: Badlion's {@code assets/minecraft/blc/sounds/sounds.json} maps {@code badlion.spray} to
 * {@code sounds/spray.ogg} (no category, so master; volume and pitch 1). The mod adds that event to the sound registry
 * after every sound reload, and a built-in resource pack of its own ({@link Pack}, in Minecraft's required packs, like
 * the vanilla default pack) serves the ogg from Badlion's assets ({@code assets/minecraft/sounds/spray.ogg}) under the
 * mod's namespace. Whatever loads the sound reads it through the resource manager: vanilla's sound engine, OneClient's
 * SoundFix and OSL's resource manager alike (a {@code SoundEngine.getSoundUrl} hook didn't reach SoundFix: live, stage 8).
 */
public final class SpraySound {
  private SpraySound() {}

  /** Where the event's one sound lives, served by {@link Pack}. */
  static final Identifier FILE = new Identifier("blcosmetics", "sounds/spray.ogg");
  private static final String ASSET = "assets/minecraft/sounds/spray.ogg";
  private static final Pack PACK = new Pack();

  /** From {@code SoundManager.reload}: the {@code badlion.spray} event ({@code SoundManager.register}'s pool). */
  public static void register(SoundRegistry registry) {
    SoundPool pool = new SoundPool(Sprays.SOUND, 1.0, 1.0, SoundCategory.MASTER);
    Sound sound = new Sound(FILE, 1.0, 1.0, false);
    pool.add(new SoundContainer<Sound>() {
      @Override public int getWeight() { return 1; }
      @Override public Sound get() { return new Sound(sound); }
    });
    registry.add(pool);
  }

  /** From {@code Minecraft.reloadResources}: puts the pack among the required packs once, before they are read. */
  public static void addPack(List<ResourcePack> required) {
    if (!required.contains(PACK)) required.add(PACK);
    var source = BadlionCosmetics.assets();
    if (source != null) source.prefetch(ASSET); // a CDN chunk: fetched in the background before the first spray
  }

  /** The one-file pack: {@code blcosmetics:sounds/spray.ogg} from Badlion's assets (read when asked, not at reload). */
  static final class Pack implements ResourcePack {
    @Override
    public InputStream getResource(Identifier id) throws java.io.IOException {
      byte[] bytes = FILE.equals(id) ? read() : null;
      if (bytes == null) throw new FileNotFoundException(id.toString());
      return new ByteArrayInputStream(bytes);
    }

    @Override public boolean hasResource(Identifier id) {
      var source = BadlionCosmetics.assets();
      return FILE.equals(id) && source != null && source.exists(ASSET); // no read: this runs on the reload's thread
    }
    @Override public Set<String> getNamespaces() { return Set.of("blcosmetics"); }
    @Override public <T extends ResourceMetadataSection> T getMetadataSection(ResourceMetadataSerializers s, String section) { return null; }
    @Override public java.awt.image.BufferedImage getIcon() throws java.io.IOException { throw new FileNotFoundException("pack.png"); }
    @Override public String getName() { return "Badlion Cosmetics"; }

    /** The ogg, or null; never waits for a CDN download (a chunk still on its way: prefetched, no sound this time). */
    private static byte[] read() {
      var source = BadlionCosmetics.assets();
      if (source == null) return null;
      if (!source.ready(ASSET)) {
        source.prefetch(ASSET);
        return null;
      }
      try {
        return source.read(ASSET).orElse(null);
      } catch (java.io.IOException e) {
        return null; // a CDN part that can't be fetched: no sound, as with no file
      }
    }
  }
}
