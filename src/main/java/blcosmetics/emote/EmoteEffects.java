package blcosmetics.emote;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.resource.Identifier;

/**
 * The emotes' own code: Badlion's {@code Emote} subclasses (research/src/net/badlion/clientcommon/emotes/emotes/**),
 * picked by emotes.json's {@code classImpl}. {@link Effect#start} and {@link Effect#stop} run where {@code o_0} calls
 * {@code startAnimation}/{@code stopAnimation} (o_0.java:186, 524, 588, 593), {@link Effect#progress} every frame the
 * emote draws while the game isn't paused, inside the emote's root transform (o_0.java:216-219), with the action's
 * frame ({@code (int) ew.u(0)}) and the partial tick. Like Badlion's, one instance per emotes.json entry is shared by
 * everyone playing it (its fields too). 1.8 branches only.
 */
public final class EmoteEffects {
  private EmoteEffects() {}

  /** {@code Emote.rand}: one generator for every emote. */
  static final Random RAND = new Random();

  /** The effect for an emotes.json entry: its {@code classImpl}, and the props of a {@code PropEmote}. */
  static Effect of(String classImpl, List<String> props) {
    String name = classImpl == null ? "" : classImpl.substring(classImpl.lastIndexOf('.') + 1);
    Effect e = switch (name) {
      case "PropEmote" -> new Prop();
      case "AvatarV2Emote" -> new AvatarV2();
      case "CaptureEmote" -> new Capture();
      case "PuddleEmote" -> new Puddle();
      case "RainEmote" -> new Rain();
      case "ChimneyEmote" -> new Chimney();
      case "CoalEmote" -> new Coal();
      case "IceSkatingEmote" -> new IceSkating();
      case "IcebergEmote" -> new Iceberg();
      case "PresentEmote" -> new Present();
      case "SnowballEmote" -> new Snowball();
      case "SnowingEmote" -> new Snowing();
      case "AvatarEmote" -> new Avatar();
      case "CryingEmote" -> new Crying();
      case "DisgustedEmote" -> new Disgusted();
      case "LightningEmote" -> new Lightning();
      case "PartyPopperEmote" -> new PartyPopper();
      case "PopcornEmote" -> new Popcorn();
      case "PureSaltEmote" -> new PureSalt();
      case "RockPaperScissorsEmote" -> new RockPaperScissors();
      case "SmokeBombEmote" -> new SmokeBomb();
      case "SneezeEmote" -> new Sneeze();
      case "StarPowerEmote" -> new StarPower();
      case "SwissHorn" -> new SwissHorn();
      case "FrankensteinEmote" -> new Frankenstein();
      case "RisingFromDeadEmote" -> new RisingFromDead();
      case "TrickOrTreatEmote" -> new TrickOrTreat();
      case "ChampagneEmote" -> new Champagne();
      case "Fireworks2021Emote" -> new Fireworks(true);
      case "FireworksEmote" -> new Fireworks(false);
      case "WateringCanEmote" -> new WateringCan();
      case "HuntEmote" -> new Hunt();
      case "PumpkinEmote" -> new Pumpkin();
      case "TurkeyEmote" -> new Turkey();
      case "BlowKissEmote" -> new BlowKiss();
      case "HeartbrokenEmote" -> new Heartbroken();
      case "RoseEmote" -> new Rose();
      default -> new Effect();
    };
    // Gson fills PropEmote.props from emotes.json over what the constructor added (every prop emote lists its props).
    if (e instanceof Prop p && props != null) {
      p.props.clear();
      p.props.addAll(props);
    }
    return e;
  }

  /** {@code Emote}: no extras ({@code armatures} is never filled for a catalog emote). */
  public static class Effect {
    public void start(EmoteContext c) {}

    public void stop(EmoteContext c) {}

    public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {}

    /** {@code Emote.position}: {@code eh.a(ea.pF.get(bone), x, y, z, partial)}. */
    static Vec4 position(EmoteContext c, Bobj.Armature a, String bone, float x, float y, float z, float partial) {
      return c.position(a.bones.get(bone), x, y, z, partial);
    }

    /** {@code Emote.direction(eh, eb, partial)}: {@code direction(eh, eb, 0, 0.1, 0, partial)}. */
    static Vec4 direction(EmoteContext c, Bobj.Bone b, float partial) {
      return direction(c, b, 0.0f, 0.1f, 0.0f, partial);
    }

    /** {@code Emote.direction}: the bone's offset (x, y, z) minus its origin, both in the world; in the context's vector. */
    static Vec4 direction(EmoteContext c, Bobj.Bone b, float x, float y, float z, float partial) {
      Vec4 v = c.position(b, 0.0f, 0.0f, 0.0f, partial);
      float f6 = v.x, f7 = v.y, f8 = v.z;
      v = c.position(b, x, y, z, partial);
      v.set(v.x - f6, v.y - f7, v.z - f8, v.w);
      return v;
    }

    /** {@code Emote.spawnParticle}: a particle with a random velocity of up to {@code spread} per axis. */
    static void spawnParticle(EmoteContext c, EmoteParticle type, double x, double y, double z, float spread) {
      double d5 = RAND.nextDouble() * (double) spread * 2.0 - (double) spread;
      double d6 = RAND.nextDouble() * (double) spread * 2.0 - (double) spread;
      double d7 = RAND.nextDouble() * (double) spread * 2.0 - (double) spread;
      c.particle(type, x, y, z, d5, d6, d7);
    }

    /** {@code Emote.rand(f)}. */
    static float rand(float f) {
      return RAND.nextFloat() * f - f / 2.0f;
    }

    /** {@code Emote.tick(n)}: Blender frames at 30 fps to ticks. */
    static int tick(int n) {
      return (int) ((float) n / 30.0f * 20.0f);
    }

    /** {@code db.minecraft.UX().a(vm, count, meta)}: an item by registry name. */
    static ItemStack item(String key, int meta) {
      Item i = Item.byKey(key);
      return new ItemStack(i, 1, meta);
    }

    /** {@code UX().b(UY)} / {@code j(name, true)}: a block's item. */
    static ItemStack block(String key) {
      return new ItemStack(Block.byKey(key), 1, 0);
    }
  }

  /** {@code agw_2.f}: 0 outside (a, d), rising to 1 over (a, b), 1 until c, falling over (c, d). */
  static float ramp(float t, float a, float b, float c, float d) {
    if (t < a || t > d) return 0.0f;
    if (t < b) return (t - a) / (b - a);
    if (t > c) return 1.0f - (t - c) / (d - c);
    return 1.0f;
  }

  /** {@code agw_2.e(a, b, t)}. */
  static float lerp(float a, float b, float t) {
    return a + (b - a) * t;
  }

  /** {@code PropEmote}: its props shown while it plays (PropEmote.java:36-54). */
  public static class Prop extends Effect {
    final List<String> props = new ArrayList<>();

    Prop props(String... names) {
      props.addAll(List.of(names));
      return this;
    }

    @Override public void start(EmoteContext c) {
      setVisible(c, true);
    }

    @Override public void stop(EmoteContext c) {
      setVisible(c, false);
    }

    void setVisible(EmoteContext c, boolean visible) {
      for (String p : props) {
        c.loadProp(p);
        ModelConfig.Mesh m = c.mesh(p);
        if (m != null) m.visible = visible;
      }
    }

    /** {@code eh.q(name).texture = ...} for a prop (the grave bases' block textures). */
    static void texture(EmoteContext c, String prop, String texture) {
      ModelConfig.Mesh m = c.mesh(prop);
      if (m != null) m.texture = "minecraft:" + texture;
    }
  }

  // ---- anime ----

  static final class AvatarV2 extends Effect {
    private final ItemStack stone = item("stone", 0); // UX().a(UY.STONE, 1, 0): the block's item
    private float radius = 0.0f;

    @Override public void start(EmoteContext c) {
      radius = 0.0f;
      super.start(c);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 < 115) {
        Vec4 v2 = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2).sub(0.1f, 0.5f, 0.1f, 0.0f);
        v2.add(RAND.nextFloat() / 4.0f, RAND.nextBoolean() ? 0.0f : RAND.nextFloat(), RAND.nextFloat() / 4.0f, 0.0f);
        c.particle(EmoteParticle.SMOKE, v2.x, v2.y, v2.z, 0.0, 0.025, 0.0);
      }
      if (n2 == 15) ring(c, a, f2, EmoteParticle.CLOUD);
      if (n2 == 45) ring(c, a, f2, EmoteParticle.FLAME);
      if (n2 >= 70 && n2 <= 85 && n2 % 2 == 0) {
        if (n2 == 70) radius = 0.0f;
        double d5 = 0.25132741228718347;
        for (int n3 = 0; n3 < 25; ++n3) {
          double d2 = d5 * (double) n3;
          Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2).sub(0.1f, 0.5f, 0.1f, 0.0f)
              .add(radius * (float) Math.cos(d2), 0.5f, radius * (float) Math.sin(d2), 0.0f);
          c.particle(EmoteParticle.WATER_DROP, v.x, v.y, v.z, (double) (float) Math.cos(d2), 0.0, (double) (float) Math.sin(d2));
        }
        radius = (float) ((double) radius + 0.5);
      }
      if (n2 > 95 && n2 <= 108 && n2 % 2 == 0) {
        if (n2 == 96) radius = 0.0f;
        double d6 = 0.25132741228718347;
        for (int n3 = 0; n3 < 25; ++n3) {
          double d2 = d6 * (double) n3;
          Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2).sub(0.1f, 0.5f, 0.1f, 0.0f)
              .add(radius * (float) Math.cos(d2), 0.5f, radius * (float) Math.sin(d2), 0.0f);
          c.itemParticle(stone, v.x, v.y, v.z, (double) (float) Math.cos(d2), 0.0, (double) (radius * (float) Math.sin(d2)));
        }
        radius = (float) ((double) radius + 0.4);
      }
    }

    private static void ring(EmoteContext c, Bobj.Armature a, float f2, EmoteParticle type) {
      double d3 = 0.12566370614359174;
      for (int n3 = 0; n3 < 50; ++n3) {
        double d2 = d3 * (double) n3;
        Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2).sub(0.1f, 0.5f, 0.1f, 0.0f)
            .add(0.5f * (float) Math.cos(d2), 0.5f, 0.5f * (float) Math.sin(d2), 0.0f);
        c.particle(type, v.x, v.y, v.z, (double) (0.5f * (float) Math.cos(d2)), 0.0, (double) (0.5f * (float) Math.sin(d2)));
      }
    }
  }

  /** {@code CaptureEmote}: a pig two blocks ahead, captured (smoke, gone) at frame 22. */
  static final class Capture extends Prop {
    private boolean spawnedPig;
    private Object pig;

    Capture() {
      props("prop_pokeball");
    }

    @Override public void start(EmoteContext c) {
      double[] e = c.entity(); // x, y, z, look x, look y, look z
      double lx = e[3], ly = e[4], lz = e[5];
      double len = Math.sqrt(lx * lx + (ly * ly + lz * lz)); // Vector3d.normalize(dest): x * (1 / length), JOML's nested sum
      double inv = 1.0 / len;
      double nx = lx * inv, nz = lz * inv;
      double ax = nx + nx * 2.0, az = nz + nz * 2.0; // add(x * 2, 0, z * 2, dest)
      spawnPig((float) (e[0] + ax), (float) e[1], (float) (e[2] + az), c);
      super.start(c);
    }

    @Override public void stop(EmoteContext c) {
      despawnPig(c);
      super.stop(c);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 22) {
        double[] p = c.pigPosition(pig);
        for (int i = 0; i < 3; ++i)
          c.particle(EmoteParticle.SMOKE, Math.random() + p[0] - 0.5, Math.random() + p[1] - 0.5, Math.random() + p[2] - 0.5, 0.0, 0.0, 0.0);
        despawnPig(c);
      }
    }

    private void spawnPig(float x, float y, float z, EmoteContext c) {
      if (!spawnedPig) {
        pig = c.spawnPig(x, y, z);
        spawnedPig = true;
      }
    }

    private void despawnPig(EmoteContext c) {
      if (spawnedPig) {
        c.removePig(pig);
        spawnedPig = false;
      }
    }
  }

  // ---- autumn ----

  static final class Puddle extends Prop {
    Puddle() {
      props("prop_umbrella");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 18 || n2 == 24 || n2 == 30 || n2 == 36) {
        Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2);
        v.sub(0.0f, 0.5f, 0.0f, 0.0f);
        for (int i = 0; i < 10; ++i)
          c.particle(EmoteParticle.WATER_DROP, (double) v.x + (RAND.nextDouble() - 0.5), (double) v.y, (double) v.z + (RAND.nextDouble() - 0.5),
              RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f);
      }
    }
  }

  static final class Rain extends Prop {
    Rain() {
      props("prop_umbrella_2");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > 20 && n2 < 105) {
        Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2);
        v.add(0.0f, 4.0f, 0.0f, 0.0f);
        int n3 = RAND.nextInt(12);
        for (int i = 0; i < n3; ++i) {
          double x = (double) v.x + Math.max(RAND.nextDouble(), 0.25) * (double) (RAND.nextBoolean() ? -1 : 1) * 2.5;
          double y = v.y;
          double z = (double) v.z + Math.max(RAND.nextDouble(), 0.25) * (double) (RAND.nextBoolean() ? -1 : 1) * 2.5;
          c.particle(EmoteParticle.WATER_DROP, x, y, z, 0.0, 0.0, 0.0);
        }
      }
    }
  }

  // ---- christmas ----

  static final class Chimney extends Prop {
    Chimney() {
      props("prop_chimney");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      int n3 = RAND.nextInt(6) + 4;
      if (n2 % n3 == 0 && n2 > 10 && n2 < 143) {
        Vec4 v = position(c, a, "misc_bone_1", 0.0f, 0.4f, 0.0f, f2);
        for (int i = 0; i < 25; ++i) {
          float f3 = v.x + rand(0.3f);
          float f4 = v.z + rand(0.3f);
          c.particle(EmoteParticle.SMOKE, f3, v.y, f4, rand(0.05f), 0.025f + rand(0.01f), rand(0.05f));
        }
      }
    }
  }

  static final class Coal extends Prop {
    private final ItemStack coal = item("coal", 0);

    Coal() {
      props("prop_grave_base");
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      texture(c, "prop_grave_base", "textures/blocks/coal_block.png");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      boolean bl2 = n2 == tick(116) || n2 == tick(137) || n2 == tick(157) || n2 == tick(179);
      boolean bl = n2 == tick(128) || n2 == tick(148) || n2 == tick(168) || n2 == tick(193);
      if (bl2 || bl) {
        Bobj.Bone b = a.bones.get(bl ? "low_left_arm.end" : "low_right_arm.end");
        Vec4 d = direction(c, b, f2);
        float f3 = d.x * 3.5f + rand(0.1f);
        float f4 = d.y * 3.5f + rand(0.1f);
        float f5 = d.z * 3.5f + rand(0.1f);
        Vec4 v = c.position(b, 0.0f, 0.25f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) c.itemParticle(coal, v.x + rand(0.2f), v.y, v.z + rand(0.2f), f3, f4, f5);
      }
    }
  }

  static final class IceSkating extends Prop {
    IceSkating() {
      props("prop_skates");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      boolean bl2 = tick(40) < n2 && n2 < tick(90);
      boolean bl = tick(95) < n2 && n2 < tick(140);
      if ((bl2 || bl) && n2 % 5 == 0) {
        // Badlion passes 0.1 as the partial tick here (IceSkatingEmote.java:30).
        Vec4 v = position(c, a, bl2 ? "low_leg_right" : "low_left_leg", 0.0f, 0.3125f, 0.0f, 0.1f);
        for (int i = 0; i < 2; ++i) spawnParticle(c, EmoteParticle.END_ROD, v.x, v.y, v.z, 0.05f);
      }
    }
  }

  static final class Iceberg extends Prop {
    Iceberg() {
      props("prop_iceberg");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 <= 60 && n2 >= 40 && n2 % 2 == 0) {
        int n3 = (n2 - 40) / 2;
        Vec4 v = position(c, a, "anchor", 0.0f, 0.0f, 0.0f, f2);
        float f3 = 0.6f;
        float f4 = 1.0f - Math.abs((float) (n2 - 40) / 20.0f - 0.5f) * 2.0f;
        f3 *= f4 * f4 * f4 * 0.5f + 0.5f;
        for (int i = 0; i < 64; ++i) {
          float f5 = (float) Math.cos((double) ((float) i / 64.0f) * Math.PI * 2.0) * f3 + rand(0.1f);
          float f6 = (float) Math.sin((double) ((float) i / 64.0f) * Math.PI * 2.0) * f3 + rand(0.1f);
          spawnParticle(c, EmoteParticle.END_ROD, v.x + f5, (double) v.y + ((double) ((float) n3 / 9.0f) * 1.8 - 0.5) + (double) rand(0.1f), v.z + f6, 0.025f);
        }
      }
    }
  }

  /** {@code PresentEmote}: its {@code item} is never set (-1), so it's coal, held from frame 105 to 139. */
  static final class Present extends Prop {
    final int item = -1;

    Present() {
      props("prop_present");
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      String key = switch (item) {
        case 2 -> "stick";
        case 4 -> "diamond";
        case 5 -> "enchanted_book";
        case 6 -> "nether_star";
        default -> "coal";
      };
      ItemStack stack = item == 1 ? new ItemStack(Item.byKey("fish")) : item(key, 0);
      c.heldItem(stack);
      c.heldScale(0.0f);
    }

    @Override public void stop(EmoteContext c) {
      super.stop(c);
      c.heldItem(null);
      c.heldScale(0.0f);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      c.heldScale(ramp((float) n2 + f2, 105.0f, 110.0f, 134.0f, 139.0f));
    }
  }

  static final class Snowball extends Prop {
    private static final Identifier SNOWBALL = new Identifier("textures/items/snowball.png");

    Snowball() {
      props("prop_grave_base");
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      texture(c, "prop_grave_base", "textures/blocks/snow.png");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      boolean bl = n2 == tick(47) || n2 == tick(91) || n2 == tick(65) || n2 == tick(74) || n2 == tick(103) || n2 == tick(152);
      if (bl) {
        Vec4 v = position(c, a, "misc_bone_2", 0.0f, 0.2f, 0.0f, f2);
        for (int i = 0; i < 30; ++i) spawnParticle(c, EmoteParticle.SNOW_PUFF, v.x, v.y, v.z, 0.005f);
      }
      if (tick(153) == n2) {
        Vec4 d = direction(c, a.bones.get("low_right_arm.end"), f2);
        double d2 = d.x, d3 = d.y, d4 = d.z;
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.0f, 0.0f, f2);
        c.snowball(v.x, v.y, v.z, d2, d3 + (double) 0.01f, d4);
      }
      if (ramp((float) n2 + f2, tick(24), tick(27), tick(144), tick(154)) > 0.0f) {
        GlStateManager.enableRescaleNormal(); // aep
        GlStateManager.enableAlphaTest(); // adU
        GlStateManager.disableCull(); // aek
        GlStateManager.pushMatrix();
        c.multiply(a.bones.get("misc_bone_2"));
        GlStateManager.translatef(0.0f, 0.3f, 0.0f);
        GlStateManager.scalef(0.25f, 0.25f, 0.25f);
        blcosmetics.render.CosmeticTextures.bind(SNOWBALL);
        sheetQuad(-1, -1, 0.0f, 0.0f, 16, 16, 2, 2, 16.0f, 16.0f);
        GlStateManager.popMatrix();
        GlStateManager.disableRescaleNormal(); // aeq
        GlStateManager.enableCull(); // aej
      }
    }
  }

  static final class Snowing extends Prop {
    private static final Identifier PARTICLES = new Identifier("blc/textures/slideout/emotes/mc-particles.png");

    Snowing() {
      props("prop_cloud");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      int n4 = 15 + RAND.nextInt(10);
      if (n2 > 25 && n2 <= 170 && n2 % n4 == 0) {
        Vec4 v = position(c, a, "misc_bone_2", 0.0f, 0.25f, 0.0f, f2);
        float f3 = 0.25f + RAND.nextFloat() * 0.625f;
        for (int n3 = 0; n3 < 15; ++n3) {
          if (!(RAND.nextFloat() > 0.75f)) continue;
          float f4 = (float) Math.cos((double) ((float) n3 / 15.0f) * Math.PI * 2.0) * f3;
          float f5 = (float) Math.sin((double) ((float) n3 / 15.0f) * Math.PI * 2.0) * f3;
          c.particle(EmoteParticle.END_ROD, v.x + f4 + rand(0.2f), v.y + rand(0.05f), v.z + f5 + rand(0.2f), 0.0, -(0.075f + rand(0.025f)), 0.0);
        }
      }
      float f6 = 0.1f;
      float f3 = ramp((float) n2 + f2, 76.0f, 113.0f, 115.0f, 162.0f);
      blcosmetics.render.CosmeticTextures.bind(PARTICLES);
      GlStateManager.enableAlphaTest(); // adU
      GlStateManager.enableTexture(); // aen
      GlStateManager.disableLighting(); // adX
      GlStateManager.pushMatrix();
      c.multiply(a.bones.get("misc_bone_1"));
      GlStateManager.scalef(f6, f6, f6);
      int n3 = 1 + (int) (Math.floor(f3 * 7.0f) * 8.0);
      sheetQuad(-1, -1, n3, 89.0f, 7, 7, 2, 2, 128.0f, 128.0f);
      GlStateManager.popMatrix();
      GlStateManager.enableLighting(); // adW
    }
  }

  /**
   * {@code db.iY.b(x, y, u, v, uw, vh, w, h, tw, th)} ({@code aPN} → {@code Gui.drawScaledCustomSizeModalRect}): a
   * {@code w x h} quad sampling {@code uw x vh} texels at (u, v) of a {@code tw x th} texture.
   */
  static void sheetQuad(int x, int y, float u, float v, int uw, int vh, int w, int h, float tw, float th) {
    float f = 1.0f / tw, g = 1.0f / th;
    Tesselator t = Tesselator.getInstance();
    BufferBuilder b = t.getBuffer();
    b.begin(7, DefaultVertexFormat.POSITION_TEX);
    b.vertex(x, y + h, 0.0).texture(u * f, (v + (float) vh) * g).nextVertex();
    b.vertex(x + w, y + h, 0.0).texture((u + (float) uw) * f, (v + (float) vh) * g).nextVertex();
    b.vertex(x + w, y, 0.0).texture((u + (float) uw) * f, v * g).nextVertex();
    b.vertex(x, y, 0.0).texture(u * f, v * g).nextVertex();
    t.end();
  }

  // ---- emoticons ----

  static final class Avatar extends Effect {
    private final ItemStack stone = item("stone", 0);
    private Vec4 leftSide, rightSide, backSide, frontSide;
    private boolean init;

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (!init) {
        Bobj.Bone b = a.bones.get("low_body");
        leftSide = new Vec4(direction(c, b, 1.0f, 0.0f, 0.0f, f2));
        rightSide = new Vec4(direction(c, b, -1.0f, 0.0f, 0.0f, f2));
        backSide = new Vec4(direction(c, b, 0.0f, 0.0f, 1.0f, f2));
        frontSide = new Vec4(direction(c, b, 0.0f, 0.0f, -1.0f, f2));
        init = true;
      }
      if (n2 > tick(150)) {
        Bobj.Bone b = a.bones.get("low_body");
        Vec4 v = c.position(b, 0.0f, 0.0f, 0.0f, f2);
        Random random = new Random();
        if (n2 > tick(220)) {
          Vec4 v2 = new Vec4(v);
          v2.add(new Vec4(leftSide));
          float f5 = leftSide.x, f4 = leftSide.y, f3 = leftSide.z;
          c.particle(EmoteParticle.FLAME, v2.x, v2.y, v2.z, f5 + random.nextFloat() / 4.0f, f4, f3 + random.nextFloat() / 4.0f);
        }
        if (n2 > tick(205)) {
          Vec4 v2 = new Vec4(v);
          v2.add(new Vec4(rightSide));
          float f5 = rightSide.x * 2.0f, f4 = rightSide.y * 2.0f, f3 = rightSide.z * 2.0f;
          int n4 = Math.min(15, n2 - tick(205));
          for (int n3 = 0; n3 < n4; ++n3) {
            v2.add(new Vec4(rightSide));
            float x = v2.x + (1.0f - random.nextFloat() * 2.0f), y = v2.y + random.nextFloat(), z = v2.z + (1.0f - random.nextFloat() * 2.0f);
            float vx = f5 + random.nextFloat(), vy = f4 + random.nextFloat(), vz = f3 + random.nextFloat();
            c.itemParticle(stone, x, y, z, vx, vy, vz);
          }
        }
        if (n2 > tick(150)) {
          Vec4 v2 = new Vec4(v); // bi_0.a(v)
          v2.add(frontSide);
          float f5 = frontSide.x * 2.0f, f4 = frontSide.y * 2.0f, f3 = frontSide.z * 2.0f;
          int n4 = Math.min(30, n2 - tick(150));
          for (int n3 = 0; n3 < n4; ++n3) {
            if (n3 % 2 == 0) v2.add(frontSide);
            float x = v2.x + (1.0f - random.nextFloat() * 2.0f), y = v2.y + random.nextFloat(), z = v2.z + (1.0f - random.nextFloat() * 2.0f);
            float vx = f5 + random.nextFloat(), vy = f4 + random.nextFloat(), vz = f3 + random.nextFloat();
            c.particle(EmoteParticle.WATER_DROP, x, y, z, vx, vy, vz);
          }
        }
        if (n2 > tick(264)) {
          Vec4 v2 = new Vec4(v);
          float f5 = backSide.x, f4 = backSide.y, f3 = backSide.z;
          v2.add(backSide);
          c.particle(EmoteParticle.CLOUD, v2.x, v2.y, v2.z, f5 + random.nextFloat() / 4.0f, f4, f3 + random.nextFloat() / 4.0f);
        }
      }
    }
  }

  static final class Crying extends Effect {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 % 2 == 0) {
        Vec4 v = position(c, a, "head", 0.0f, 0.15f, 0.3f, f2);
        spawnParticle(c, EmoteParticle.WATER_DROP, v.x, v.y, v.z, 0.25f);
      }
    }
  }

  static final class Disgusted extends Effect {
    private final ItemStack greenDye = item("dye", 2);

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 >= tick(117) && n2 < tick(140)) {
        for (int i = 0; i < 10; ++i) {
          Vec4 v = c.position(a.bones.get("head"), 0.0f, 0.125f, 0.25f, f2);
          c.itemParticle(greenDye, v.x + rand(0.1f), v.y, v.z + rand(0.1f), rand(0.05f), -0.125, rand(0.05f));
        }
      }
    }
  }

  static final class Lightning extends Effect {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > 70 && n2 < 90) renderLightning(-0.3f, 0.0, -0.5);
    }

    /** {@code LightningEmote.renderLightning}: vanilla's lightning bolt geometry ({@code RenderLightningBolt}), additive. */
    static void renderLightning(double d2, double d3, double d4) {
      Tesselator t = Tesselator.getInstance();
      BufferBuilder b = t.getBuffer();
      GlStateManager.disableTexture(); // aeo
      GlStateManager.disableLighting(); // adX
      GlStateManager.enableBlend(); // aea
      GlStateManager.blendFunc(770, 1);
      long l2 = RAND.nextLong();
      double[] xs = new double[8], zs = new double[8];
      double d5 = 0.0, d6 = 0.0;
      Random random = new Random(l2);
      for (int n2 = 7; n2 >= 0; --n2) {
        xs[n2] = d5;
        zs[n2] = d6;
        d5 += (double) (random.nextInt(7) - 3);
        d6 += (double) (random.nextInt(7) - 3);
      }
      for (int n2 = 0; n2 < 2; ++n2) {
        Random random2 = new Random(l2);
        for (int i2 = 0; i2 < 3; ++i2) {
          int n3 = 7, n4 = 0;
          if (i2 > 0) n3 = 7 - i2;
          if (i2 > 0) n4 = n3 - 2;
          double d7 = xs[n3] - d5, d8 = zs[n3] - d6;
          for (int i3 = n3; i3 >= n4; --i3) {
            double d9 = d7, d10 = d8;
            if (i2 == 0) {
              d7 += (double) (random2.nextInt(7) - 3);
              d8 += (double) (random2.nextInt(7) - 3);
            } else {
              d7 += (double) (random2.nextInt(17) - 8);
              d8 += (double) (random2.nextInt(17) - 8);
            }
            b.begin(5, DefaultVertexFormat.POSITION_COLOR);
            double d11 = 0.1 + (double) n2 * 0.2;
            if (i2 == 0) d11 *= (double) i3 * 0.1 + 1.0;
            double d12 = 0.1 + (double) n2 * 0.2;
            if (i2 == 0) d12 *= (double) (i3 - 1) * 0.1 + 1.0;
            for (int i4 = 0; i4 < 5; ++i4) {
              double d13 = d2 + 0.5 - d11, d14 = d4 + 0.5 - d11;
              if (i4 == 1 || i4 == 2) d13 += d11 * 2.0;
              if (i4 == 2 || i4 == 3) d14 += d11 * 2.0;
              double d15 = d2 + 0.5 - d12, d16 = d4 + 0.5 - d12;
              if (i4 == 1 || i4 == 2) d15 += d12 * 2.0;
              if (i4 == 2 || i4 == 3) d16 += d12 * 2.0;
              b.vertex(d15 + d7, d3 + (double) (i3 * 6), d16 + d8).color(0.45f, 0.45f, 0.5f, 0.3f).nextVertex();
              b.vertex(d13 + d9, d3 + (double) ((i3 + 1) * 6), d14 + d10).color(0.45f, 0.45f, 0.5f, 0.3f).nextVertex();
            }
            t.end();
          }
        }
      }
      GlStateManager.disableBlend(); // aeb
      GlStateManager.enableLighting(); // adW
      GlStateManager.enableTexture(); // aen
    }
  }

  static final class PartyPopper extends Prop {
    private final ItemStack red = item("dye", 1), orange = item("dye", 14), yellow = item("dye", 11), green = item("dye", 2), blue = item("dye", 4);

    PartyPopper() {
      props("prop_party_popper", "prop_party_popper_top");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 >= tick(19) && n2 <= tick(27)) {
        for (int i = 0; i < 3; ++i) {
          Bobj.Bone b = a.bones.get("misc_bone_2");
          Vec4 d = direction(c, b, f2);
          float f3 = d.x * 3.25f;
          float f4 = d.y * 3.25f + rand(0.1f);
          float f5 = d.z * 3.25f;
          Vec4 v = c.position(b, 0.0f, 0.125f, 0.25f, f2);
          for (ItemStack dye : new ItemStack[] {red, orange, yellow, green, blue}) {
            float x = v.x + rand(0.1f), y = v.y, z = v.z + rand(0.1f);
            float vx = f3 + rand(0.2f), vy = f4, vz = f5 + rand(0.2f);
            c.itemParticle(dye, x, y, z, vx, vy, vz);
          }
        }
      }
    }
  }

  static final class Popcorn extends Prop {
    Popcorn() {
      props("prop_popcorn");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 8 || n2 == 32 || n2 == 56 || n2 == 86) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) c.particle(EmoteParticle.POPCORN, v.x, v.y, v.z, 0.0, 0.1, 0.0);
      }
    }
  }

  static final class PureSalt extends Effect {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > 18 && n2 <= 78 && n2 % 2 == 0) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        int n3 = n2 == 78 ? 12 : 1;
        for (int i = 0; i < n3; ++i) c.particle(EmoteParticle.SALT, v.x, v.y, v.z, rand(0.05f), rand(0.05f), 0.1f);
      }
    }
  }

  /** {@code RockPaperScissorsEmote}: stone, paper or shears in the hand, shown from frame 25 to 55. */
  static final class RockPaperScissors extends Effect {
    @Override public void start(EmoteContext c) {
      int n2 = RAND.nextInt(3);
      c.heldItem(n2 == 0 ? block("stone") : n2 == 1 ? item("paper", 0) : item("shears", 0));
      c.heldScale(0.0f);
    }

    @Override public void stop(EmoteContext c) {
      c.heldItem(null);
      c.heldScale(0.0f);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      c.heldScale(ramp((float) n2 + f2, 25.0f, 30.0f, 50.0f, 55.0f));
    }
  }

  static final class SmokeBomb extends Prop {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 >= tick(23) && n2 < tick(33)) {
        Vec4 v = position(c, a, "low_left_arm.item", 0.0f, 0.15f, 0.0f, f2);
        Random random = new Random();
        for (int i = 0; i < 25; ++i)
          spawnParticle(c, EmoteParticle.SMOKE, v.x + (1.0f - random.nextFloat() * 2.0f), v.y + random.nextFloat() * 2.0f, v.z + (1.0f - random.nextFloat() * 2.0f), 0.05f);
      }
    }
  }

  static final class Sneeze extends Effect {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == tick(121) - 1) {
        Vec4 v = c.position(a.bones.get("head"), 0.0f, 0.125f, 0.25f, f2);
        for (int i = 0; i < 10; ++i) c.particle(EmoteParticle.CLOUD, v.x, v.y, v.z, rand(0.05f), -0.025f, rand(0.05f));
      }
    }
  }

  static final class StarPower extends Effect {
    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 30) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) spawnParticle(c, EmoteParticle.END_ROD, v.x, v.y, v.z, 0.025f);
      }
      if (n2 >= 33 && n2 < 43) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        float f3 = 1.0f, f4 = 0.0f, f5 = 0.0f;
        float f6 = (float) (n2 - 33) / 10.0f;
        if (!((double) f6 < 0.2)) {
          if ((double) f6 < 0.35) f4 = 0.5f;
          else if ((double) f6 < 0.45) f4 = 1.0f;
          else if ((double) f6 < 0.65) {
            f3 = 0.25f;
            f4 = 1.0f;
          } else if ((double) f6 < 0.85) {
            f3 = 0.0f;
            f4 = 0.75f;
            f5 = 1.0f;
          } else {
            f3 = 0.0f;
            f4 = 0.0f;
            f5 = 1.0f;
          }
        }
        for (int i = 0; i < 7; ++i) {
          double x = (double) v.x + RAND.nextDouble() * 0.05 - 0.025;
          double y = (double) v.y + RAND.nextDouble() * 0.05 - 0.025;
          double z = (double) v.z + RAND.nextDouble() * 0.05 - 0.025;
          c.particle(EmoteParticle.SPELL_MOB, x, y, z, f3, f4, f5);
        }
      }
    }
  }

  static final class SwissHorn extends Prop {
    private int lastTick = 0;

    SwissHorn() {
      props("prop_swiss_horn");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > tick(61) && n2 < tick(94) && lastTick != n2) {
        lastTick = n2;
        Random random = new Random();
        float ox = random.nextFloat() / 6.0f;
        float oz = random.nextFloat() / 6.0f;
        Vec4 v = position(c, a, "misc_bone_2", ox, 0.15f, oz, f2);
        c.particle(EmoteParticle.NOTE, v.x, v.y, v.z, random.nextFloat(), 1.6, 0.0);
      }
    }
  }

  // ---- halloween ----

  static final class Frankenstein extends Prop {
    Frankenstein() {
      props("prop_table", "prop_frankenstein_bolts");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > 5 && n2 < 25) Lightning.renderLightning(-1.3f, 0.0, -0.5);
    }
  }

  static final class RisingFromDead extends Prop {
    private final ItemStack dirt = block("dirt");

    RisingFromDead() {
      props("prop_grave", "prop_grave_base");
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      texture(c, "prop_grave_base", "textures/blocks/dirt.png");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 1 || n2 == 21 || n2 == 48 || n2 == 88 || n2 == 104) {
        Vec4 v = position(c, a, "misc_bone_1", 0.0f, 0.0f, 0.0f, f2);
        int n4 = n2 == 1 || n2 == 21 ? 20 : 10;
        for (int i = 0; i < n4; ++i)
          c.itemParticle(dirt, v.x, v.y, v.z, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f);
      }
      if (n2 == 83) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.0f, 0.0f, f2);
        for (int i = 0; i < 10; ++i)
          c.itemParticle(dirt, v.x, v.y, v.z, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f);
      }
    }
  }

  static final class TrickOrTreat extends Prop {
    TrickOrTreat() {
      props("prop_candy_bag");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 14 || n2 == 144) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) spawnParticle(c, EmoteParticle.EXPLODE, v.x, v.y, v.z, 0.025f);
      }
    }
  }

  // ---- new year ----

  static final class Champagne extends Prop {
    Champagne() {
      props("prop_champagne_bottle", "prop_champagne_flying_cork");
    }

    @Override public void stop(EmoteContext c) {
      super.stop(c);
      ModelConfig.Mesh cork = c.mesh("prop_champagne_cork");
      if (cork != null) cork.visible = false;
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      ModelConfig.Mesh cork = c.mesh("prop_champagne_cork");
      if (cork != null) cork.visible = n2 < tick(75);
      if (n2 > tick(80) && n2 < tick(160)) {
        Bobj.Bone b = a.bones.get("low_right_arm.item");
        Vec4 d = direction(c, b, 0.0f, 0.0f, -1.0f, f2);
        float f3 = d.x * 0.1f + rand(0.05f);
        float f4 = d.y * 0.1f + rand(0.05f);
        float f5 = d.z * 0.1f + rand(0.05f);
        Vec4 v = c.position(b, 0.0f, 0.0f, -0.625f, f2);
        c.particle(EmoteParticle.END_ROD, v.x, v.y, v.z, f3, f4, f5);
      }
      if (n2 == tick(83)) {
        Vec4 v = c.position(a.bones.get("misc_bone_2"), 0.0f, 0.0f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) spawnParticle(c, EmoteParticle.EXPLODE, v.x, v.y, v.z, 0.01f);
      }
    }
  }

  /**
   * {@code FireworksEmote} and {@code Fireworks2021Emote}: flint and steel in the hand, the rocket's flame and trail, and at
   * launch a firework explosion and four letters of end-rod particles. They differ in timing, in the last letter, and
   * in the line helper ({@code Fireworks2021} starts its segments at the second point).
   */
  static final class Fireworks extends Prop {
    private final boolean v2021;
    private final ItemStack lighter = item("flint_and_steel", 0);
    private final NbtCompound firework;

    Fireworks(boolean v2021) {
      this.v2021 = v2021;
      props("prop_rocket", "prop_rocket_base");
      firework = parse(v2021 ? "{Flight:1b,Explosions:[0:{Type:0b,Colors:[2437522,14602026]}]}"
          : "{Flight:1b,Explosions:[0:{Type:0b,Colors:[2437522,14602026,]}]}");
    }

    /** {@code aOW.dX}: the 1.8 NBT parser ({@code JsonToNBT}), null when it fails. */
    private static NbtCompound parse(String s) {
      try {
        return net.minecraft.nbt.SnbtParser.parse(s);
      } catch (Exception e) {
        return null;
      }
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      c.heldItem(lighter);
      c.heldScale(0.0f);
    }

    @Override public void stop(EmoteContext c) {
      super.stop(c);
      c.heldItem(null);
      c.heldScale(0.0f);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      Bobj.Bone b = a.bones.get("misc_bone_3");
      int t0 = v2021 ? 35 : 74, t1 = v2021 ? 45 : 84, t2 = v2021 ? 61 : 101, t3 = v2021 ? 71 : 115;
      c.heldScale(ramp((float) n2 + f2, tick(t0), tick(t1), tick(t2), tick(t3)));
      if (n2 >= tick(v2021 ? 50 : 115) && n2 < tick(v2021 ? 85 : 155) && n2 % 3 == 0) {
        Vec4 v = c.position(a.bones.get("misc_bone_2"), 0.0f, 0.0f, 0.0f, f2);
        for (int i = 0; i < 2; ++i) c.particle(EmoteParticle.EXPLODE, v.x, v.y, v.z, rand(0.5f), 0.0, rand(0.5f));
      }
      if (n2 >= tick(v2021 ? 45 : 101) && n2 < tick(v2021 ? 95 : 153) && n2 % 5 == 0) {
        Vec4 v = c.position(b, 0.0f, -0.1f, 0.0f, f2);
        c.particle(EmoteParticle.FLAME, v.x, v.y, v.z, 0.0, -0.1f, 0.0);
      }
      if (n2 >= tick(v2021 ? 95 : 153) && n2 < tick(v2021 ? 108 : 165)) {
        Vec4 v = c.position(b, 0.0f, -0.1f, 0.0f, f2);
        c.particle(EmoteParticle.END_ROD, v.x, v.y, v.z, rand(0.1f), rand(0.1f), rand(0.1f));
      }
      if (n2 == tick(v2021 ? 100 : 160)) {
        Vec4 v = c.position(b, 0.0f, 0.0f, 0.0f, f2);
        for (int i = 0; i < 15; ++i) spawnParticle(c, EmoteParticle.EXPLODE, v.x, v.y, v.z, 0.01f);
        c.firework(v.x, v.y, v.z, 0.0, 0.0, 0.0, firework);
        float f3 = 0.75f;
        Vec4 p2 = new Vec4(), p3 = new Vec4(), p4 = new Vec4(), p5 = new Vec4(), p6 = new Vec4(), p7 = new Vec4();
        line(c, new Vec4[] {p2.set(c.position(b, 2.75f * f3, 0.5f * f3, 0.0f, f2)), p3.set(c.position(b, 1.75f * f3, 0.5f * f3, 0.0f, f2)),
            p4.set(c.position(b, 1.75f * f3, 0.0f * f3, 0.0f, f2)), p5.set(c.position(b, 2.75f * f3, 0.0f * f3, 0.0f, f2)),
            p6.set(c.position(b, 2.75f * f3, -0.5f * f3, 0.0f, f2)), p7.set(c.position(b, 1.75f * f3, -0.5f * f3, 0.0f, f2))});
        line(c, new Vec4[] {p2.set(c.position(b, 1.25f * f3, 0.5f * f3, 0.0f, f2)), p3.set(c.position(b, 0.25f * f3, 0.5f * f3, 0.0f, f2)),
            p4.set(c.position(b, 0.25f * f3, -0.5f * f3, 0.0f, f2)), p5.set(c.position(b, 1.25f * f3, -0.5f * f3, 0.0f, f2)),
            p6.set(c.position(b, 1.25f * f3, 0.5f * f3, 0.0f, f2))});
        line(c, new Vec4[] {p2.set(c.position(b, -0.25f * f3, 0.5f * f3, 0.0f, f2)), p3.set(c.position(b, -1.25f * f3, 0.5f * f3, 0.0f, f2)),
            p4.set(c.position(b, -1.25f * f3, 0.0f * f3, 0.0f, f2)), p5.set(c.position(b, -0.25f * f3, 0.0f * f3, 0.0f, f2)),
            p6.set(c.position(b, -0.25f * f3, -0.5f * f3, 0.0f, f2)), p7.set(c.position(b, -1.25f * f3, -0.5f * f3, 0.0f, f2))});
        if (v2021)
          line(c, new Vec4[] {p2.set(c.position(b, -1.75f * f3, 0.25f * f3, 0.0f, f2)), p3.set(c.position(b, -2.25f * f3, 0.5f * f3, 0.0f, f2)),
              p4.set(c.position(b, -2.25f * f3, -0.5f * f3, 0.0f, f2)), p5.set(c.position(b, -1.75f * f3, -0.5f * f3, 0.0f, f2)),
              p6.set(c.position(b, -2.75f * f3, -0.5f * f3, 0.0f, f2))});
        else
          line(c, new Vec4[] {p2.set(c.position(b, -1.75f * f3, 0.5f * f3, 0.0f, f2)), p3.set(c.position(b, -2.75f * f3, 0.5f * f3, 0.0f, f2)),
              p4.set(c.position(b, -2.75f * f3, -0.5f * f3, 0.0f, f2)), p5.set(c.position(b, -1.75f * f3, -0.5f * f3, 0.0f, f2)),
              p6.set(c.position(b, -1.75f * f3, 0.5f * f3, 0.0f, f2))});
      }
    }

    /** {@code drawParticleLine(eh, END_ROD, 40, points)}. */
    private void line(EmoteContext c, Vec4[] points) {
      int n3 = 40 / points.length;
      if (n3 <= 0) return;
      Vec4 from = points[0];
      for (int i2 = v2021 ? 1 : 0; i2 < points.length; ++i2) {
        Vec4 to = points[i2];
        for (int i3 = 0; i3 < n3; ++i3) {
          float x = lerp(from.x, to.x, (float) i3 / (float) n3);
          float y = lerp(from.y, to.y, (float) i3 / (float) n3);
          float z = lerp(from.z, to.z, (float) i3 / (float) n3);
          float px = x + rand(0.05f), py = y + rand(0.05f), pz = z + rand(0.05f);
          c.particle(EmoteParticle.END_ROD, px, py, pz, 0.0, 0.0, 0.0);
        }
        from = to;
      }
      c.particle(EmoteParticle.END_ROD, from.x, from.y, from.z, 0.0, 0.0, 0.0);
    }
  }

  // ---- spring ----

  static final class WateringCan extends Prop {
    WateringCan() {
      props("prop_flower_dirt", "prop_watering_can", "prop_flowers");
    }

    @Override public void start(EmoteContext c) {
      super.start(c);
      texture(c, "prop_flower_dirt", "textures/blocks/dirt.png");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > 10 && n2 < 50 && n2 % 5 == 0) {
        Vec4 v = position(c, a, "misc_bone_2", 0.0f, 0.0f, 0.0f, f2);
        c.particle(EmoteParticle.WATER_DROP, v.x, (double) v.y + 0.2, v.z, 0.0, 0.0, 0.0);
      }
    }
  }

  // ---- thanksgiving ----

  static final class Hunt extends Prop {
    Hunt() {
      props("prop_hunt_gun");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 91) {
        Vec4 v = position(c, a, "low_right_arm.item", 0.0f, 0.0f, -1.25f, f2);
        for (int i = 0; i < 15; ++i) spawnParticle(c, EmoteParticle.EXPLODE, v.x, v.y, v.z, 0.05f);
      }
    }
  }

  /** {@code PumpkinEmote}: shears in the left hand, a pumpkin block on {@code misc_bone_1}, lit after frame 117. */
  static final class Pumpkin extends Effect {
    private final ItemStack shears = item("shears", 0), pumpkin = block("pumpkin"), pumpkinLit = block("lit_pumpkin");

    @Override public void start(EmoteContext c) {
      c.heldItem(shears);
      c.heldScale(0.0f);
      c.rightHand(false);
    }

    @Override public void stop(EmoteContext c) {
      c.heldItem(null);
      c.heldScale(0.0f);
      c.rightHand(true);
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      GlStateManager.pushMatrix();
      c.multiply(a.bones.get("misc_bone_1"));
      GlStateManager.scalef(0.475f, 0.475f, 0.475f);
      GlStateManager.rotatef(90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.translatef(-0.5f, 0.0f, 0.5f);
      c.block(n2 > 117 ? pumpkinLit : pumpkin);
      GlStateManager.popMatrix();
      float f3 = 0.0f;
      if (n2 >= 14 && n2 < 115) f3 = n2 < 21 ? ((float) (n2 - 14) + f2) / 7.0f : (n2 >= 105 ? 1.0f - ((float) (n2 - 105) + f2) / 10.0f : 1.0f);
      c.heldScale(f3);
      if (n2 == 29 || n2 == 36 || n2 == 44 || n2 == 51 || n2 == 64 || n2 == 82) {
        Vec4 v = position(c, a, "misc_bone_1", 0.0f, 0.125f, 0.0f, f2);
        for (int i = 0; i < 10; ++i)
          c.itemParticle(pumpkin, v.x, v.y, v.z, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f, RAND.nextDouble() * (double) 0.05f);
      }
    }
  }

  static final class Turkey extends Prop {
    private final ItemStack chicken = item("cooked_chicken", 0);

    Turkey() {
      props("prop_turkey");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == 82) {
        Vec4 v = position(c, a, "misc_bone_1", 0.0f, 0.125f, 0.0f, f2);
        for (int i = 0; i < 20; ++i) {
          float vx = rand(0.25f);
          double vy = RAND.nextDouble() * 0.2 + 0.1;
          float vz = rand(0.25f);
          c.itemParticle(chicken, v.x, v.y, v.z, vx, vy, vz);
        }
      }
    }
  }

  // ---- valentines ----

  static final class BlowKiss extends Prop {
    BlowKiss() {
      props("prop_heart");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 > tick(17) && n2 < tick(55)) {
        Vec4 v = position(c, a, "low_right_arm.end", 0.0f, 0.15f, 0.0f, f2);
        for (int i = 0; i < 7; ++i) c.particle(EmoteParticle.FLAME, v.x, v.y, v.z, 0.0, 0.0, 0.0);
        v = position(c, a, "low_left_arm.end", 0.0f, 0.15f, 0.0f, f2);
        for (int i = 0; i < 7; ++i) c.particle(EmoteParticle.FLAME, v.x, v.y, v.z, 0.0, 0.0, 0.0);
      }
      if (n2 == tick(152)) {
        Vec4 v = position(c, a, "misc_bone_2", 0.0f, 0.0f, -0.125f, f2);
        for (int i = 0; i < 10; ++i) spawnParticle(c, EmoteParticle.SMOKE, v.x, v.y, v.z, 0.05f);
      }
    }
  }

  static final class Heartbroken extends Prop {
    Heartbroken() {
      props("prop_heart_1", "prop_heart_2");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == tick(75)) {
        ItemStack redstone = new ItemStack(Item.byKey("redstone"));
        for (int i = 0; i < 10; ++i) {
          Vec4 d = direction(c, a.bones.get("low_body"), 0.0f, 0.0f, -0.125f, f2).mul(1.0f + rand(0.1f));
          float f3 = d.x + rand(0.1f), f4 = d.y + rand(0.1f), f5 = d.z + rand(0.1f);
          float ox = rand(0.05f), oy = 0.125f + rand(0.05f);
          Vec4 v = position(c, a, "low_body", ox, oy, -0.25f, f2);
          c.itemParticle(redstone, v.x, v.y, v.z, f3, f4, f5);
        }
      }
      if (n2 == tick(123) || n2 == tick(143) || n2 == tick(157) || n2 == tick(173) || n2 == tick(192)) smoke(c, a, "misc_bone_2", f2);
      if (n2 == tick(208)) {
        smoke(c, a, "misc_bone_2", f2);
        smoke(c, a, "misc_bone_3", f2);
      }
    }

    private static void smoke(EmoteContext c, Bobj.Armature a, String bone, float f2) {
      Vec4 v = position(c, a, bone, 0.0f, 0.0f, 0.0f, f2);
      for (int i = 0; i < 10; ++i) spawnParticle(c, EmoteParticle.SMOKE, v.x, v.y, v.z, 0.1f);
    }
  }

  static final class Rose extends Prop {
    Rose() {
      props("prop_rose");
    }

    @Override public void progress(EmoteContext c, Bobj.Armature a, int n2, float f2) {
      if (n2 == tick(91)) {
        Vec4 v = position(c, a, "body", 0.375f, 0.25f, -0.25f, f2);
        for (int i = 0; i < 10; ++i) spawnParticle(c, EmoteParticle.EXPLODE, v.x, v.y, v.z, 0.01f);
      }
    }
  }
}
