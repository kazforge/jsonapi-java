package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Linkage;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.mapping.ResourceDecoratorRegistry;
import com.kazforge.jsonapi.mapping.ResourceReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

public final class DomainResourceWriter {

  private static final String RESOURCE = "resource";
  private static final String DECLARED_TYPE = "declaredType";
  private static final String REPRESENTATION = "representation";

  private final IdentifierConverter identifierConverter;
  private final MappingDefinitionCache cache;
  private final WholeMetaTarget wholeMetaTarget;
  private final PropertyScopedValueConverter propertyScoped;
  private final ResourceDecoratorRegistry decoratorRegistry;
  private final BasicResourceWriter basicWriter;

  public DomainResourceWriter(
      JsonMapper mapper,
      IdentifierConverter identifierConverter,
      MappingDefinitionCache cache,
      ResourceDecoratorRegistry decoratorRegistry) {
    this.identifierConverter = Objects.requireNonNull(identifierConverter, "identifierConverter");
    this.cache = Objects.requireNonNull(cache, "cache");
    this.decoratorRegistry = Objects.requireNonNull(decoratorRegistry, "decoratorRegistry");
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    this.propertyScoped = new PropertyScopedValueConverter(mapper);
    this.basicWriter = new BasicResourceWriter(this);
  }

  public JavaType inferredType(Object resource) {
    Objects.requireNonNull(resource, RESOURCE);
    return cache.constructType(resource.getClass());
  }

  public JavaType effectiveType(Object resource, JavaType declaredType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    if (declaredType.getRawClass() == resource.getClass()) {
      return declaredType;
    }
    return cache.specializeType(declaredType, resource.getClass());
  }

  public ResourceObject toResource(Object resource, JavaType declaredType) {
    return writeResource(resource, mappingFor(resource, declaredType), null, false);
  }

  public ResourceObject toResource(
      Object resource, JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(representation, REPRESENTATION);
    return toResource(resource, mappingFor(resource, declaredType), representation);
  }

  ResourceObject toResource(
      Object resource, ResourceMapping mapping, EffectiveRepresentation representation) {
    return writeResource(resource, mapping, representation, false);
  }

  /** Only the primary resource of a create request can omit both identity values. */
  public ResourceObject toCreateResource(
      Object resource, JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(representation, REPRESENTATION);
    return writeResource(resource, mappingFor(resource, declaredType), representation, true);
  }

  /**
   * Validates the declared mapping and fieldset without reading properties or invoking decorators.
   */
  public void validateDeclaredResource(
      JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    Objects.requireNonNull(representation, REPRESENTATION);
    BasicResourceWriter.validatedFields(
        mappingFor(declaredType), declaredType.getRawClass(), representation);
  }

  private ResourceObject writeResource(
      Object resource,
      ResourceMapping mapping,
      @Nullable EffectiveRepresentation representation,
      boolean allowAbsentIdentity) {
    List<String> fields =
        representation == null
            ? null
            : BasicResourceWriter.validatedFields(mapping, resource.getClass(), representation);
    wholeMetaTarget.validateReadWriteTargets(mapping, resource.getClass());
    Set<String> allowedFields = fields == null ? null : Set.copyOf(fields);
    ResourceObject base =
        basicWriter.writeBasic(resource, mapping, allowedFields, allowAbsentIdentity);
    if (decoratorRegistry.isEmpty()) {
      return base;
    }
    JavaType effective = effectiveType(resource, mapping.domainType());
    return ResourceDecorationWriter.decorate(
        base, resource, effective.getRawClass(), mapping, allowedFields, decoratorRegistry);
  }

  ResourceIdentifier extractIdentifier(Object resource, ResourceMapping mapping) {
    return basicWriter.identifier(resource, mapping);
  }

  boolean hasIdentity(Object resource, ResourceMapping mapping) {
    return basicWriter.hasIdentity(resource, mapping);
  }

  private ResourceMapping mappingFor(Object resource, JavaType declaredType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    if (!declaredType.getRawClass().isInstance(resource)) {
      throw new IllegalArgumentException(
          "Resource of type "
              + resource.getClass().getName()
              + " is not assignable to declared type "
              + declaredType.toCanonical());
    }
    return mappingFor(declaredType);
  }

  /** Resolves the cached mapping definition for a complete declared type. */
  ResourceMapping mappingFor(JavaType declaredType) {
    MappingDefinitionCache.ValidatedMapping validated = cache.resolveValidated(declaredType);
    Optional<MappingProperty> unresolvedProperty = validated.unresolvedProperty();
    if (unresolvedProperty.isPresent()) {
      MappingProperty unresolved = unresolvedProperty.orElseThrow();
      throw new JsonApiMappingException(
          MappingDiagnostic.UNRESOLVED_GENERIC_TYPE,
          declaredType.getRawClass(),
          ResolvedTypeSupport.location(unresolved),
          ResolvedTypeSupport.message(unresolved, declaredType));
    }
    return validated.mapping();
  }

  static @Nullable Object unwrapOptional(@Nullable Object value) {
    if (value instanceof Optional<?> optional) {
      return optional.orElse(null);
    }
    return value;
  }

  /** A collection of domain values requires a declared resource element type. */
  JavaType resolveToManyDeclaredTarget(
      @Nullable JavaType declaredTarget, MappingLocation location) {
    if (declaredTarget == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE,
          null,
          location,
          "Cannot resolve collection content type");
    }
    if (cache.findResourceTypeName(declaredTarget) == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE,
          declaredTarget.getRawClass(),
          location,
          "Collection element type " + declaredTarget.toCanonical() + " lacks @JsonApiResource");
    }
    return declaredTarget;
  }

  JavaType resolveToOneTarget(Object target, @Nullable JavaType declaredTarget) {
    JavaType declared = Objects.requireNonNull(declaredTarget, "declaredTarget");
    if (declared.getRawClass() == Object.class
        || (declared.getRawClass() == Optional.class && declared.containedTypeCount() == 0)) {
      return inferredType(target);
    }
    return effectiveType(target, declared);
  }

  ResourceIdentifier referenceIdentifier(
      Object value, JavaType declaredReference, MappingLocation location) {
    ResourceReferenceType reference = ResourceReferenceType.resolve(declaredReference, location);
    ResourceMapping declared = referenceMapping(reference, location);
    if (!declaredReference.getRawClass().isInstance(value)
        || !(value instanceof ResourceReference<?, ?> resourceReference)) {
      throw invalidReferenceValue(value, location, "Expected a typed resource reference");
    }
    return switch (resourceReference) {
      case ResourceReference.ById<?, ?>(Object id) ->
          referenceById(reference, declared.resourceType(), id, location);
      case ResourceReference.Materialized<?, ?>(Object resource) -> {
        if (!reference.resource().getRawClass().isInstance(resource)) {
          throw invalidReferenceValue(
              resource, location, "Resource does not match the declared reference type");
        }
        ResourceMapping effective =
            materializedReferenceMapping(
                effectiveType(resource, reference.resource()), reference, declared, location);
        yield materializedReferenceIdentifier(resource, effective, location);
      }
    };
  }

  private ResourceIdentifier referenceById(
      ResourceReferenceType reference, String wireType, Object id, MappingLocation location) {
    if (!reference.id().getRawClass().isInstance(id)) {
      throw invalidReferenceValue(
          id, location.append("id"), "ID does not match the declared reference type");
    }
    Object idValue = unwrapOptional(id);
    String converted = idValue == null ? null : convertIdentifier(idValue);
    if (converted == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.MISSING_IDENTIFIER,
          id.getClass(),
          location.append("id"),
          "Identifier converter returned null for the reference ID");
    }
    return ResourceIdentifier.of(wireType, converted);
  }

  ResourceMapping referenceMapping(ResourceReferenceType reference, MappingLocation location) {
    ResourceMapping mapping = mappingFor(reference.resource());
    validateReferenceId(reference, mapping, location);
    return mapping;
  }

  ResourceMapping materializedReferenceMapping(
      JavaType effective,
      ResourceReferenceType reference,
      ResourceMapping declared,
      MappingLocation location) {
    if (effective.equals(declared.domainType())) {
      return declared;
    }
    ResourceMapping mapping = mappingFor(effective);
    validateReferenceId(reference, mapping, location);
    if (!declared.resourceType().equals(mapping.resourceType())) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
          effective.getRawClass(),
          location,
          "Resource does not match the declared reference wire type");
    }
    return mapping;
  }

  private void validateReferenceId(
      ResourceReferenceType reference, ResourceMapping mapping, MappingLocation location) {
    MappingProperty id = mapping.identifierProperty();
    reference.requireMappedId(id == null ? null : id.type(), cache, location);
  }

  ResourceIdentifier materializedReferenceIdentifier(
      Object resource, ResourceMapping mapping, MappingLocation location) {
    ResourceIdentifier identifier = basicWriter.identifier(resource, mapping);
    if (identifier.lid() != null || identifier.id() == null) {
      throw invalidReferenceValue(
          resource,
          location.append("lid"),
          "Typed resource references support persistent IDs only");
    }
    return identifier;
  }

  private static JsonApiMappingException invalidReferenceValue(
      Object value, MappingLocation location, String message) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE, value.getClass(), location, message);
  }

  MemberConversion convertMember(
      Object resource,
      ResourceMapping mapping,
      MappingProperty property,
      @Nullable Object rawValue,
      @Nullable Object unwrappedValue) {
    return propertyScoped.serialize(
        mapping.domainType(), property.externalName(), resource, rawValue, unwrappedValue);
  }

  MemberConversion convertIdentifierMeta(JavaType declaredMetaType, Object metaValue) {
    return propertyScoped.serializeDeclared(declaredMetaType, metaValue);
  }

  static @Nullable Object readValue(Object resource, MappingProperty property) {
    try {
      return property.accessor().getValue(resource);
    } catch (JsonApiMappingException e) {
      throw e;
    } catch (Exception e) {
      throw new JsonApiMappingException(
          diagnosticFor(property.role()),
          resource.getClass(),
          ResolvedTypeSupport.location(property),
          "Failed to read property '"
              + property.logicalName()
              + "' ("
              + property.role().name().toLowerCase()
              + ")",
          e);
    }
  }

  private static MappingDiagnostic diagnosticFor(PropertyRole role) {
    return switch (role) {
      case ID, LOCAL_ID -> MappingDiagnostic.MISSING_IDENTIFIER;
      case ATTRIBUTE -> MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE;
      case RELATIONSHIP -> MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE;
      case RESOURCE_META, RELATIONSHIP_META -> MappingDiagnostic.INVALID_META_TARGET;
    };
  }

  MemberConversion convertAttribute(
      Object domain, ResourceMapping mapping, MappingProperty property) {
    Object rawValue = readValue(domain, property);
    if (rawValue instanceof Optional<?> optional && optional.isEmpty()) {
      return MemberConversion.omitted();
    }
    try {
      return convertMember(domain, mapping, property, rawValue, unwrapOptional(rawValue));
    } catch (RuntimeException e) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE,
          domain.getClass(),
          ResolvedTypeSupport.location(property),
          "Failed to serialize attribute '" + property.logicalName() + "'",
          e);
    }
  }

  @Nullable String convertIdentifier(Object value) {
    return identifierConverter.convert(value);
  }

  /** Describes the declared mapping before field selection, decoration or inclusion. */
  public Optional<ResourceDescription> describe(JavaType type) {
    var mapping = mappingFor(type);
    var identifier = mapping.identifierProperty();
    if (identifier == null
        || mapping.localIdProperty() != null
        || mapping.resourceMeta() != null
        || !mapping.relationshipMetaProperties().isEmpty()) {
      return Optional.empty();
    }
    var attributes =
        mapping.attributes().stream()
            .map(attribute ->
                new ResourceDescription.Attribute(
                    attribute.jsonapiName(),
                    attribute.logicalName(),
                    attribute.type().getRawClass(),
                    ResourceDescription.Omission.UNSPECIFIED,
                    ResourceDescription.ExplicitNull.UNKNOWN))
            .toList();
    var relationships = new ArrayList<Linkage>();
    for (var relationship : mapping.relationships()) {
      var linkage = describeRelationship(relationship);
      if (linkage == null) {
        return Optional.empty();
      }
      relationships.add(linkage);
    }
    return Optional.of(
        new ResourceDescription(
            ResourceDescription.Use.RESOURCE_WRITE,
            mapping.resourceType(),
            attributes,
            relationships,
            new ResourceDescription.Identifier(
                identifier.logicalName(), identifier.type().getRawClass())));
  }

  private @Nullable Linkage describeRelationship(MappingProperty relationship) {
    var shape = MappingTypeSupport.relationshipShape(relationship.type());
    ResourceMapping target =
        switch (shape) {
          case RelationshipShape.Reference reference -> {
            var location = RelationshipMetaSupport.relationshipLocation(relationship);
            var resolved = ResourceReferenceType.resolve(reference.declaredReference(), location);
            yield referenceMapping(resolved, location);
          }
          case RelationshipShape.Ordinary ordinary -> {
            JavaType type = ordinary.declaredTarget();
            if (type == null || !type.isConcrete() || cache.findResourceTypeName(type) == null) {
              yield null;
            }
            var mapping = mappingFor(type);
            yield mapping.localIdProperty() == null ? mapping : null;
          }
          case RelationshipShape.Wrapped ignored -> null;
        };
    if (target == null) {
      return null;
    }
    var targetClass = target.domainType().getRawClass();
    return new Linkage(
        relationship.jsonapiName(),
        target.resourceType(),
        shape.toMany(),
        targetClass,
        targetClass);
  }
}
