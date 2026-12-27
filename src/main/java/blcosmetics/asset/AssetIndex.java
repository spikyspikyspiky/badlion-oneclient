package blcosmetics.asset;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Badlion's asset index ({@code assets/blclient/assets.json}, the same file the launcher downloads as
 * {@code common-assets-v2/<build>-assets.json}): {@code {id, version, buildType, chunkData: [{chunkId, chunkHash,
 * chunkSize, availablePatches, files: [{hash, size, absolutePath}]}]}}. Each file lives in one chunk; chunk {@code n} is
 * {@code objects/data<n>.jar} in an install and {@code assets/chunks/<chunkHash>-<n>.zip} on the CDN.
 */
public record AssetIndex(int id, String version, Map<String, Integer> chunkOf, Map<Integer, String> chunkHash) {
  public static AssetIndex parse(byte[] json) throws IOException {
    try {
      JsonObject index = new JsonParser().parse(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
      Map<String, Integer> chunkOf = new HashMap<>();
      Map<Integer, String> hashes = new HashMap<>();
      for (JsonElement chunk : index.getAsJsonArray("chunkData")) {
        JsonObject c = chunk.getAsJsonObject();
        int id = c.get("chunkId").getAsInt();
        if (c.has("chunkHash")) hashes.put(id, c.get("chunkHash").getAsString());
        for (JsonElement file : c.getAsJsonArray("files")) chunkOf.put(file.getAsJsonObject().get("absolutePath").getAsString(), id);
      }
      return new AssetIndex(index.has("id") ? index.get("id").getAsInt() : -1,
          index.has("version") ? index.get("version").getAsString() : "?", Map.copyOf(chunkOf), Map.copyOf(hashes));
    } catch (RuntimeException bad) {
      throw new IOException("unreadable asset index", bad);
    }
  }

  /** Badlion strips one leading slash before asking its class loader ({@code x_0.ml}). */
  static String strip(String path) {
    return path.startsWith("/") ? path.substring(1) : path;
  }
}
