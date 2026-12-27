package blcosmetics.emote;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code default.json}/{@code slim.json}: the emote model config {@code ex_2} with its mesh materials {@code eq_2} and
 * hand attachments {@code ey_2}, read as Badlion's adapters read them ({@code et_2}, {@code es_2}, {@code ev_2};
 * research/src/net/badlion/a/et_2.java:22-56). Each player's controller holds its own deep copy ({@code ex_2.a}).
 */
public final class ModelConfig {
  float scale = 1.0f;
  float scaleItems = 1.0f;
  boolean renderHeldItems = true;
  String head = "head";
  final Map<String, Hand> leftHands = new HashMap<>();
  final Map<String, Hand> rightHands = new HashMap<>();
  final Map<String, Mesh> meshes = new HashMap<>();

  /** {@code eq_2}: texture (a {@code minecraft:} path), visibility, colour, alpha and the glint-pass fields. */
  /** One mesh's settings ({@code eq_2}); an emote's own code reads and sets {@code visible} and {@code texture}. */
  public static final class Mesh {
    public String texture;
    String overlay;
    public boolean visible = true;
    boolean smooth;
    int color = 0xFFFFFF;
    float alpha = 1.0f;
    boolean glint;
    float glintU, glintV;

    /** {@code eq_2.kc()}: texture, visibility, smooth, colour and alpha. */
    Mesh copy() {
      Mesh m = new Mesh();
      m.texture = texture;
      m.smooth = smooth;
      m.visible = visible;
      m.color = color;
      m.alpha = alpha;
      return m;
    }
  }

  /** {@code ey_2}: the bone and scale; Badlion parses x/y/z/rx/ry/rz but never uses them. */
  static final class Hand {
    final String bone;
    float sx = 1, sy = 1, sz = 1;

    Hand(String bone) {
      this.bone = bone;
    }

    Hand copy() {
      Hand h = new Hand(bone);
      h.sx = sx;
      h.sy = sy;
      h.sz = sz;
      return h;
    }
  }

  static ModelConfig parse(JsonObject o) {
    ModelConfig c = new ModelConfig();
    if (o.has("scale")) c.scale = o.get("scale").getAsFloat();
    if (o.has("scaleItems")) c.scaleItems = o.get("scaleItems").getAsFloat();
    if (o.has("renderHeldItems")) c.renderHeldItems = o.get("renderHeldItems").getAsBoolean();
    if (o.has("head")) c.head = o.get("head").getAsString();
    hands(c.leftHands, o.get("leftHands"));
    hands(c.rightHands, o.get("rightHands"));
    if (o.get("meshes") instanceof JsonObject meshes) {
      for (Map.Entry<String, JsonElement> e : meshes.entrySet()) {
        if (!(e.getValue() instanceof JsonObject m)) continue;
        Mesh mesh = new Mesh();
        if (m.has("texture")) mesh.texture = m.get("texture").getAsString();
        if (m.has("visible")) mesh.visible = m.get("visible").getAsBoolean();
        if (m.has("smooth")) mesh.smooth = m.get("smooth").getAsBoolean();
        c.meshes.put(e.getKey(), mesh);
      }
    }
    return c;
  }

  private static void hands(Map<String, Hand> into, JsonElement e) {
    if (e == null) return;
    into.clear();
    if (e.isJsonArray()) {
      for (JsonElement s : e.getAsJsonArray()) if (s.isJsonPrimitive()) into.put(s.getAsString(), new Hand(s.getAsString()));
    } else if (e instanceof JsonObject o) {
      for (Map.Entry<String, JsonElement> h : o.entrySet()) {
        Hand hand = new Hand(h.getKey());
        if (h.getValue() instanceof JsonObject v) {
          if (v.has("sx")) hand.sx = v.get("sx").getAsFloat();
          if (v.has("sy")) hand.sy = v.get("sy").getAsFloat();
          if (v.has("sz")) hand.sz = v.get("sz").getAsFloat();
        }
        into.put(hand.bone, hand);
      }
    }
  }

  /** {@code ex_2.a(ex_2)}: a deep copy of {@code o} into this. */
  void copyFrom(ModelConfig o) {
    scale = o.scale;
    scaleItems = o.scaleItems;
    renderHeldItems = o.renderHeldItems;
    head = o.head;
    leftHands.clear();
    rightHands.clear();
    meshes.clear();
    o.leftHands.forEach((k, v) -> leftHands.put(k, v.copy()));
    o.rightHands.forEach((k, v) -> rightHands.put(k, v.copy()));
    o.meshes.forEach((k, v) -> meshes.put(k, v.copy()));
  }
}
