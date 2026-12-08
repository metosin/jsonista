package jsonista.jackson;

import clojure.lang.Keyword;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.KeyDeserializer;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns JSON object keys into Clojure keywords, with a bounded cache in front
 * of {@code Keyword.intern}.
 *
 * <p>{@code Keyword.intern} allocates a {@code Symbol} and looks up Clojure's
 * global keyword table on every call, while JSON key sets are usually small
 * and repeat a lot. The cache is cleared as a whole when it reaches
 * {@link #MAX_CACHED_KEYS} entries, the same strategy jackson-core's
 * {@code InternCache} uses. The size check and {@code clear} are not atomic;
 * the race only causes extra cache misses. Cached values are the interned
 * keywords themselves, so results are identical to calling
 * {@code Keyword.intern} directly.
 */
public class KeywordKeyDeserializer extends KeyDeserializer {

  private static final int MAX_CACHED_KEYS = 1024;

  private final ConcurrentHashMap<String, Keyword> cache = new ConcurrentHashMap<>(64);

  @Override
  public Object deserializeKey(String key, DeserializationContext ctxt) throws IOException, JsonProcessingException {
    Keyword kw = cache.get(key);
    if (kw == null) {
      kw = Keyword.intern(key);
      if (cache.size() >= MAX_CACHED_KEYS) {
        cache.clear();
      }
      cache.put(key, kw);
    }
    return kw;
  }
}
