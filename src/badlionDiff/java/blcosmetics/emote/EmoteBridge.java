package blcosmetics.emote;

import blcosmetics.asset.AssetSource;
import java.lang.reflect.Field;
import java.util.*;

/**
 * The badlionDiff harness's window into the mod's package-private emote code (in the mod's package, test source set
 * only): the loaded models, definitions and meshes, and an {@link ActionPlayer} driven as {@code o_0.a} configures one.
 */
public final class EmoteBridge {
  public final EmoteModels models;

  public EmoteBridge(AssetSource assets) {
    models = new EmoteModels(assets);
    try {
      models.load();
    } catch (blcosmetics.asset.ChunkUnavailableException e) {
      throw new IllegalStateException("the mod's emote models didn't load", e);
    }
    if (!models.ready()) throw new IllegalStateException("the mod's emote models didn't load");
  }

  /** One emotes.json entry as the mod parsed it. */
  public record Def(String classImpl, String id, String title, int looping, boolean supportsRunning, String nextId,
                    List<String> props, String actionName, int repetitions) {}

  public Map<Integer, Def> defs() throws ReflectiveOperationException {
    Field f = EmoteModels.class.getDeclaredField("byCosmeticId");
    f.setAccessible(true);
    Map<Integer, Def> out = new TreeMap<>();
    @SuppressWarnings("unchecked") Map<Integer, EmoteDef> m = (Map<Integer, EmoteDef>) f.get(models);
    m.forEach((k, d) -> out.put(k, new Def(d.classImpl, d.id, d.title, d.looping, d.supportsRunning, d.nextId, d.props, d.actionName(), d.repetitions())));
    return out;
  }

  public Set<String> playable() { return models.playable; }

  @SuppressWarnings("unchecked")
  public Map<String, List<Integer>> idsByName() throws ReflectiveOperationException {
    Field f = EmoteModels.class.getDeclaredField("idsByName");
    f.setAccessible(true);
    return (Map<String, List<Integer>>) f.get(models);
  }

  public Bobj.Data data(boolean slim) { return (slim ? models.slim : models.steve).data; }

  /** The model's meshes in draw order: name and CPU arrays (null once uploaded). */
  public List<Map.Entry<String, Bobj.Arrays4>> meshes(boolean slim) throws ReflectiveOperationException {
    Field f = SkinnedMesh.class.getDeclaredField("arrays");
    f.setAccessible(true);
    List<Map.Entry<String, Bobj.Arrays4>> out = new ArrayList<>();
    for (SkinnedMesh m : (slim ? models.slim : models.steve).meshes) out.add(new AbstractMap.SimpleEntry<>(m.name, (Bobj.Arrays4) f.get(m)));
    return out;
  }

  /** {@code ek_2.ah(prop)}: loads a prop into both models. */
  public void loadProp(String prop) { models.loadProp(prop); }

  /** An action player for {@code action}, configured as {@code o_0.a(pr, Emote, null)} does for a remote player. */
  public static Player player(Bobj.Action action, int repetitions, boolean supportsRunning) {
    ActionPlayer p = new ActionPlayer(action);
    p.repeats = repetitions;
    p.supportsRunning = supportsRunning;
    if (p.repeats > 1) p.looping = true;
    return new Player(p);
  }

  /** A view of {@link ActionPlayer}. */
  public static final class Player {
    private final ActionPlayer p;

    Player(ActionPlayer p) { this.p = p; }

    public void update() { p.update(); }
    public float time() { return p.time; }
    public void setTime(float t) { p.time = t; }
    public float time(float partial) { return p.time(partial); }
    public int repeats() { return p.repeats; }
    public boolean finished() { return p.finished(); }
    public int duration() { return p.duration; }
    public void speed(float s) { p.speed = s; }
    public void apply(Bobj.Armature a, float partial) { p.apply(a, partial); }
  }

  /**
   * The mod's emote attachment for a wearer posed at {@code action}'s frame {@code time} on the default or slim model,
   * as {@code EmoteController.drawModel} poses its armature (bones reset, the action applied, skin matrices).
   */
  public blcosmetics.render.RenderContext.Attach posed(boolean slim, String action, float time) {
    EmoteController c = new EmoteController(models);
    if (slim) c.model = models.slim;
    Bobj.Armature arm = c.model.data.armatures.get("Armature");
    for (Bobj.Bone b : arm.ordered) b.reset();
    ActionPlayer p = new ActionPlayer(c.model.data.actions.get(action));
    p.time = time;
    p.apply(arm, 0);
    for (Bobj.Bone b : arm.ordered) arm.skin[b.index] = b.skin();
    return c.attach();
  }

  /** The vertex and fragment shader sources the mod skins with ({@code #version 150} when {@code core}). */
  public static String[] shaderSources(boolean core) throws ReflectiveOperationException {
    java.lang.reflect.Method v = SkinShader.class.getDeclaredMethod("vertex", boolean.class), f = SkinShader.class.getDeclaredMethod("fragment", boolean.class);
    v.setAccessible(true);
    f.setAccessible(true);
    return new String[] {(String) v.invoke(null, core), (String) f.invoke(null, core)};
  }

  /** A fresh instance of an emote's own code (the mod's {@code EmoteEffects.of}). */
  public static EmoteEffects.Effect effect(String classImpl, List<String> props) {
    return EmoteEffects.of(classImpl, props);
  }

  /** The default model's scale ({@code ex.scale}, {@code o_0.cr} copied from it). */
  public float scale(boolean slim) { return (slim ? models.slimConfig : models.steveConfig).scale; }

  /** The default or slim model's armature (bones reset when posed). */
  public Bobj.Armature armature(boolean slim) { return (slim ? models.slim : models.steve).data.armatures.get("Armature"); }

  /** Poses {@code arm} at {@code action}'s time {@code time} as {@code EmoteController.drawModel} does. */
  public void pose(boolean slim, Bobj.Armature arm, String action, float time) {
    for (Bobj.Bone b : arm.ordered) b.reset();
    ActionPlayer p = new ActionPlayer((slim ? models.slim : models.steve).data.actions.get(action));
    p.time = time;
    p.apply(arm, 0);
    for (Bobj.Bone b : arm.ordered) arm.skin[b.index] = b.skin();
  }

  /**
   * The dirty-state fuzz (DiffGlState): every mesh of the Steve (or slim) emote model drawn as
   * {@code EmoteController.drawMeshes} draws them (matrices captured once, each enabled mesh through its
   * {@code SkinnedMesh.draw} and the emote program, the buffers unbound after), without the armor passes.
   */
  public void drawMeshes(boolean slim, int light) {
    EmoteModels.Model model = slim ? models.slim : models.steve;
    ModelConfig config = slim ? models.slimConfig : models.steveConfig;
    Bobj.Armature arm = model.armature();
    pose(slim, arm, "emote_dab", 9.0f); // posed as an emote's frame (skin matrices set)
    SkinShader.captureMatrices();
    int drawn = 0;
    try {
      for (SkinnedMesh m : model.meshes) {
        if (m.name.startsWith("armor_") || m.armature != arm) continue;
        ModelConfig.Mesh cfg = config.meshes.get(m.name);
        if (cfg != null) {
          cfg.visible = true; // as EmoteController.render shows them for a visible player with every skin layer on
          cfg.alpha = 1.0f;
        }
        m.draw(cfg, models.textures, light);
        drawn++;
      }
      if (drawn == 0) throw new IllegalStateException("no emote mesh drawn (" + model.meshes.size() + " meshes, shader " + SkinShader.get() + ")");
    } finally {
      org.lwjgl.opengl.GL15.glBindBuffer(0x8892, 0); // GL_ARRAY_BUFFER
      org.lwjgl.opengl.GL15.glBindBuffer(0x8893, 0); // GL_ELEMENT_ARRAY_BUFFER
    }
  }

  /** The emote program built afresh (the fuzz lets it compile; DiffGlState). */
  public static void resetShader() throws ReflectiveOperationException {
    for (String f : new String[] {"instance", "failed"}) {
      java.lang.reflect.Field x = SkinShader.class.getDeclaredField(f);
      x.setAccessible(true);
      x.set(null, f.equals("failed") ? (Object) false : null);
    }
  }
}
