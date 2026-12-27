package blcosmetics.emote;

/**
 * Plays one action at 20 Hz, {@code ew_2} (research/src/net/badlion/a/ew_2.java:14-100) as written, including its quirk
 * that {@link #time(float)} also counts down loops when the interpolated time wraps.
 */
final class ActionPlayer {
  final Bobj.Action action;
  /** {@code pt}: the current frame. */
  float time;
  final int duration;
  float speed = 1.0f;
  boolean looping;
  boolean supportsRunning;
  /** {@code px}: repetitions left. */
  int repeats = -1;

  ActionPlayer(Bobj.Action action) {
    this.action = action;
    this.duration = action.duration();
  }

  boolean finished() {
    return looping ? repeats == 0 : time > (float) duration;
  }

  /** {@code update()}, once per tick. */
  void update() {
    if (looping || time <= (float) duration) time += speed;
    if (looping) {
      if (time >= (float) duration && speed > 0.0f) {
        time -= (float) duration;
        if (repeats > 0) --repeats;
      } else if (time < 0.0f && speed < 0.0f) {
        time = (float) duration + time;
        if (repeats > 0) --repeats;
      }
    }
  }

  /** {@code u(partial)}. */
  float time(float partial) {
    float t = time + partial * speed;
    if (looping) {
      if (t >= (float) duration && speed > 0.0f) {
        t -= (float) duration;
        if (repeats > 0) --repeats;
      } else if (time < 0.0f && speed < 0.0f) {
        t = (float) duration + t;
        if (repeats > 0) --repeats;
      }
    }
    return t;
  }

  /** {@code a(ea_1, partial)}: every bone group at {@code time(partial)}. */
  void apply(Bobj.Armature armature, float partial) {
    for (Bobj.Group g : action.groups) {
      Bobj.Bone b = armature.bones.get(g.bone);
      if (b == null) continue;
      g.apply(b, time(partial));
    }
  }
}
