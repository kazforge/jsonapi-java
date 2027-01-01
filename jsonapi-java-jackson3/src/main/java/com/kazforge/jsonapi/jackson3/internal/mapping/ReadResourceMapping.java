package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Deserialization mapping for flat reads and both PATCH paths, resolved by {@link
 * MappingDefinitionCache}.
 *
 * <p>{@code sourceExternalNames} lists the property names Jackson does not ignore on input. A name
 * on that list is only a candidate for a source pointer: the root deserializer must also expose an
 * ordinary bean property for it.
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
