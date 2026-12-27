package blcosmetics.render;

/**
 * Whether the cape layer's callback ran for the entity whose layers are drawing ({@code CapeLayerMixin} sets it,
 * {@code CapeLayerFallbackMixin} resets and reads it; a mixin can't hold the shared static itself). Render thread only.
 */
public final class CapeLayerState {
  private CapeLayerState() {}

  public static boolean ran;
}
