package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.introspect.BeanPropertyDefinition;

/**
 * One JSON:API-mapped property from Jackson's effective deserialization view.
 *
 * <p>{@code effectiveProperty} is present only when the configured mapper's bean deserializer has a
 * bindable property for the logical name; it is the single authority for the effective
 * deserialization type, creator participation, injection-only exclusion, and active-view
 * visibility. A serialization-only declaration may therefore remain in the read mapping for
 * supplied-member diagnostics without becoming bindable, and its serialization-side primary type is
 * never used as a construction-path fallback.
 */
record ReadMappingProperty(
    BeanPropertyDefinition definition,
    @Nullable AnnotatedMember serializationMember,
    @Nullable SettableBeanProperty effectiveProperty,
    SemanticProperty metadata)
    implements MappingPropertyView {

  boolean deserializable() {
    return effectiveProperty != null;
  }

  void requireDeserializable(Class<?> rawType) {
    if (deserializable()) {
      return;
    }
    MappingLocation location = ResolvedTypeSupport.location(this);
    throw new JsonApiMappingException(
        MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY,
        rawType,
        location,
        "Supplied JSON:API member at '"
            + location
            + "' targets property '"
            + logicalName()
            + "' without an effective deserialization target on "
            + rawType.getName());
  }

  /** The effective property after bindability has been checked. */
  SettableBeanProperty effectivePropertyOrThrow() {
    return Objects.requireNonNull(effectiveProperty, "effectiveProperty");
  }

  @Override
  public JavaType type() {
    return effectiveProperty != null ? effectiveProperty.getType() : definition.getPrimaryType();
  }
}
