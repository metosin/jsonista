package jsonista.jackson;

import clojure.lang.RT;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;

/**
 * Writes a map key as Clojure prints it, like the toString of a list or a vector.
 * Used for types whose toString is not useful, such as LazySeq.
 */
public class PrintStringKeySerializer extends StdSerializer<Object> {

  public PrintStringKeySerializer() {
    super(Object.class);
  }

  @Override
  public void serialize(Object value, JsonGenerator gen, SerializerProvider provider) throws IOException {
    gen.writeFieldName(RT.printString(value));
  }
}
