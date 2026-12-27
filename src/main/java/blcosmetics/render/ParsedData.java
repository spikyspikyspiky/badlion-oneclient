package blcosmetics.render;

import blcosmetics.Equipped;
import com.google.gson.JsonElement;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiFunction;

/**
 * One field of a cosmetic's data (a JSON string such as {@code borderStyle}), parsed once per value instead of on every
 * draw (stage 14). Keyed by the field's element (equal JSON values share a result; weak, so an entry goes with the data
 * that holds it) and by the context (e.g. the catalog entry, compared by identity). The menus build a new
 * {@link Equipped} per card per frame around the same data, and edit data in place with {@code addProperty}, which puts
 * a new element there, so neither defeats nor fools the cache. The parsed values are shared, so callers must only read
 * them (or, like the border style's layout, recompute what they change before each use). Render thread only.
 * {@code parse} gets the field's element (null when absent) and the context.
 */
final class ParsedData<C, T> {
  private record Entry<C, T>(C context, T value) {}

  private final String field;
  private final BiFunction<JsonElement, C, T> parse;
  private final Map<JsonElement, Entry<C, T>> byValue = new WeakHashMap<>();
  /** The result for an absent field, per context. */
  private final Map<C, T> absent = new IdentityHashMap<>();

  ParsedData(String field, BiFunction<JsonElement, C, T> parse) {
    this.field = field;
    this.parse = parse;
  }

  T get(Equipped e, C context) {
    JsonElement raw = e.data == null ? null : e.data.get(field);
    if (raw == null) {
      T value = absent.get(context);
      if (value == null) absent.put(context, value = parse.apply(null, context));
      return value;
    }
    Entry<C, T> hit = byValue.get(raw);
    if (hit != null && hit.context() == context) return hit.value();
    T value = parse.apply(raw, context);
    byValue.put(raw, new Entry<>(context, value));
    return value;
  }
}
