package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * JSON:API role and wire metadata for ordinary flat reads and both PATCH paths.
 *
 * <p>Unlike {@link ResourceMapping}, this mapping is resolved from Jackson's effective
 * deserialization model and records whether each mapped property has a bindable effective property.
 * It intentionally does not replace or weaken the serialization-oriented write mapping.
 *
 * <p>Creator participation is read from the configured bean deserializer's effective creator
 * properties rather than re-inferred from a serialization description: the external names of every
 * non-injection, view-eligible effective creator property, including unannotated properties that
 * are absent from the JSON:API read mapping, feed message-independent construction-failure
 * classification.
 *
 * <p>{@code sourceExternalNames} contains the non-ignored deserialization names. Source attribution
 * still requires an ordinary property on the contextual root deserializer.
 */
record ReadResourceMapping(
    String resourceType,
    @Nullable ReadMappingProperty identifierProperty,
    @Nullable ReadMappingProperty localIdProperty,
    List<ReadMappingProperty> attributes,
    List<ReadMappingProperty> relationships,
    @Nullable ReadMappingProperty resourceMeta,
    List<ReadMappingProperty> relationshipMetaProperties,
    Set<String> creatorPropertyNames,
    Set<String> sourceExternalNames,
    boolean beanDeserializer) {

  // A custom whole-DTO deserializer consumes the synthetic input without bean properties.
  boolean patchBindable(ReadMappingProperty property) {
    return property.deserializable() || !beanDeserializer;
  }

  // PATCH identity is id only, even when the DTO also declares a local ID.
  void forEachPatchProperty(Consumer<ReadMappingProperty> action) {
    if (identifierProperty != null) {
      action.accept(identifierProperty);
    }
    attributes.forEach(action);
    relationships.forEach(action);
    if (resourceMeta != null) {
      action.accept(resourceMeta);
    }
    relationshipMetaProperties.forEach(action);
  }

  /** Mapped properties in binding order for opt-in source attribution and failure paths. */
  Stream<ReadMappingProperty> properties() {
    return Stream.of(
            Stream.ofNullable(identifierProperty),
            Stream.ofNullable(localIdProperty),
            attributes.stream(),
            relationships.stream(),
            Stream.ofNullable(resourceMeta),
            relationshipMetaProperties.stream())
        .flatMap(stream -> stream);
  }
}
