package blcosmetics.diff;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.RenderContext;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * Stage 20, ported from the Lunar mod's lunarDiff ("Dirty inherited GL state"): every mod draw path, run as the game
 * runs it (through its entry point, so inside the mod's {@code GlGuard}), first from the pass's clean state and then from states
 * other mods leave (a program, vertex array, array or element buffer bound, client arrays on with or without pointers,
 * client unit 1, generic arrays on, texture unit 1 active through GlStateManager or behind it, texture matrix mode, a
 * texture matrix, line polygon mode, a clockwise front face, an instancing mod's whole state, and seeded random mixes
 * of these; stage 22: Argentum 1.1.1+'s entity capture, which defers TextureManager binds, and GL_NORMALIZE turned on
 * behind GlStateManager's cache; stage 23: Argentum 1.3's capture, which also defers GlStateManager's modelview calls). Apple's driver forgives some of these; NVIDIA, AMD and Mesa honour them all. Each dirty run must make the
 * same draws as the clean one (vertices, matrices, unit 0's texture and texture matrix, the program's generic arrays),
 * none of them through a foreign program, vertex array, array buffer or aliased generic array or in line mode, and
 * leave the inherited state, every other vertex array object, and GlStateManager's cache as they were. Also runs the
 * paths the fake GL can only reach with GL 3.0 and instanced arrays (the GPU particles, the beam glow), turned on here.
 */
final class DiffGlState implements BadlionDiff.Comparison {
  static final String NAME = "Dirty inherited GL state";

  @Override public String name() { return NAME; }

  /** A draw path: its name, the pass it runs in, and the path itself (re-runnable: the same draws every run). */
  private record Path(String name, Pass pass, Runnable run) {}

  /** Names of the dirt's GL objects: a path must never draw through or into these. */
  private static final int PROGRAM = 9007, VERTEX_ARRAY = 9005, ARRAY_BUFFER = 9009, ELEMENT_BUFFER = 9011;

  /**
   * GL state another mod may leave when a cosmetic path starts, each set as that mod would (through GlStateManager where
   * it caches the state, raw GL otherwise): Lunar's fourteen, the colour and normal arrays with pointers into another
   * buffer, and texture unit 1 set behind GlStateManager's back.
   */
  static final String CAPTURE = "an entity capture deferring TextureManager binds (Argentum 1.1.1+)";
  static final String DEFERRED_MODELVIEW = "an entity capture deferring the modelview and TextureManager binds (Argentum 1.3+)";
  /** The texture a captured entity's layers start with: its skin. */
  private static final int SKIN = 9013;

  private static final Map<String, Runnable> DIRT = new LinkedHashMap<>();

  static {
    DIRT.put("a program bound", () -> org.lwjgl.opengl.GL20.glUseProgram(PROGRAM));
    DIRT.put("a vertex array bound", () -> org.lwjgl.opengl.GL30.glBindVertexArray(VERTEX_ARRAY));
    DIRT.put("an array buffer bound", () -> org.lwjgl.opengl.GL15.glBindBuffer(0x8892, ARRAY_BUFFER));
    DIRT.put("an element buffer bound", () -> org.lwjgl.opengl.GL15.glBindBuffer(0x8893, ELEMENT_BUFFER));
    DIRT.put("client arrays enabled", () -> {
      for (int cap : new int[] {0x8074, 0x8075, 0x8076, 0x8078}) GL11.glEnableClientState(cap);
      org.lwjgl.opengl.GL13.glClientActiveTexture(0x84C1);
      GL11.glEnableClientState(0x8078);
      org.lwjgl.opengl.GL13.glClientActiveTexture(0x84C0);
    });
    DIRT.put("colour and normal arrays with pointers", () -> {
      java.nio.ByteBuffer junk = java.nio.ByteBuffer.allocateDirect(1 << 20).order(java.nio.ByteOrder.nativeOrder());
      for (int i = 0; i < junk.capacity(); i += 4) junk.putFloat(i, (i % 7) * 0.37f);
      int buffer = org.lwjgl.opengl.GL15.binding(0x8894); // client-memory pointers need no array buffer bound (in a mix)
      org.lwjgl.opengl.GL15.glBindBuffer(0x8892, 0);
      GL11.glColorPointer(4, GL11.GL_FLOAT, 0, junk);
      GL11.glNormalPointer(GL11.GL_FLOAT, 0, junk);
      org.lwjgl.opengl.GL15.glBindBuffer(0x8892, buffer);
      GL11.glEnableClientState(0x8076);
      GL11.glEnableClientState(0x8075);
    });
    DIRT.put("client texture unit 1 active", () -> org.lwjgl.opengl.GL13.glClientActiveTexture(0x84C1));
    DIRT.put("generic attribute arrays enabled (an instancing mod's)", () -> {
      for (int i : new int[] {0, 1, 3, 7}) org.lwjgl.opengl.GL20.glEnableVertexAttribArray(i);
    });
    DIRT.put("texture unit 1 active", () -> GlStateManager.activeTexture(0x84C1));
    DIRT.put("texture unit 1 active behind GlStateManager", () -> org.lwjgl.opengl.GL13.glActiveTexture(0x84C1));
    DIRT.put("texture matrix mode", () -> GlStateManager.matrixMode(0x1702));
    DIRT.put("a texture matrix", () -> {
      GL11.glMatrixMode(0x1702);
      GL11.glScalef(2, 3, 1);
      GL11.glTranslatef(.25F, .5F, 0);
      GL11.glMatrixMode(GL11.GL_MODELVIEW);
    });
    DIRT.put("line polygon mode", () -> GL11.glPolygonMode(0x0408, 0x1B01));
    DIRT.put("clockwise front face", () -> GL11.glFrontFace(0x0900));
    DIRT.put("an instancing mod's whole state (program, vertex array, buffers, generic arrays)", () -> {
      org.lwjgl.opengl.GL20.glUseProgram(PROGRAM);
      org.lwjgl.opengl.GL30.glBindVertexArray(VERTEX_ARRAY);
      org.lwjgl.opengl.GL15.glBindBuffer(0x8892, ARRAY_BUFFER);
      org.lwjgl.opengl.GL15.glBindBuffer(0x8893, ELEMENT_BUFFER);
      for (int i = 0; i < 12; i++) org.lwjgl.opengl.GL20.glEnableVertexAttribArray(i);
    });
    // Seeded random mixes of the single dirts (the instancing mod's whole state aside), at least two each.
    List<Map.Entry<String, Runnable>> atoms = new ArrayList<>(DIRT.entrySet());
    atoms.removeIf(e -> e.getKey().startsWith("an instancing"));
    Random random = new Random(20);
    for (int n = 0; n < 24; n++) {
      List<Map.Entry<String, Runnable>> mix = new ArrayList<>();
      while (mix.size() < 2) {
        mix.clear();
        for (Map.Entry<String, Runnable> a : atoms) if (random.nextInt(100) < 30) mix.add(a);
      }
      // texture unit 1 through GlStateManager and behind it are one unit: keep the one listed first
      List<Runnable> runs = mix.stream().map(Map.Entry::getValue).toList();
      DIRT.put("random mix " + n + ": " + String.join(" + ", mix.stream().map(Map.Entry::getKey).toList()), () -> runs.forEach(Runnable::run));
    }
    // Stage 22 (after the mixes, so they stay as they were). Argentum 1.1.1+ captures each living entity's render and
    // defers TextureManager binds meanwhile (Argentum): what GL has bound is the entity's skin, which the capture's
    // first model part bound at its display list.
    DIRT.put(CAPTURE, () -> {
      GlStateManager.bindTexture(SKIN);
      Argentum.capturing = true;
    });
    // Stage 23: Argentum 1.3 also defers GlStateManager's modelview calls from the capture's start (the head of
    // LivingEntityRenderer.render) until something loads its view (Argentum): GL keeps the matrix the capture began with.
    DIRT.put(DEFERRED_MODELVIEW, () -> {
      GlStateManager.bindTexture(SKIN);
      Argentum.capturing = true;
      Argentum.openView();
    });
    // EvergreenHUD's player preview and PolyCompose's entity preview enable it with raw GL around their entity render.
    DIRT.put("GL_NORMALIZE on behind GlStateManager's cache (a mod's entity preview)", () -> GL11.glEnable(GL11.GL_NORMALIZE));
  }


  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("(none: the mod's own paths against themselves)", "every draw path through its entry point (`GlGuard`), clean and from "
        + DIRT.size() + " dirty inherited GL states");
    DiffRender d = DiffRender.ready(env);
    // GL 3.0, vertex array objects and instanced arrays (the GPU particles' context), framebuffers (the beam glow); the
    // emote program compiles (its draws are recorded as program draws).
    org.lwjgl.opengl.GLContext.extend("OpenGL30", "GL_ARB_vertex_array_object", "GL_ARB_instanced_arrays", "GL_ARB_draw_instanced",
        "GL_ARB_framebuffer_object");
    GlRecorder.fuzzPrograms = true;
    R.setStatic(Class.forName("blcosmetics.render.particle.GpuParticles"), "program", -1);
    R.setStatic(blcosmetics.render.BeamGlow.class, "supported", null);
    blcosmetics.emote.EmoteBridge.resetShader();
    guard("resetForTest");
    try {
      for (Path p : paths(env, d)) {
        if (!args.asset(p.name)) continue;
        for (int w = 0; w < 4; w++) { // first draws register textures and load meshes and animations
          run(p, () -> {});
          Direct.flush();
        }
        dirty(r, p);
      }
    } finally {
      GlRecorder.fuzzPrograms = false;
      blcosmetics.render.particle.ParticleBridge.clear();
      // every problem, one per line (the report keeps a few per kind): build/badlionDiff/dirty.tsv
      java.nio.file.Files.write(java.nio.file.Paths.get("build/badlionDiff/dirty.tsv"), problems);
    }
  }

  /** "path \t starting state \t problem" for every problem found, in order. */
  private final List<String> problems = new ArrayList<>();

  private void problem(Report r, String kind, String path, String dirt, String problem) {
    r.diff(kind, path + ": " + problem);
    problems.add(path + "\t" + dirt + "\t" + problem);
  }

  // ---- the paths ----

  /** stage 19's mixed crowd (bench19.py MIXED) and stage 16's fire crowd (bench.py LOAD): every kind of cosmetic. */
  private static final String[] MIXED = {"CAPE:747:RECTANGLE,HAT:2,WINGS:8", "CAPE:745:CURVED_RECTANGLE,PET:2", "CAPE:746:DYNAMIC_CURVE,HAT:241",
      "CAPE:147:RECTANGLE,WINGS:56", "CAPE:3:CURVED_RECTANGLE,MASK:178", "CAPE:313,BOOTS:1", "CAPE:4:DYNAMIC_CURVE,HAT:288", "EARS:40,PET:74",
      "CAPE:745:RECTANGLE,PET:72", "CAPE:891:DYNAMIC_CURVE,WINGS:1", "CAPE:746:CURVED_RECTANGLE,BACK:11", "CAPE:747:DYNAMIC_CURVE,HAT:243,BOOTS:2",
      "CAPE:464", "CAPE:3:RECTANGLE,TAIL:110", "CAPE:147:DYNAMIC_CURVE,WINGS:62", "HAT:1,PET:19", "CAPE:4:RECTANGLE,AURA:2",
      "CAPE:745:DYNAMIC_CURVE,BANDANA:345", "CAPE:746:RECTANGLE,HAT:3,TAIL:120", "CAPE:747:CURVED_RECTANGLE,SHIELD:2,PET:95",
      "CAPE:313,WINGS:8,HAT:288,BOOTS:1,AURA:1", "CAPE:891,WINGS:89,PET:19", "CAPE:147,HAT:18,BOOTS:4,AURA:2,PET:70",
      "WINGS:108,SHIELD:2,BANDANA:345,TAIL:120", "CAPE:1173,PET:95,BOOTS:7",
      // DiffRender's loadouts: the shader cosmetics, a back bow and shield, arm bands, Mini Me
      "CAPE:313,WINGS:8,HAT:18,BANDANA:345,SHIELD:2,BOOTS:1,PET:1,PLAYER_PET:1,ARM_BAND:3",
      "CAPE:891,SHIELD:250,BANDANA:345,AURA:1,TAIL:108,BELT:1,MASK:64,BACK:1"};

  static List<Equipped> loadout(String spec) {
    List<Equipped> out = new ArrayList<>();
    for (String item : spec.split(",")) {
      String[] p = item.split(":");
      com.google.gson.JsonObject global = new com.google.gson.JsonObject();
      if (p.length > 2) global.addProperty("cloakRenderType", p[2]);
      out.add(new Equipped(Integer.parseInt(p[1]), CosmeticType.valueOf(p[0]), new com.google.gson.JsonObject(), global));
    }
    return out;
  }

  private List<Path> paths(Env env, DiffRender d) throws Exception {
    List<Path> out = new ArrayList<>();
    DiffRender.Scenario standing = DiffRender.STANDING;
    DiffRender.Scenario emoting = DiffRender.SCENARIOS.stream().filter(s -> s.emote() != null).findFirst().orElse(null);
    for (String spec : MIXED) {
      List<Equipped> items = loadout(spec);
      RenderContext c = d.mod.context(standing);
      c.model = d.modelFor(standing);
      // two wearers in one pass: the second entry uses the pass's read
      out.add(new Path("world cosmetics " + spec, Pass.ENTITY, () -> {
        for (int n = 0; n < 2; n++) {
          GlStateManager.disableCull();
          d.mod.renderer.renderPreview(c, items);
        }
      }));
      out.add(new Path("world cosmetics, MD5 on the GPU " + spec, Pass.ENTITY, () -> {
        blcosmetics.render.Modelview.begin(); // as WorldRendererMixin brackets the entity pass (stage 21)
        blcosmetics.render.md5.Md5Gpu.open(true);
        for (int n = 0; n < 2; n++) {
          GlStateManager.disableCull();
          d.mod.renderer.renderPreview(c, items);
        }
        blcosmetics.render.Modelview.end();
        blcosmetics.render.md5.Md5Gpu.flush();
      }));
    }
    // Stage 23: a whole entity render as the game orders it. The mirror starts with the entity pass (WorldRendererMixin);
    // then, under the Argentum 1.3 state, the capture opens at the head of LivingEntityRenderer.render, so the player's
    // own transform (as renderLivingAt, the body yaw and PlayerRenderer.scale make it) is deferred before the cosmetics'
    // guard runs. The mirror has to see those calls too (GlStateManagerMixin's priority), and the guard has to load them.
    {
      List<Equipped> items = loadout(MIXED[0] + ",PET:2,CAPE:313");
      RenderContext c = d.mod.context(standing);
      c.model = d.modelFor(standing);
      out.add(new Path("world cosmetics in an entity render, MD5 on the GPU " + MIXED[0] + ",PET:2,CAPE:313", Pass.ENTITY, () -> {
        boolean capture = Argentum.viewOpen; // the dirt armed it: reopen it where the capture really starts
        Argentum.closeView();
        blcosmetics.render.Modelview.begin();
        blcosmetics.render.md5.Md5Gpu.open(true);
        if (capture) Argentum.openView();
        // vanilla transforms in the modelview mode; the cosmetics then start from the inherited mode (the dirt's)
        int mode = GlRecorder.matrixMode();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.translatef(1.5f, -1.62f, -3.25f);
        GlStateManager.rotatef(150.0f, 0.0f, 1.0f, 0.0f);
        GlStateManager.scalef(-1.0f, -1.0f, 1.0f);
        GlStateManager.scalef(0.9375f, 0.9375f, 0.9375f);
        GlStateManager.translatef(0.0f, -1.5078125f, 0.0f);
        GlStateManager.matrixMode(mode);
        for (int n = 0; n < 2; n++) {
          GlStateManager.disableCull();
          d.mod.renderer.renderPreview(c, items);
        }
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(mode);
        Argentum.closeView();
        blcosmetics.render.Modelview.end();
        blcosmetics.render.md5.Md5Gpu.flush();
      }));
    }
    if (emoting != null) {
      List<Equipped> items = loadout(MIXED[0] + ",PET:2,CAPE:313");
      RenderContext c = d.mod.context(emoting);
      c.model = d.modelFor(emoting);
      c.emoting = true;
      c.bones = DiffEmotes.modEmotes(env).posed(emoting.slim(), emoting.emote(), emoting.emoteTime());
      out.add(new Path("cosmetics on an emote's bones (" + emoting.name() + ")", Pass.ENTITY, () -> d.mod.renderer.renderPreview(c, items)));
    }
    // The emote's own meshes (EmoteController.render's guard around its draw: the harness has no player to render).
    blcosmetics.emote.EmoteBridge emotes = DiffEmotes.modEmotes(env);
    out.add(new Path("emote meshes", Pass.ENTITY, () -> guarded(() -> emotes.drawMeshes(false, DiffRender.LIGHT))));
    // Stage 22: the paths that bound through the TextureManager. Props the emote's own code draws (EmoteEffects: the
    // snowball in hand, the snow cloud from the particle sheet), at a frame each draws, posed as the emote is.
    blcosmetics.emote.Bobj.Armature arm = emotes.armature(false);
    for (blcosmetics.emote.EmoteBridge.Def def : emotes.defs().values()) {
      String impl = def.classImpl().substring(def.classImpl().lastIndexOf('.') + 1);
      int frame = switch (impl) {
        case "SnowballEmote" -> 60; // drawn from tick(27) to tick(144)
        case "SnowingEmote" -> 114; // the cloud's full size, 113 to 115
        default -> -1;
      };
      if (frame < 0) continue;
      blcosmetics.emote.EmoteEffects.Effect effect = DiffEmoteEffects.effect(def);
      blcosmetics.emote.EmoteContext context = DiffEmoteEffects.context(emotes.scale(false));
      effect.start(context);
      out.add(new Path("emote prop " + impl + " frame " + frame, Pass.ENTITY, () -> guarded(() -> {
        emotes.pose(false, arm, def.actionName(), frame + 0.5f);
        effect.progress(context, arm, frame, 0.5f);
      })));
    }
    // A cape with a glint (CosmeticGlint), on the plain and the MD5 cape; a bandana that redraws the player's head.
    com.google.gson.JsonObject glint = new com.google.gson.JsonObject();
    glint.addProperty("glintData", "{\"glint\":true}");
    com.google.gson.JsonObject rectangle = new com.google.gson.JsonObject();
    rectangle.addProperty("cloakRenderType", "RECTANGLE");
    List<Equipped> glinted = List.of(new Equipped(747, CosmeticType.CAPE, glint, rectangle), new Equipped(313, CosmeticType.CAPE, glint, new com.google.gson.JsonObject()));
    for (Equipped cape : glinted) {
      RenderContext c = d.mod.context(standing);
      c.model = d.modelFor(standing);
      out.add(new Path("glinted cape " + cape.id, Pass.ENTITY, () -> d.mod.renderer.renderPreview(c, List.of(cape))));
    }
    int headBandana = headBandana(d);
    if (headBandana > 0) {
      RenderContext c = d.mod.context(standing);
      c.model = d.modelFor(standing);
      List<Equipped> bandana = loadout("BANDANA:" + headBandana);
      out.add(new Path("bandana " + headBandana + " (redraws the head)", Pass.ENTITY, () -> d.mod.renderer.renderPreview(c, bandana)));
    }
    // Held items: swords (one a beam: the glow buffer's capture), a bow; third and first person, an inventory icon.
    for (String[] item : new String[][] {{"SWORD", "1", "DIAMOND_SWORD"}, {"SWORD", String.valueOf(beamSword(d)), "IRON_SWORD"}, {"BOW", "3", "BOW"}})
      for (String transform : new String[] {"THIRD_PERSON_RIGHT_HAND", "FIRST_PERSON_RIGHT_HAND", "GUI"}) {
        CosmeticType t = CosmeticType.valueOf(item[0]);
        Equipped e = d.mod.item(t, Integer.parseInt(item[1]), standing);
        blcosmetics.render.ItemCosmetics.Item renderer = d.mod.renderer.items().renderer(e);
        if (renderer == null) continue;
        net.minecraft.item.ItemStack stack = DiffItems.modStack(item[2], true);
        blcosmetics.render.ItemCosmetics.Transform tf = blcosmetics.render.ItemCosmetics.Transform.valueOf(transform);
        out.add(new Path("held item " + item[0] + " " + item[1] + " " + transform, transform.equals("GUI") ? Pass.GUI : Pass.ENTITY,
            () -> blcosmetics.render.ItemCosmetics.draw(renderer, 0, stack, tf, e)));
      }
    // The beam glow's composite at the end of the world (programs and a quad over the screen).
    out.add(new Path("beam glow composite", Pass.WORLD_LAST, () -> {
      R.set(blcosmetics.render.BeamGlow.WORLD, "drawn", true);
      blcosmetics.render.BeamGlow.compositeWorld();
    }));
    // The first-person arm band.
    for (boolean left : new boolean[] {false, true}) {
      com.google.gson.JsonObject data = new com.google.gson.JsonObject();
      data.addProperty("armBandData", "{\"hand\":\"" + (left ? "LEFT" : "RIGHT") + "\"}");
      Equipped band = new Equipped(3, CosmeticType.ARM_BAND, data, new com.google.gson.JsonObject());
      out.add(new Path("first-person arm band" + (left ? " (left)" : ""), Pass.ENTITY,
          () -> d.mod.renderer.firstPersonArmBand(d.modelFor(standing), false, band, left)));
    }
    // Sprays: placed and the ghost.
    blcosmetics.spray.Sprays.load(d.mod.catalog);
    @SuppressWarnings("unchecked")
    Map<Integer, blcosmetics.spray.Sprays.Def> defs = (Map<Integer, blcosmetics.spray.Sprays.Def>) R.getStatic(blcosmetics.spray.Sprays.class, "defs");
    blcosmetics.spray.Sprays.Def spray = new TreeMap<>(defs).firstEntry().getValue();
    for (boolean ghost : new boolean[] {false, true})
      out.add(new Path("spray " + spray.id() + (ghost ? " (ghost)" : ""), Pass.WORLD_LAST,
          () -> blcosmetics.spray.SprayRenderer.draw(0.5, 65.0, 0.5, blcosmetics.spray.Spray.Face.UP, 0, 64, 0, spray, ghost,
              (x, y, z) -> x == 0 && y == 64 && z == 0, new blcosmetics.spray.SprayRenderer.Camera(0, 0, 0))));
    // World particles, CPU and GPU (the last world pass: ParticleMixin's Emitters.renderWorld).
    worldParticles();
    for (boolean gpu : new boolean[] {false, true})
      out.add(new Path("world particles (" + (gpu ? "GPU" : "CPU") + ")", Pass.WORLD_LAST, () -> {
        boolean was = blcosmetics.render.RenderFlags.gpuParticles;
        blcosmetics.render.RenderFlags.gpuParticles = gpu;
        try {
          blcosmetics.render.particle.ParticleBridge.render(0.5f);
        } finally {
          blcosmetics.render.RenderFlags.gpuParticles = was;
        }
      }));
    // Name tag borders and the menus' cards (their entry points' guards: Icons/NameTagBorder.nameTag and
    // Gui3Screen.render; the harness calls below them, so the guard is put around as the game's entry does).
    java.lang.reflect.Method border = R.method(Class.forName("blcosmetics.render.NameTagBorder"), "draw", int.class, int.class, int.class, int.class,
        Class.forName("blcosmetics.render.NameTagBorder$Style"));
    java.lang.reflect.Method style = R.method(Class.forName("blcosmetics.render.NameTagBorder"), "style", Equipped.class);
    Object borderStyle = R.invoke(style, null, new Equipped(1, CosmeticType.INSIDER_NAMETAG_BORDER, new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
    out.add(new Path("name tag border", Pass.GUI, () -> guarded(() -> R.invoke(border, null, -21, 21, -1, 8, borderStyle))));
    java.lang.reflect.Method thumbnail = R.method(blcosmetics.ui.CosmeticsScreen.class, "thumbnail", blcosmetics.account.Cosmetic.class, float.class,
        float.class, float.class, boolean.class);
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    for (String[] card : new String[][] {{"CAPE", "313"}, {"PET", "19"}, {"WINGS", "8"}, {"SWORD", "1"}}) {
      blcosmetics.account.Cosmetic cosmetic = new blcosmetics.account.Cosmetic(Integer.parseInt(card[1]), CosmeticType.valueOf(card[0]),
          new com.google.gson.JsonObject(), new com.google.gson.JsonObject(), null, false, 0, null, 0, 0, null);
      out.add(new Path("menu card " + card[0] + " " + card[1], Pass.GUI, () -> guarded(() -> {
        Hooks.stream = new Random(7);
        R.invoke(thumbnail, null, cosmetic, 100f, 50f, 60f, false);
      })));
    }
    return out;
  }

  /** {@code body} inside the guard, as the game's entry point above the harness's call runs it. */
  private static void guarded(Runnable body) {
    guard("enter");
    try {
      body.run();
    } finally {
      guard("exit");
    }
  }

  /**
   * The mod's {@code GlGuard} (stage 20), by reflection: the same harness also runs the mod as it was before the guard
   * (the "before" fuzz in the stage 20 report), where there is none and these do nothing.
   */
  private static final Class<?> GUARD = guardClass();

  private static Class<?> guardClass() {
    try {
      return Class.forName("blcosmetics.render.GlGuard");
    } catch (ClassNotFoundException none) {
      return null;
    }
  }

  private static void guard(String method) {
    if (GUARD != null) R.callStatic(GUARD, method);
  }

  /** A sword the catalog marks as a beam (its glow draws through the beam glow's buffer), else sword 1. */
  private static int beamSword(DiffRender d) {
    for (int id = 1; id < 2000; id++) {
      blcosmetics.Catalog.Def def = d.mod.catalog.def(CosmeticType.SWORD, id);
      if (def != null && def.itemData != null && def.itemData.beam) return id;
    }
    return 1;
  }

  /** A bandana the catalog has redraw the player's head ({@code renderPlayerHead}), else 0. */
  private static int headBandana(DiffRender d) {
    for (int id = 1; id < 2000; id++) {
      blcosmetics.Catalog.Def def = d.mod.catalog.def(CosmeticType.BANDANA, id);
      if (def != null && def.renderPlayerHead) return id;
    }
    return 0;
  }

  /** Particles for the world pass, and what its camera reads from an unstarted client. */
  private static void worldParticles() throws Exception {
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    if (R.get(mc, "entityRenderDispatcher") == null) R.set(mc, "entityRenderDispatcher", R.allocate(net.minecraft.client.render.entity.EntityRenderDispatcher.class));
    Object renderer = mc.gameRenderer;
    if (R.get(renderer, "minecraft") == null) R.set(renderer, "minecraft", mc);
    if (R.get(renderer, "lightMapTextureLocation") == null)
      R.set(renderer, "lightMapTextureLocation", new net.minecraft.resource.Identifier("dynamic/lightmap_1"));
    blcosmetics.render.particle.ParticleBridge.spawn(40);
  }

  // ---- runs ----

  /** {@link GlRecorder#env}'s text for unit 1's texture matrix as vanilla's enableLightMap sets it (scale 1/256, translate 8). */
  private static final String LIGHTMAP_MATRIX = Arrays.toString(new double[] {1 / 256.0, 0, 0, 0, 0, 1 / 256.0, 0, 0, 0, 0, 1 / 256.0, 0,
      8 / 256.0, 8 / 256.0, 8 / 256.0, 1});

  /** One run of a path: its draws with the state each saw, and the state left. */
  private record Run(List<GlRecorder.Draw> draws, List<Map<String, Object>> envs, List<float[]> attribs, Map<String, Object> left, String cache) {}

  private Run run(Path p, Runnable dirt) {
    p.pass.enter(Pass.MOD);
    // Unit 1's texture matrix as vanilla's enableLightMap leaves it for the rest of the frame (scale 1/256, translate 8),
    // and the modelview mode (GlMirror's too: a dirt may have left it in another).
    GlStateManager.activeTexture(0x84C1);
    GlStateManager.matrixMode(0x1702);
    GlStateManager.loadIdentity();
    GlStateManager.scalef(1 / 256F, 1 / 256F, 1 / 256F);
    GlStateManager.translatef(8, 8, 8);
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.activeTexture(0x84C0);
    guard("pass");
    Argentum.capturing = false;
    Argentum.deferred = -1;
    Argentum.viewOpen = false;
    dirt.run();
    Map<String, Object> start = GlRecorder.env();
    String cacheBefore = cacheMismatch();
    GlRecorder.draws.clear();
    GlRecorder.drawEnvs.clear();
    GlRecorder.drawAttribs.clear();
    Hooks.stream = new Random(42);
    boolean pending;
    try {
      p.run.run();
    } finally {
      Argentum.closeView(); // the capture finishes (its view ends), then the batch flushes
      pending = Argentum.flush(); // the capture closes: a bind still deferred would land on the entity's next display list
    }
    Map<String, Object> after = GlRecorder.env();
    Map<String, Object> left = new LinkedHashMap<>();
    if (pending) left.put("deferred TextureManager bind", "left pending (lands on the next display list)");
    for (Map.Entry<String, Object> e : start.entrySet())
      if (!Objects.equals(e.getValue(), after.get(e.getKey()))) left.put(e.getKey(), e.getValue() + " -> " + after.get(e.getKey()));
    // Unit 1's texture matrix is vanilla's lightmap transform: GameRenderer.enableLightMap (the particle pass calls it)
    // writes it every time, as vanilla's own passes do; only another value left there counts.
    if (LIGHTMAP_MATRIX.equals(after.get("textureMatrix1"))) left.remove("textureMatrix1");
    for (String k : after.keySet()) if (!start.containsKey(k)) left.put(k, "(none) -> " + after.get(k));
    String cacheAfter = cacheMismatch();
    // a cache already out of step before (the raw unit-1 dirt) may be put in step, not the reverse
    return new Run(new ArrayList<>(GlRecorder.draws), new ArrayList<>(GlRecorder.drawEnvs), new ArrayList<>(GlRecorder.drawAttribs), left,
        cacheBefore.isEmpty() ? cacheAfter : "");
  }

  /** Where GlStateManager's cache (active unit, units 0 and 1's textures) disagrees with GL, or "". */
  private static String cacheMismatch() {
    try {
      Field unitField = GlStateManager.class.getDeclaredField("texture");
      unitField.setAccessible(true);
      int unit = unitField.getInt(null);
      if (unit != GlRecorder.state.activeTexture - 0x84C0) return "active unit: cache " + unit + ", GL " + (GlRecorder.state.activeTexture - 0x84C0);
      Field texturesField = GlStateManager.class.getDeclaredField("TEXTURES");
      texturesField.setAccessible(true);
      Object[] units = (Object[]) texturesField.get(null);
      for (int u = 0; u < 2; u++) {
        Field id = units[u].getClass().getDeclaredField("texture");
        id.setAccessible(true);
        int cached = id.getInt(units[u]), bound = GlRecorder.state.textures.getOrDefault(0x84C0 + u, 0);
        if (cached != bound) return "unit " + u + " texture: cache " + cached + ", GL " + bound;
      }
      return "";
    } catch (ReflectiveOperationException e) {
      return "cache unreadable: " + e;
    }
  }

  /**
   * The path from its pass's clean state, then from each {@link #DIRT}: every draw must be the same and drawn through
   * nothing of the dirt's, the state it inherited must be left as it was, and GlStateManager's cache must match GL.
   */
  private void dirty(Report r, Path p) {
    Run clean;
    try {
      clean = run(p, () -> {});
    } catch (RuntimeException failed) {
      problem(r, "path fails from a clean start", p.name, "clean", String.valueOf(failed));
      return;
    }
    if (!clean.left.isEmpty()) problem(r, "state left changed from a clean start", p.name, "clean", "left changed: " + clean.left);
    if (!clean.cache.isEmpty()) problem(r, "GlStateManager cache out of step from a clean start", p.name, "clean", clean.cache);
    r.count("paths");
    r.count("clean draws", clean.draws.size());
    Map<String, Integer> kinds = new TreeMap<>();
    for (Map<String, Object> e : clean.envs) kinds.merge(String.valueOf(e.get("kind")), 1, Integer::sum);
    r.note(p.name + " (" + p.pass + "): " + clean.draws.size() + " draws " + kinds);
    if (clean.draws.isEmpty()) problem(r, "path draws nothing from a clean start", p.name, "clean", "no draws: nothing to check");
    for (Map.Entry<String, Runnable> dirt : DIRT.entrySet()) {
      String problem;
      Run d = null;
      try {
        d = run(p, dirt.getValue());
        problem = problem(clean, d);
      } catch (RuntimeException failed) {
        problem = "the path failed: " + failed;
      }
      r.count("path × dirty state runs");
      if (problem != null) {
        problem(r, "inherited state: " + dirt.getKey(), p.name, dirt.getKey(), problem);
        continue;
      }
      r.count("draws checked", d.draws.size());
    }
  }

  private static String problem(Run clean, Run d) {
    if (clean.draws.size() != d.draws.size()) return "draws: clean " + clean.draws.size() + ", dirty " + d.draws.size();
    for (int i = 0; i < d.draws.size(); i++) {
      GlRecorder.Draw x = clean.draws.get(i), y = d.draws.get(i);
      Map<String, Object> e = d.envs.get(i), ce = clean.envs.get(i);
      String at = "draw " + i + " (" + e.get("kind") + "): ";
      if (x.mode() != y.mode() || x.vertices().size() != y.vertices().size()) return at + "different primitive or vertex count";
      for (int v = 0; v < x.vertices().size(); v++)
        if (!same(x.vertices().get(v), y.vertices().get(v))) return at + "vertex " + v + " differs: clean " + text(x.vertices().get(v)) + ", dirty " + text(y.vertices().get(v));
      if (!Arrays.equals(clean.attribs.get(i), d.attribs.get(i))) return at + "the program's generic array values differ";
      if (!near(x.modelview(), y.modelview())) return at + "modelview differs: clean " + Arrays.toString(x.modelview()) + ", dirty " + Arrays.toString(y.modelview());
      if (!Arrays.equals(x.projection(), y.projection())) return at + "projection differs";
      String tx = GlRecorder.name(x.state().textures.getOrDefault(0x84C0, 0)), ty = GlRecorder.name(y.state().textures.getOrDefault(0x84C0, 0));
      // what unit 0 has bound matters where the draw samples it: a program, or texturing on (an untextured draw doesn't)
      boolean sampled = "program".equals(e.get("kind")) || x.state().textured.contains(0x84C0) || y.state().textured.contains(0x84C0);
      if (sampled && !tx.equals(ty)) return at + "unit 0 texture: clean " + tx + ", dirty " + ty;
      if (!Objects.equals(ce.get("textureMatrix"), e.get("textureMatrix"))) return at + "texture matrix " + e.get("textureMatrix");
      int program = (Integer) e.get("program");
      if (program == PROGRAM) return at + "drawn through the inherited program";
      if (!GlRecorder.programName(program).equals(GlRecorder.programName((Integer) ce.get("program"))))
        return at + "program " + GlRecorder.programName(program) + ", clean " + GlRecorder.programName((Integer) ce.get("program"));
      if (!"1b02".equals(e.get("polygonMode"))) return at + "polygon mode " + e.get("polygonMode");
      if (Boolean.TRUE.equals(e.get("compilingList"))) return at + "compiled into a display list";
      if (!"immediate".equals(e.get("kind"))) { // an array, buffer or program draw
        if (Integer.valueOf(VERTEX_ARRAY).equals(e.get("vertexArray"))) return at + "drawn with the inherited vertex array bound";
        if (!Objects.equals(ce.get("vertexArray"), e.get("vertexArray"))) return at + "vertex array " + e.get("vertexArray") + ", clean " + ce.get("vertexArray");
        @SuppressWarnings("unchecked") Set<Integer> generic = new TreeSet<>((Set<Integer>) e.get("genericArrays"));
        if ("array".equals(e.get("kind"))) {
          // fixed-function draws read the generic arrays NVIDIA aliases onto their inputs
          generic.retainAll(Set.of(0, 2, 3, 8, 9));
          if (!generic.isEmpty()) return at + "fixed-function draw with generic arrays " + generic + " enabled";
          if (!Objects.equals(ce.get("clientArrays"), e.get("clientArrays"))) return at + "client arrays " + e.get("clientArrays") + ", clean " + ce.get("clientArrays");
        } else if (!generic.equals(ce.get("genericArrays"))) return at + "program draw with generic arrays " + generic + ", clean " + ce.get("genericArrays");
        int buffer = (Integer) e.get("arrayBuffer"), cleanBuffer = (Integer) ce.get("arrayBuffer");
        if (buffer == ARRAY_BUFFER || (buffer == 0) != (cleanBuffer == 0)) return at + "array buffer " + buffer + ", clean " + cleanBuffer;
        int elements = (Integer) e.get("elementBuffer");
        if (elements == ELEMENT_BUFFER) return at + "drawn with the inherited element buffer bound";
      }
    }
    if (!d.left.isEmpty()) return "left changed: " + d.left;
    if (!d.cache.isEmpty()) return "GlStateManager cache out of step with GL afterwards: " + d.cache;
    return null;
  }

  /**
   * The same matrix up to double rounding (each column relative to its largest entry): Argentum 1.3's view multiplies its
   * deferred product into GL at once, where the clean run applied each call in turn.
   */
  private static boolean near(double[] a, double[] b) {
    for (int c = 0; c < 16; c += 4) {
      double size = 1e-9;
      for (int r = 0; r < 4; r++) size = Math.max(size, Math.max(Math.abs(a[c + r]), Math.abs(b[c + r])));
      for (int r = 0; r < 4; r++) if (Math.abs(a[c + r] - b[c + r]) > 1e-9 * size) return false;
    }
    return true;
  }

  private static String text(GlRecorder.Vertex a) {
    return String.format("(%s %s %s uv %s %s n %s %s %s rgba %s light %s %s)", a.x(), a.y(), a.z(), a.u(), a.v(), a.nx(), a.ny(), a.nz(),
        Arrays.toString(a.rgba()), a.lu(), a.lv());
  }

  private static boolean same(GlRecorder.Vertex a, GlRecorder.Vertex b) {
    // bit for bit (a degenerate normal in an asset is NaN on both runs)
    return Arrays.equals(new float[] {a.x(), a.y(), a.z(), a.u(), a.v(), a.nx(), a.ny(), a.nz(), a.lu(), a.lv()},
        new float[] {b.x(), b.y(), b.z(), b.u(), b.v(), b.nx(), b.ny(), b.nz(), b.lu(), b.lv()}) && Arrays.equals(a.rgba(), b.rgba());
  }
}
