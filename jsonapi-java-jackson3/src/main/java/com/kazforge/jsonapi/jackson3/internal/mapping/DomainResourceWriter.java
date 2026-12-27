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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

public final class DomainResourceWriter implements WriteResourceBackend<JavaType, MappingProperty> {

  private static final String RESOURCE = "resource";
  private static final String DECLARED_TYPE = "declaredType";
  private static final String REPRESENTATION = "representation";

  private final IdentifierConverter identifierConverter;
  private final MappingDefinitionCache cache;
  private final WholeMetaTarget wholeMetaTarget;
  private final PropertyScopedValueConverter propertyScoped;
  private final ResourceDecoratorRegistry decoratorRegistry;
  private final BasicResourceWriter<JavaType, MappingProperty> basicWriter;
  private final Map<JavaType, WriteResourceDefinition<MappingProperty>> definitions =
      new ConcurrentHashMap<>();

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
    this.basicWriter = new BasicResourceWriter<>(this);
  }

  public JavaType inferredType(Object resource) {
    Objects.requireNonNull(resource, RESOURCE);
    return cache.constructType(resource.getClass());
  }

  @Override
  public JavaType effectiveType(Object resource, JavaType declaredType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    if (declaredType.getRawClass() == resource.getClass()) {
      return declaredType;
    }
    return cache.specializeType(declaredType, resource.getClass());
  }

  public ResourceObject toResource(Object resource, JavaType declaredType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    requireAssignable(resource, declaredType);
    ResourceMapping mapping = mappingFor(declaredType);
    validateMetaTargets(mapping, resource.getClass());
    ResourceObject base = basicWriter.writeBasic(resource, declaredType, null, false);
    return decorateResource(resource, declaredType, base, null);
  }

  /**
   * Selective emission using fieldsets and {@link com.kazforge.jsonapi.representation.FieldPolicy}
   * from {@code representation}. Validates a present fieldset entry for the resource's mapped type
   * before any selective attribute or relationship reads.
   */
  public ResourceObject toResource(
      Object resource, JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    Objects.requireNonNull(representation, REPRESENTATION);
    requireAssignable(resource, declaredType);
    ResourceMapping mapping = mappingFor(declaredType);
    List<String> fields = representation.fieldsFor(mapping.resourceType());
    if (fields != null) {
      basicWriter.validateFieldset(
          resource, declaredType, fields, representation.policy().fieldPolicy());
    }
    return toResourceSelective(resource, declaredType, mapping, fields);
  }

  /**
   * Validates a declared write definition and its fieldset without an instance. Resolving the
   * declared mapping rejects unknown or non-resource types; no property is read and no decorator is
   * invoked.
   */
  public void validateDeclaredResource(
      JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    Objects.requireNonNull(representation, REPRESENTATION);
    ResourceMapping mapping = mappingFor(declaredType);
    List<String> fields = representation.fieldsFor(mapping.resourceType());
    if (fields != null) {
      basicWriter.validateFieldset(
          declaredType, declaredType.getRawClass(), fields, representation.policy().fieldPolicy());
    }
  }

  /**
   * Selective create-request emission mirroring {@link #toResourceSelective} except for primary
   * identity: when both identity roles yield nothing, the resource maps with absent {@code id} and
   * {@code lid} instead of failing, leaving that leniency to core {@code CREATE_REQUEST}
   * validation. Related linkage extraction and included resources stay strict.
   */
  public ResourceObject toCreateResource(
      Object resource, JavaType declaredType, EffectiveRepresentation representation) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    Objects.requireNonNull(representation, REPRESENTATION);
    requireAssignable(resource, declaredType);
    ResourceMapping mapping = mappingFor(declaredType);
    List<String> fields = representation.fieldsFor(mapping.resourceType());
    if (fields != null) {
      basicWriter.validateFieldset(
          resource, declaredType, fields, representation.policy().fieldPolicy());
    }
    return toResourceSelective(resource, declaredType, mapping, fields, true);
  }

  private ResourceObject toResourceSelective(
      Object resource,
      JavaType declaredType,
      ResourceMapping mapping,
      @Nullable List<String> fields) {
    return toResourceSelective(resource, declaredType, mapping, fields, false);
  }

  private ResourceObject toResourceSelective(
      Object resource,
      JavaType declaredType,
      ResourceMapping mapping,
      @Nullable List<String> fields,
      boolean allowAbsentIdentity) {
    validateMetaTargets(mapping, resource.getClass());
    Set<String> allowedFields = fields == null ? null : Set.copyOf(fields);
    ResourceObject base =
        basicWriter.writeBasic(resource, declaredType, allowedFields, allowAbsentIdentity);
    return decorateResource(resource, declaredType, base, allowedFields);
  }

  /**
   * Applies additive link decoration after the basic write. An empty registry returns the base
   * resource before any effective-type resolution; with a non-empty registry the effective runtime
   * type is resolved before the shared writer's exact-class lookup.
   */
  private ResourceObject decorateResource(
      Object domain,
      JavaType declaredType,
      ResourceObject base,
      @Nullable Set<String> allowedFields) {
    if (decoratorRegistry.isEmpty()) {
      return base;
    }
    JavaType effectiveType = effectiveType(domain, declaredType);
    return ResourceDecorationWriter.decorate(
        base,
        domain,
        effectiveType.getRawClass(),
        definition(declaredType),
        allowedFields,
        decoratorRegistry);
  }

  /**
   * Whole-meta declared-target validation for the write mapping role: Bean / Map / Object with at
   * most one {@link Optional} wrapper. Validation lives at the consuming entry point, not the
   * kind-agnostic resolver.
   */
  private void validateMetaTargets(ResourceMapping mapping, Class<?> rawType) {
    wholeMetaTarget.validateReadWriteTargets(mapping, rawType);
  }

  /**
   * Extracts the JSON:API identity of one mapped domain object through the shared strict identity
   * rule.
   */
  public ResourceIdentifier extractIdentifier(Object resource, JavaType declaredType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(declaredType, DECLARED_TYPE);
    requireAssignable(resource, declaredType);
    return basicWriter.identifier(resource, declaredType);
  }

  /** Reads the mapped id role for inclusion identity checks; not linkage construction. */
  @Nullable String extractId(Object resource, JavaType declaredType) {
    return basicWriter.extractId(resource, declaredType);
  }

  /** Reads the mapped local-id role for inclusion identity checks; not linkage construction. */
  @Nullable String extractLocalId(Object resource, JavaType declaredType) {
    return basicWriter.extractLocalId(resource, declaredType);
  }

  /** Returns whether the domain object currently carries either an id or local-id value. */
  boolean hasIdentity(Object resource, JavaType declaredType) {
    return extractId(resource, declaredType) != null
        || extractLocalId(resource, declaredType) != null;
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

  /** Reads a relationship property for inclusion traversal (not linkage construction). */
  @Nullable Object readRelationshipValue(Object resource, MappingProperty property) {
    return readValue(resource, property, PropertyRole.RELATIONSHIP);
  }

  private static void requireAssignable(Object resource, JavaType declaredType) {
    if (!declaredType.getRawClass().isInstance(resource)) {
      throw new IllegalArgumentException(
          "Resource of type "
              + resource.getClass().getName()
              + " is not assignable to declared type "
              + declaredType.toCanonical());
    }
  }

  static @Nullable Object unwrapOptional(@Nullable Object value) {
    if (value instanceof Optional<?> optional) {
      return optional.orElse(null);
    }
    return value;
  }

  /**
   * Resolves the declared element-type token for one ordinary to-many branch: the declared element
   * type must carry resource metadata as the configured mapper sees it (including class-level
   * mix-ins), and an unresolvable content type keeps the stable collection diagnostic. The shared
   * relationship writer consults this only from that lazy branch.
   */
  private JavaType resolveToManyDeclaredTarget(
      @Nullable JavaType declaredTarget, MappingLocation location) {
    if (declaredTarget == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE,
          null,
          location,
          "Cannot resolve collection content type");
    }
    checkDeclaredTargetHasResourceMetadata(declaredTarget, location);
    return declaredTarget;
  }

  /**
   * Resolves the declared target token for one ordinary to-one branch: untyped declared targets
   * fall back to the runtime type, otherwise the target specializes through configured Jackson.
   */
  private JavaType resolveToOneTarget(@Nullable Object target, @Nullable JavaType declaredTarget) {
    JavaType declared = Objects.requireNonNull(declaredTarget, "declaredTarget");
    if (declared.getRawClass() == Object.class
        || (declared.getRawClass() == Optional.class && declared.containedTypeCount() == 0)) {
      return inferredType(Objects.requireNonNull(target));
    }
    return effectiveType(Objects.requireNonNull(target), declared);
  }

  @Override
  public RelationshipShape<JavaType> relationshipShape(WriteProperty<MappingProperty> property) {
    return MappingTypeSupport.relationshipShape(property.token().accessor().getType());
  }

  @Override
  public ResourceIdentifier referenceIdentifier(
      Object value, JavaType declaredReference, MappingLocation location) {
    ResourceReferenceType reference = ResourceReferenceType.resolve(declaredReference, location);
    String wireType = referenceWireType(reference, location);
    if (!declaredReference.getRawClass().isInstance(value)
        || !(value instanceof ResourceReference<?, ?> resourceReference)) {
      throw invalidReferenceValue(value, location, "Expected a typed resource reference");
    }
    return switch (resourceReference) {
      case ResourceReference.ById<?, ?>(Object id) ->
          referenceById(reference, wireType, id, location);
      case ResourceReference.Materialized<?, ?>(Object resource) -> {
        if (!reference.resource().getRawClass().isInstance(resource)) {
          throw invalidReferenceValue(
              resource, location, "Resource does not match the declared reference type");
        }
        yield materializedReferenceIdentifier(
            resource, effectiveType(resource, reference.resource()), reference, wireType, location);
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

  String referenceWireType(ResourceReferenceType reference, MappingLocation location) {
    return referenceWireType(reference, reference.resource(), location);
  }

  private String referenceWireType(
      ResourceReferenceType reference, JavaType type, MappingLocation location) {
    ResourceMapping mapping = mappingFor(type);
    MappingProperty id = mapping.identifierProperty();
    reference.requireMappedId(id == null ? null : id.type(), cache, location);
    return mapping.resourceType();
  }

  ResourceIdentifier materializedReferenceIdentifier(
      Object resource,
      JavaType effective,
      ResourceReferenceType reference,
      String wireType,
      MappingLocation location) {
    if (!wireType.equals(referenceWireType(reference, effective, location))) {
      throw invalidReferenceValue(
          resource, location, "Resource does not match the declared reference wire type");
    }
    ResourceIdentifier identifier = extractIdentifier(resource, effective);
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

  @Override
  public JavaType resolveRelationshipTarget(
      @Nullable Object target,
      @Nullable JavaType declaredTarget,
      boolean relationshipToMany,
      MappingLocation relationshipLocation) {
    if (relationshipToMany) {
      return resolveToManyDeclaredTarget(declaredTarget, relationshipLocation);
    }
    return resolveToOneTarget(target, declaredTarget);
  }

  @Override
  public MemberConversion convertWholeMeta(
      Object resource,
      JavaType declaredType,
      WriteProperty<MappingProperty> property,
      @Nullable Object rawValue,
      @Nullable Object unwrappedValue) {
    MappingProperty nativeProperty = property.token();
    PropertyScopedValueConverter.SerializationResult serialized =
        propertyScoped.serialize(
            mappingFor(declaredType).domainType(),
            nativeProperty.definition().getFullName().getSimpleName(),
            resource,
            rawValue,
            unwrappedValue);
    return serialized.emitted()
        ? MemberConversion.emitted(serialized.value())
        : MemberConversion.omitted();
  }

  @Override
  public MemberConversion convertIdentifierMeta(
      JavaType declaredMetaToken, @Nullable Object metaValue) {
    PropertyScopedValueConverter.SerializationResult serialized =
        propertyScoped.serializeDeclared(declaredMetaToken, Objects.requireNonNull(metaValue));
    return serialized.emitted()
        ? MemberConversion.emitted(serialized.value())
        : MemberConversion.omitted();
  }

  private static @Nullable Object readValue(
      Object resource, MappingProperty property, PropertyRole role) {
    try {
      return property.accessor().getValue(resource);
    } catch (JsonApiMappingException e) {
      throw e;
    } catch (Exception e) {
      throw new JsonApiMappingException(
          diagnosticFor(role),
          resource.getClass(),
          memberLocation(property, role),
          "Failed to read property '"
              + property.logicalName()
              + "' ("
              + role.name().toLowerCase()
              + ")",
          e);
    }
  }

  /**
   * Resource-relative wire location of one mapped member, per the mapping-location contract: the
   * JSON:API member name is escaped as pointer segments, never the Jackson logical name.
   */
  private static MappingLocation memberLocation(MappingProperty property, PropertyRole role) {
    return switch (role) {
      case ID -> MappingLocation.of("id");
      case LOCAL_ID -> MappingLocation.of("lid");
      case ATTRIBUTE -> MappingLocation.of("attributes", property.jsonapiName());
      case RELATIONSHIP -> MappingLocation.of("relationships", property.jsonapiName(), "data");
      case RESOURCE_META -> RelationshipMetaSupport.resourceMetaLocation();
      case RELATIONSHIP_META ->
          RelationshipMetaSupport.relationshipMetaLocation(property.jsonapiName());
    };
  }

  private static MappingDiagnostic diagnosticFor(PropertyRole role) {
    return switch (role) {
      case ID, LOCAL_ID -> MappingDiagnostic.MISSING_IDENTIFIER;
      case ATTRIBUTE -> MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE;
      case RELATIONSHIP -> MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE;
      case RESOURCE_META, RELATIONSHIP_META -> MappingDiagnostic.INVALID_META_TARGET;
    };
  }

  @Override
  public MemberConversion convertAttribute(
      Object domain, JavaType declaredType, WriteProperty<MappingProperty> property) {
    MappingProperty nativeProperty = property.token();
    Object rawValue = readValue(domain, nativeProperty, PropertyRole.ATTRIBUTE);
    if (rawValue instanceof Optional<?> optional && optional.isEmpty()) {
      return MemberConversion.omitted();
    }
    try {
      PropertyScopedValueConverter.SerializationResult converted =
          propertyScoped.serialize(
              mappingFor(declaredType).domainType(),
              nativeProperty.definition().getFullName().getSimpleName(),
              domain,
              rawValue,
              unwrapOptional(rawValue));
      return converted.emitted()
          ? MemberConversion.emitted(converted.value())
          : MemberConversion.omitted();
    } catch (RuntimeException e) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE,
          domain.getClass(),
          memberLocation(nativeProperty, PropertyRole.ATTRIBUTE),
          "Failed to serialize attribute '" + nativeProperty.logicalName() + "'",
          e);
    }
  }

  @Override
  public WriteResourceDefinition<MappingProperty> definition(JavaType declaredType) {
    // Identity extraction for linked targets revisits one declared type many times per write, so
    // the immutable neutral view is memoized alongside the adapter mapping cache that owns the
    // resolved mapping it is built from.
    return definitions.computeIfAbsent(declaredType, this::buildDefinition);
  }

  // Accumulate nullable projections through every phase; definition construction rejects nulls.
  @SuppressWarnings("java:S9391")
  private WriteResourceDefinition<MappingProperty> buildDefinition(JavaType declaredType) {
    ResourceMapping mapping = mappingFor(declaredType);
    List<WriteProperty<MappingProperty>> attributes = new ArrayList<>(mapping.attributes().size());
    for (MappingProperty property : mapping.attributes()) {
      attributes.add(writeProperty(property));
    }
    List<WriteProperty<MappingProperty>> relationships =
        new ArrayList<>(mapping.relationships().size());
    for (MappingProperty property : mapping.relationships()) {
      relationships.add(writeProperty(property));
    }
    List<WriteProperty<MappingProperty>> relationshipMeta =
        new ArrayList<>(mapping.relationshipMetaProperties().size());
    for (MappingProperty property : mapping.relationshipMetaProperties()) {
      relationshipMeta.add(writeProperty(property));
    }
    return new WriteResourceDefinition<>(
        mapping.resourceType(),
        writeProperty(mapping.identifierProperty()),
        writeProperty(mapping.localIdProperty()),
        attributes,
        relationships,
        writeProperty(mapping.resourceMeta()),
        relationshipMeta);
  }

  @Override
  public @Nullable Object readValue(Object domain, WriteProperty<MappingProperty> property) {
    return readValue(domain, property.token(), property.role());
  }

  @Override
  public @Nullable String convertIdentifier(@Nullable Object value) {
    return identifierConverter.convert(value);
  }

  private static @Nullable WriteProperty<MappingProperty> writeProperty(
      @Nullable MappingProperty property) {
    return property == null ? null : new WriteProperty<>(property, property.metadata());
  }

  /**
   * Declared to-many target validation through the canonical configured-Jackson metadata authority:
   * the declared element type must carry resource metadata as the configured mapper sees it
   * (including class-level mix-ins). Presence-only, so absence keeps this path's stable diagnostic.
   */
  private void checkDeclaredTargetHasResourceMetadata(
      JavaType targetType, MappingLocation relationshipLocation) {
    if (cache.findResourceTypeName(targetType) == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE,
          targetType.getRawClass(),
          relationshipLocation,
          "Collection element type " + targetType.toCanonical() + " lacks @JsonApiResource");
    }
  }

  /** Describes the declared mapping before field selection, decoration or inclusion. */
  public Optional<ResourceDescription> describe(JavaType type) {
    var definition = definition(type);
    var identifier = definition.identifier();
    if (identifier == null
        || definition.localId() != null
        || definition.resourceMeta() != null
        || !definition.relationshipMeta().isEmpty()) {
      return Optional.empty();
    }
    var attributes =
        definition.attributes().stream()
            .map(attribute ->
                new ResourceDescription.Attribute(
                    attribute.jsonapiName(),
                    attribute.token().logicalName(),
                    attribute.token().type().getRawClass(),
                    ResourceDescription.Omission.UNSPECIFIED,
                    ResourceDescription.ExplicitNull.UNKNOWN))
            .toList();
    var relationships = new ArrayList<Linkage>();
    for (var relationship : definition.relationships()) {
      var linkage = describeRelationship(relationship);
      if (linkage == null) {
        return Optional.empty();
      }
      relationships.add(linkage);
    }
    return Optional.of(
        new ResourceDescription(
            ResourceDescription.Use.RESOURCE_WRITE,
            definition.resourceType(),
            attributes,
            relationships,
            new ResourceDescription.Identifier(
                identifier.logicalName(), identifier.token().type().getRawClass())));
  }

  private @Nullable Linkage describeRelationship(WriteProperty<MappingProperty> relationship) {
    var shape = relationshipShape(relationship);
    JavaType target;
    String wireType;
    if (shape instanceof RelationshipShape.Reference<JavaType> reference) {
      var location = RelationshipMetaSupport.relationshipLocation(relationship.token());
      var resolved = ResourceReferenceType.resolve(reference.declaredReference(), location);
      target = resolved.resource();
      wireType = referenceWireType(resolved, location);
    } else {
      target = shape.ordinaryTarget();
      if (target == null || !target.isConcrete() || cache.findResourceTypeName(target) == null) {
        return null;
      }
      var mapping = mappingFor(target);
      if (mapping.localIdProperty() != null) {
        return null;
      }
      wireType = mapping.resourceType();
    }
    var targetClass = target.getRawClass();
    return new Linkage(
        relationship.jsonapiName(), wireType, shape.toMany(), targetClass, targetClass);
  }
}
