package blcosmetics.asset;

import java.io.IOException;

/**
 * A read failed because its CDN chunk couldn't be downloaded right now (a network blip, both hosts down, a stalled
 * download), not because the file is missing or broken. Loaders don't cache this as a miss: the chunk is retried, so
 * whatever asked for the file asks again later ({@link CdnAssets#read}).
 */
public final class ChunkUnavailableException extends IOException {
  public ChunkUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
