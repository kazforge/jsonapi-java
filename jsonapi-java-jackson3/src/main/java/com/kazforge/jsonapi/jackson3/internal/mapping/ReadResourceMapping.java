package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * JSON:API role and wire metadata for inbound binding: ordinary flat reads and typed PATCH DTOs.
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

  /**
   * Projects the low-level PATCH definition from this same configured inbound mapping. Identity is
   * the {@code id} role only: {@code lid} never enters the command-identity fallback path even when
   * it is independently mapped for ordinary reads. Attribute, relationship, resource-meta, and
   * matched relationship-meta properties keep their effective deserialization types and bindability
   * and their resolved semantic names.
   */
  PatchResourceDefinition<ReadMappingProperty> patchDefinition() {
    return new PatchResourceDefinition<>(
        resourceType,
        patchPropertyOrNull(identifierProperty),
        patchProperties(attributes),
        patchProperties(relationships),
        patchPropertyOrNull(resourceMeta),
        patchProperties(relationshipMetaProperties));
  }

  private static List<PatchProperty<ReadMappingProperty>> patchProperties(
      List<ReadMappingProperty> properties) {
    List<PatchProperty<ReadMappingProperty>> patchProperties = new ArrayList<>(properties.size());
    for (ReadMappingProperty property : properties) {
      patchProperties.add(patchProperty(property));
    }
    return patchProperties;
  }

  private static @Nullable PatchProperty<ReadMappingProperty> patchPropertyOrNull(
      @Nullable ReadMappingProperty property) {
    return property == null ? null : patchProperty(property);
  }

  private static PatchProperty<ReadMappingProperty> patchProperty(ReadMappingProperty property) {
    return new PatchProperty<>(property, property.metadata(), property.deserializable());
  }
}
