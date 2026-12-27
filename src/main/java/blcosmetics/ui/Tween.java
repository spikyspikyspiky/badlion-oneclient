package blcosmetics.ui;

/**
 * {@code aNE} (research/src/net/badlion/a/aNE.java): exponential approach to a target, {@code x += (target - x) *
 * min(1, dt * rate)} per update with dt in seconds of wall time, snapping within 0.001.
 */
public final class Tween {
  private float rate, target, value;
  private long last = -1L;

  public Tween(float value, float rate) {
    this.target = value;
    this.value = value;
    this.rate = rate;
  }

  public float update() {
    long now = System.nanoTime();
    float dt = last == -1L ? 0.0f : (now - last) / 1.0E9f;
    last = now;
    value += (target - value) * Math.min(1.0f, dt * rate);
    if (Math.abs(value - target) < 0.001f) value = target;
    return value;
  }

  public void target(float t) {
    target = t;
  }

  public float targetValue() {
    return target;
  }

  public float value() {
    return value;
  }

  public void set(float v) {
    value = v;
  }
}
