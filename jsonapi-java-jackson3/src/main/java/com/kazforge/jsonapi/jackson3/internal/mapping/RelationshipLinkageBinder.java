package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/** Binds supplied relationship data for flat reads, command PATCH and typed PATCH. */
final class RelationshipLinkageBinder {

  private final JsonMapper mapper;
  private final Map<Class<?>, RelationshipLinkageMapper> linkageMappers;
  private final @Nullable ResourceReferenceReader references;

  RelationshipLinkageBinder(
      JsonMapper mapper,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers,
      @Nullable ResourceReferenceReader references) {
    this.mapper = mapper;
    this.linkageMappers = linkageMappers;
    this.references = references;
  }

  /**
   * Target resolution comes before the cardinality check, even for empty linkage. For valid null
   * to-one linkage or an empty to-many array, no linkage mapper runs and no identifier meta is
   * converted. Typed PATCH resolves the type inside the presence wrapper and reports errors against
   * the declared property.
   */
  @Nullable Object bind(ReadMappingProperty property, JavaType linkageType, RelationshipData data) {
    ReadRelationshipShape shape =
        RelationshipLinkageSupport.readRelationshipShape(
            linkageType, property, linkageMappers, references);
    boolean empty = validateCardinality(property, data, shape.toMany());
    if (empty) {
      return shape.toMany() ? List.of() : null;
    }
    if (shape instanceof ReadRelationshipShape.Mapped mapped) {
      return RelationshipLinkageSupport.mapLinkage(mapped, data, property);
    }
    if (data instanceof RelationshipData.SingleLinkage single) {
      return bindOccurrence(property, shape, single, single.identifier(), -1);
    }
    List<ResourceIdentifier> identifiers =
        ((RelationshipData.IdentifierCollectionLinkage) data).identifiers();
    List<Object> values = new ArrayList<>(identifiers.size());
    for (int index = 0; index < identifiers.size(); index++) {
      Object value = bindOccurrence(property, shape, data, identifiers.get(index), index);
      if (value == null) {
        throw linkageMappingFailed(property, index);
      }
      values.add(value);
    }
    return values;
  }

  private @Nullable Object bindOccurrence(
      ReadMappingProperty property,
      ReadRelationshipShape shape,
      RelationshipData data,
      ResourceIdentifier identifier,
      int index) {
    if (!(shape instanceof ReadRelationshipShape.Wrapped wrapped)) {
      return bindIdentifier(shape, identifier, index, false);
    }
    Object target;
    if (wrapped.targetShape() instanceof ReadRelationshipShape.Mapped mapped) {
      RelationshipData single = index < 0 ? data : new RelationshipData.SingleLinkage(identifier);
      target = RelationshipLinkageSupport.mapLinkage(mapped, single, property);
    } else {
      target = bindIdentifier(wrapped.targetShape(), identifier, index, true);
    }
    if (target == null) {
      return null;
    }
    Meta meta = identifier.meta();
    Object converted =
        meta == null
            ? null
            : RelationshipLinkageSupport.convertIdentifierMeta(
                meta, wrapped.meta(), mapper, property, index);
    return new RelationshipLinkage<>(target, converted);
  }

  private static Object bindIdentifier(
      ReadRelationshipShape shape, ResourceIdentifier identifier, int index, boolean wrapped) {
    if (shape instanceof ReadRelationshipShape.Reference reference) {
      return reference.binding().bind(identifier, index, wrapped);
    }
    return IdentifierMetaSupport.copyLinkageIdentifier(identifier);
  }

  /** Returns whether the linkage is empty after rejecting cardinality mismatches. */
  private static boolean validateCardinality(
      ReadMappingProperty property, RelationshipData data, boolean toMany) {
    return switch (data) {
      case RelationshipData.NullLinkage ignored -> {
        if (toMany) {
          throw cardinalityMismatch(property, "null linkage on to-many relationship");
        }
        yield true;
      }
      case RelationshipData.SingleLinkage ignored -> {
        if (toMany) {
          throw cardinalityMismatch(property, "single linkage on to-many relationship");
        }
        yield false;
      }
      case RelationshipData.IdentifierCollectionLinkage(List<ResourceIdentifier> identifiers) -> {
        boolean empty = identifiers.isEmpty();
        if (!toMany) {
          throw cardinalityMismatch(
              property,
              empty
                  ? "empty collection linkage on to-one relationship"
                  : "collection linkage on to-one relationship");
        }
        yield empty;
      }
    };
  }

  private static JsonApiMappingException cardinalityMismatch(
      ReadMappingProperty property, String detail) {
    return new JsonApiMappingException(
        MappingDiagnostic.RELATIONSHIP_CARDINALITY_MISMATCH,
        property.type().getRawClass(),
        RelationshipMetaSupport.relationshipLocation(property),
        "Cardinality mismatch for relationship '" + property.logicalName() + "': " + detail);
  }

  private static JsonApiMappingException linkageMappingFailed(
      ReadMappingProperty property, int index) {
    return new JsonApiMappingException(
        MappingDiagnostic.LINKAGE_MAPPING_FAILED,
        property.type().getRawClass(),
        RelationshipMetaSupport.relationshipLocation(property).append(Integer.toString(index)),
        "Relationship linkage mapper returned null for relationship '"
            + property.logicalName()
            + "'");
  }
}
