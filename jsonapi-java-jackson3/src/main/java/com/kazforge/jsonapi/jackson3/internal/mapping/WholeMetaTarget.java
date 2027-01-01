package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/**
 * Checks declared types for properties that represent a whole {@code meta} object. Each operation
 * applies its own wrapper rules: reads, writes, and command PATCH allow up to one {@link Optional};
 * typed PATCH requires a presence wrapper and allows one {@code Optional} inside it.
 *
 * <p>The unwrapped type must be a Jackson POJO, a map-like type, or {@code Object}. The same
 * allowed types apply to {@code M} in {@code RelationshipLinkage<T, M>}.
 */
final class WholeMetaTarget {

  private static final String RESOURCE_META_LABEL = "Resource meta";
  private static final String RELATIONSHIP_META_LABEL = "Relationship meta";

  private final JsonMapper mapper;
  private final Map<JavaType, Boolean> beanShapeCache = new ConcurrentHashMap<>();

  WholeMetaTarget(JsonMapper mapper) {
    this.mapper = mapper;
  }

  boolean invalidReadWriteTarget(JavaType declared) {
    JavaType effective = unwrapOptional(declared);
    if (isOptional(effective)) {
      return true;
    }
    return !isObjectCompatible(effective);
  }

  /**
   * Invalid targets report {@link MappingDiagnostic#INVALID_META_TARGET} at their wire location.
   */
  void validateReadWriteTargets(ResourceMapping mapping, Class<?> rawType) {
    MappingProperty resourceMeta = mapping.resourceMeta();
    if (resourceMeta != null
        && invalidReadWriteTarget(resourceMeta.definition().getPrimaryType())) {
      throw invalidTarget(
          RESOURCE_META_LABEL,
          resourceMeta.logicalName(),
          rawType,
          RelationshipMetaSupport.resourceMetaLocation());
    }
    for (MappingProperty property : mapping.relationshipMetaProperties()) {
      if (invalidReadWriteTarget(property.definition().getPrimaryType())) {
        throw invalidTarget(
            RELATIONSHIP_META_LABEL,
            property.logicalName(),
            rawType,
            RelationshipMetaSupport.relationshipMetaLocation(property.jsonapiName()));
      }
    }
    validateRelationshipLinkageMeta(mapping.relationships(), rawType);
  }

  /** Validates whole-meta targets using effective deserialization-side property types. */
  void validateReadWriteTargets(ReadResourceMapping mapping, Class<?> rawType) {
    ReadMappingProperty resourceMeta = mapping.resourceMeta();
    if (resourceMeta != null && invalidReadWriteTarget(resourceMeta.type())) {
      throw invalidTarget(
          RESOURCE_META_LABEL,
          resourceMeta.logicalName(),
          rawType,
          RelationshipMetaSupport.resourceMetaLocation());
    }
    for (ReadMappingProperty property : mapping.relationshipMetaProperties()) {
      if (invalidReadWriteTarget(property.type())) {
        throw invalidTarget(
            RELATIONSHIP_META_LABEL,
            property.logicalName(),
            rawType,
            RelationshipMetaSupport.relationshipMetaLocation(property.jsonapiName()));
      }
    }
    validateRelationshipLinkageMeta(mapping.relationships(), rawType);
  }

  // A read-only property has no PATCH target. Diagnose it only when supplied.
  void validateDeclaredPatchTargets(ReadResourceMapping mapping, Class<?> rawType) {
    ReadMappingProperty resourceMeta = mapping.resourceMeta();
    if (resourceMeta != null
        && resourceMeta.deserializable()
        && invalidReadWriteTarget(resourceMeta.type())) {
      throw invalidTarget(
          RESOURCE_META_LABEL,
          resourceMeta.logicalName(),
          rawType,
          RelationshipMetaSupport.resourceMetaLocation());
    }
    for (ReadMappingProperty property : mapping.relationshipMetaProperties()) {
      if (property.deserializable() && invalidReadWriteTarget(property.type())) {
        throw invalidTarget(
            RELATIONSHIP_META_LABEL,
            property.logicalName(),
            rawType,
            RelationshipMetaSupport.relationshipMetaLocation(property.jsonapiName()));
      }
    }
    for (ReadMappingProperty property : mapping.relationships()) {
      if (property.deserializable()) {
        validateRelationshipLinkageMeta(property, rawType);
      }
    }
  }

  void validateRelationshipLinkageMeta(
      List<? extends MappingPropertyView> relationships, Class<?> rawType) {
    for (MappingPropertyView property : relationships) {
      validateRelationshipLinkageMeta(property, rawType);
    }
  }

  private void validateRelationshipLinkageMeta(MappingPropertyView property, Class<?> rawType) {
    JavaType linkageType = MappingTypeSupport.linkageJavaType(property.type());
    if (linkageType == null) {
      return;
    }
    MappingLocation location = IdentifierMetaSupport.identifierMetaLocation(property.jsonapiName());
    if (linkageType.containedTypeCount() < 2
        || linkageType.getBindings().isEmpty()
        || MappingTypeSupport.isLinkageType(
            MappingTypeSupport.unwrapOptionalType(
                MappingTypeSupport.linkageTargetType(linkageType)))) {
      throw invalidIdentifierMetaTarget(property.logicalName(), rawType, location);
    }
    JavaType metaType = MappingTypeSupport.linkageMetaType(linkageType);
    if (invalidReadWriteTarget(metaType)) {
      throw invalidIdentifierMetaTarget(property.logicalName(), rawType, location);
    }
  }

  private static JsonApiMappingException invalidIdentifierMetaTarget(
      String logicalName, Class<?> rawType, MappingLocation location) {
    return new JsonApiMappingException(
        MappingDiagnostic.INVALID_IDENTIFIER_META_TARGET,
        rawType,
        location,
        "Relationship '"
            + logicalName
            + "' RelationshipLinkage meta type must be a Bean, Map, or Object (with at most one"
            + " Optional wrapper) on "
            + rawType.getName());
  }

  private static JsonApiMappingException invalidTarget(
      String kind, String logicalName, Class<?> rawType, MappingLocation metaLocation) {
    return new JsonApiMappingException(
        MappingDiagnostic.INVALID_META_TARGET,
        rawType,
        metaLocation,
        kind
            + " property '"
            + logicalName
            + "' must be a Bean, Map, or Object (with at most one Optional wrapper) on "
            + rawType.getName());
  }

  boolean validTypedPatchTarget(JavaType declared) {
    if (!WrapperCustomization.isPatchPresence(declared)) {
      return false;
    }
    JavaType inner = declared.containedType(0);
    JavaType effective = isOptional(inner) ? inner.containedType(0) : inner;
    if (isOptional(effective)) {
      return false;
    }
    return isObjectCompatible(effective);
  }

  private boolean isObjectCompatible(JavaType type) {
    if (type.isPrimitive() || type.isArrayType() || type.isCollectionLikeType()) {
      return false;
    }
    if (type.isMapLikeType()) {
      return true;
    }
    Class<?> raw = type.getRawClass();
    if (raw == Object.class) {
      return true;
    }
    if (raw == Optional.class
        || raw == PatchPresence.class
        || raw == PatchPresence.Present.class
        || raw == PatchPresence.Omitted.class) {
      return false;
    }
    return isObjectShaped(type);
  }

  /**
   * Jackson's deserializer can report a POJO logical type for abstract and polymorphic targets. A
   * custom scalar deserializer does not qualify.
   */
  private boolean isObjectShaped(JavaType type) {
    return beanShapeCache.computeIfAbsent(
        type,
        ignored -> {
          DeserializationContext context = mapper._deserializationContext();
          ValueDeserializer<?> deserializer = context.findRootValueDeserializer(type);
          return deserializer != null && deserializer.logicalType() == LogicalType.POJO;
        });
  }

  private static boolean isOptional(JavaType type) {
    return type.getRawClass() == Optional.class && type.containedTypeCount() == 1;
  }

  private static JavaType unwrapOptional(JavaType type) {
    return isOptional(type) ? type.containedType(0) : type;
  }
}
