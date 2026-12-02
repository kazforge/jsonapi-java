package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.mapping.ResourceReference;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * Bridges already-converted references across Jackson's in-memory DTO construction buffer. Only the
 * derived resource and typed PATCH binders register it. The serializer handles the internal marker
 * and the two input types accept only its embedded token; the module has no ID conversion, resource
 * deserialization, or document codec role.
 */
public final class ResourceReferenceModule extends SimpleModule {

  public ResourceReferenceModule() {
    super("jsonapi-java-resource-reference-binding");
    addSerializer(BoundReference.class, new ReferenceSerializer());
    ReferenceDeserializer deserializer = new ReferenceDeserializer();
    addDeserializer(ResourceReference.class, deserializer);
    addDeserializer(ResourceReference.ById.class, deserializer);
  }

  // Only the linkage binder can produce this marker. It has no JSON representation.
  record BoundReference(ResourceReference.ById<?, ?> value) {}

  private static final class ReferenceSerializer extends ValueSerializer<BoundReference> {
    @Override
    public void serialize(
        BoundReference marker, JsonGenerator generator, SerializationContext context) {
      generator.writeEmbeddedObject(marker);
    }
  }

  static final class ReferenceDeserializer extends ValueDeserializer<ResourceReference.ById<?, ?>> {
    @Override
    public ResourceReference.ById<?, ?> deserialize(
        JsonParser parser, DeserializationContext context) {
      if (parser.hasToken(JsonToken.VALUE_EMBEDDED_OBJECT)
          && parser.getEmbeddedObject()
              instanceof BoundReference(ResourceReference.ById<?, ?> value)) {
        return value;
      }
      return context.reportInputMismatch(
          ResourceReference.class, "Expected a resource reference bound from linkage");
    }
  }
}
