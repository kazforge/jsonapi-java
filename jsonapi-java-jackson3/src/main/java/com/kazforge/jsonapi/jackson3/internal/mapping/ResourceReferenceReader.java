package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.mapping.ResourceReference;
import java.util.Objects;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolves typed linkage and converts each ID through the target resource's configured property.
 */
final class ResourceReferenceReader {

  private final MappingDefinitionCache cache;
  private final IdentifierConverter identifiers;
  private final PropertyScopedValueConverter properties;

  ResourceReferenceReader(
      JsonMapper mapper, MappingDefinitionCache cache, IdentifierConverter identifiers) {
    this.cache = cache;
    this.identifiers = identifiers;
    this.properties = new PropertyScopedValueConverter(mapper);
  }

  ReadRelationshipShape.Reference<JavaType> shape(
      boolean toMany, JavaType referenceType, MappingPropertyView property) {
    if (referenceType.hasRawClass(ResourceReference.Materialized.class)) {
      throw RelationshipLinkageSupport.unsupportedRelationshipTarget(
          property, referenceType.getRawClass());
    }
    MappingLocation location = RelationshipMetaSupport.relationshipLocation(property);
    ResourceReferenceType reference = ResourceReferenceType.resolve(referenceType, location);
    ReadResourceMapping target = cache.resolveCreateRead(reference.resource());
    ReadMappingProperty id = target.identifierProperty();
    if (id == null || !id.deserializable()) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET,
          reference.resource().getRawClass(),
          location,
          "The reference target must have a deserializable persistent ID property");
    }
    reference.requireMappedId(id.definition().getPrimaryType(), cache, location);
    SettableBeanProperty idProperty = id.effectivePropertyOrThrow();
    String wireType = target.resourceType();
    return new ReadRelationshipShape.Reference<>(
        toMany,
        wireType,
        reference.resource().getRawClass(),
        (identifier, index, wrapped) ->
            bind(reference, wireType, idProperty, location, identifier, index, wrapped));
  }

  private Object bind(
      ResourceReferenceType reference,
      String wireType,
      SettableBeanProperty id,
      MappingLocation data,
      ResourceIdentifier identifier,
      int index,
      boolean wrapped) {
    MappingLocation occurrence = index < 0 ? data : data.append(Integer.toString(index));
    Class<?> target = reference.resource().getRawClass();
    if (!wireType.equals(identifier.type())) {
      throw new JsonApiMappingException(
          MappingDiagnostic.RESOURCE_TYPE_MISMATCH,
          target,
          occurrence.append("type"),
          "Expected reference type '" + wireType + "', got '" + identifier.type() + "'");
    }
    if (identifier.lid() != null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_REFERENCE_LOCAL_ID,
          target,
          occurrence.append("lid"),
          "Typed resource references support persistent IDs only");
    }
    if (identifier.meta() != null && !wrapped) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_REFERENCE_IDENTIFIER_META,
          target,
          occurrence.append("meta"),
          "Use RelationshipLinkage to bind identifier meta on a typed resource reference");
    }
    try {
      Object parsed =
          Objects.requireNonNull(
              identifiers.parse(Objects.requireNonNull(identifier.id())), "parsed ID");
      Object converted = properties.convert(id, parsed);
      Object typedId = reference.id().getRawClass().cast(Objects.requireNonNull(converted, "ID"));
      Objects.requireNonNull(DomainResourceWriter.unwrapOptional(typedId), "persistent ID");
      return new ResourceReferenceModule.BoundReference(new ResourceReference.ById<>(typedId));
    } catch (RuntimeException e) {
      throw BasicResourceReader.identifierConversionFailure(target, occurrence.append("id"), e);
    }
  }
}
