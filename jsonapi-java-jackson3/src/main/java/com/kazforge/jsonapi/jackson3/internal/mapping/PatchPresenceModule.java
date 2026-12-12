package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.patch.PatchPresence;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.module.SimpleDeserializers;
import tools.jackson.databind.module.SimpleModule;

/**
 * Registers the minimal internal {@link PatchPresence} deserializer and the deterministic {@link
 * PresenceMarker} serializer on the derived binder mapper used by the typed PATCH DTO path. The
 * caller's mapper is never mutated.
 */
public final class PatchPresenceModule extends SimpleModule {

  private static final ValueDeserializer<Object> INVALID_WRAPPER =
      new ValueDeserializer<>() {
        @Override
        public Object deserialize(
            tools.jackson.core.JsonParser parser,
            tools.jackson.databind.DeserializationContext context) {
          return context.reportInputMismatch(
              Object.class, "Invalid PATCH presence wrapper declaration");
        }
      };

  public PatchPresenceModule(SerializationConfig serialization) {
    super("jsonapi-java-patch-presence");
    setDeserializers(
        new SimpleDeserializers() {
          @Override
          public @Nullable ValueDeserializer<?> findBeanDeserializer(
              JavaType type, DeserializationConfig config, BeanDescription.Supplier description) {
            if (type.getRawClass() == PatchPresence.class) return new PatchPresenceDeserializer();
            if (!PresenceWrapper.marked(type)) return null;
            try {
              var layout = PresenceWrapper.resolve(type, config, serialization, description);
              return layout == null ? INVALID_WRAPPER : new PatchPresenceDeserializer(layout);
            } catch (IllegalArgumentException | IllegalStateException ambiguous) {
              // Jackson reports conflicting creators during introspection. Attribute the
              // declaration failure at the owning PATCH member during preflight.
              return INVALID_WRAPPER;
            }
          }
        });
    addSerializer(PresenceMarker.class, PresenceMarkerSerializer.INSTANCE);
  }
}
