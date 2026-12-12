package com.kazforge.jsonapi.jackson3.internal.mapping;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/**
 * Internal serializer that gives the presence marker a deterministic wire shape independent of any
 * caller property naming strategy. Built-in wrappers use the original boolean flag and value.
 * Application wrappers use an embedded marker and include the payload only when supplied. The
 * marker value is serialized through the caller-derived configuration, so JSON-compatible wire
 * values retain normal mapper serialization semantics. Only the derived PATCH DTO binder mapper
 * registers this serializer; the caller's mapper is never mutated.
 */
final class PresenceMarkerSerializer extends ValueSerializer<PresenceMarker> {

  private static final String PRESENT = "present";
  private static final String VALUE = "value";

  static final PresenceMarkerSerializer INSTANCE = new PresenceMarkerSerializer();

  private PresenceMarkerSerializer() {}

  @Override
  public void serialize(PresenceMarker marker, JsonGenerator gen, SerializationContext context) {
    gen.writeStartObject();
    if (marker.conversion() == null) {
      gen.writeBooleanProperty(PRESENT, marker.present());
    } else {
      // Only a prepared application-wrapper occurrence can carry this token through convertValue.
      gen.writeName(PRESENT);
      gen.writeEmbeddedObject(marker);
      if (!marker.present()) {
        gen.writeEndObject();
        return;
      }
    }
    gen.writeName(VALUE);
    if (marker.value() == null) {
      gen.writeNull();
    } else {
      ValueSerializer<Object> serializer =
          context.findTypedValueSerializer(marker.value().getClass(), false);
      serializer.serialize(marker.value(), gen, context);
    }
    gen.writeEndObject();
  }
}
