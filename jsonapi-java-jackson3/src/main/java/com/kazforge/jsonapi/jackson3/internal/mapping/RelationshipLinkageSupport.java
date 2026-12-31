package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolves read targets and converts mapped linkage and identifier meta with configured Jackson
 * settings.
 */
final class RelationshipLinkageSupport {

  private RelationshipLinkageSupport() {}

  /** Command PATCH uses registered mappers without built-in typed reference binding. */
  static ReadRelationshipShape readRelationshipShape(
      JavaType propertyType,
      MappingPropertyView property,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers,
      @Nullable ResourceReferenceReader references) {
    JavaType linkageType = MappingTypeSupport.linkageJavaType(propertyType);
    JavaType referenceType =
        references == null ? null : MappingTypeSupport.referenceOccurrenceType(propertyType);
    JavaType containerType =
        linkageType == null && referenceType == null
            ? propertyType
            : MappingTypeSupport.unwrapTransportWrappers(propertyType);
    boolean toMany = MappingTypeSupport.isToManyType(containerType);
    boolean targetToMany = linkageType == null && toMany;
    ReadRelationshipShape target;
    if (references != null && referenceType != null) {
      target = references.shape(targetToMany, referenceType, property);
    } else {
      target = resolveTarget(propertyType, property, linkageType, targetToMany, linkageMappers);
    }
    return linkageType == null
        ? target
        : new ReadRelationshipShape.Wrapped(
            toMany, MappingTypeSupport.linkageMetaType(linkageType), target);
  }

  private static ReadRelationshipShape resolveTarget(
      JavaType propertyType,
      MappingPropertyView property,
      @Nullable JavaType linkageType,
      boolean toMany,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    JavaType target;
    Class<?> targetClass;
    if (linkageType != null) {
      target = MappingTypeSupport.linkageTargetType(linkageType);
      targetClass = target.getRawClass();
    } else {
      target = toMany ? propertyType : MappingTypeSupport.unwrapOptionalType(propertyType);
      targetClass = resolveTargetClass(propertyType, property);
    }
    if (targetClass == ResourceIdentifier.class) {
      return new ReadRelationshipShape.Direct(toMany);
    }
    RelationshipLinkageMapper mapper = linkageMappers.get(targetClass);
    if (mapper == null) {
      throw unsupportedRelationshipTarget(property, targetClass);
    }
    return new ReadRelationshipShape.Mapped(toMany, target, mapper);
  }

  private static Class<?> resolveTargetClass(JavaType propertyType, MappingPropertyView property) {
    if (MappingTypeSupport.isToManyType(MappingTypeSupport.unwrapTransportWrappers(propertyType))) {
      JavaType contentType = MappingTypeSupport.resolveContentType(propertyType);
      if (contentType == null) {
        throw new JsonApiMappingException(
            MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET,
            property.type().getRawClass(),
            RelationshipMetaSupport.relationshipLocation(property),
            "Cannot resolve collection content type for relationship '"
                + property.logicalName()
                + "'");
      }
      return contentType.getRawClass();
    }
    return MappingTypeSupport.unwrapOptionalType(propertyType).getRawClass();
  }

  static @Nullable Object mapLinkage(
      ReadRelationshipShape.Mapped mapped, RelationshipData data, ReadMappingProperty property) {
    try {
      return mapped.mapper().map(data, mapped.target());
    } catch (RuntimeException e) {
      throw new JsonApiMappingException(
          MappingDiagnostic.LINKAGE_MAPPING_FAILED,
          property.type().getRawClass(),
          RelationshipMetaSupport.relationshipLocation(property),
          "Relationship linkage mapper failed for relationship '" + property.logicalName() + "'",
          e);
    }
  }

  static @Nullable Object convertIdentifierMeta(
      Meta meta, JavaType metaType, JsonMapper mapper, ReadMappingProperty property, int index) {
    try {
      return mapper.convertValue(meta.members(), metaType);
    } catch (RuntimeException e) {
      MappingLocation location =
          index < 0
              ? IdentifierMetaSupport.identifierMetaLocation(property.jsonapiName())
              : IdentifierMetaSupport.identifierMetaLocation(property.jsonapiName(), index);
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_META_TARGET,
          property.type().getRawClass(),
          location,
          "Failed to convert identifier meta for relationship '" + property.logicalName() + "'",
          e);
    }
  }

  static JsonApiMappingException unsupportedRelationshipTarget(
      MappingPropertyView property, Class<?> targetClass) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET,
        property.type().getRawClass(),
        RelationshipMetaSupport.relationshipLocation(property),
        "Relationship '"
            + property.logicalName()
            + "' targets unsupported type "
            + targetClass.getName());
  }
}
