package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.BoundResource;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Binds a validated single-resource update directly into an application-owned annotated PATCH DTO.
 *
 * <p>The neutral typed PATCH orchestration is owned by the shared {@link TypedPatchBinder}:
 * resource-type match, complete typed declaration preflight, required identity, attribute,
 * relationship, resource-meta, and relationship-meta phases in contract order, strict supplied
 * unknown-member handling, meta/data gating, and synthetic {@code PresenceMarker} assembly. This
 * adapter supplies only native edges through {@link TypedPatchBackend}: declared
 * relationship-linkage identifier-meta validation, wire-identifier parsing, typed relationship
 * linkage conversion, final bean construction, construction-path translation, and
 * identifier-construction failure reclassification. Recursive structured attributes use the shared
 * structured engine through {@link StructuredValueBinder}.
 *
 * <p>Typed relationship-linkage cardinality, null/empty short-circuiting, direct identifier
 * copying, and wrapper occurrence orchestration are shared with flat read and low-level PATCH
 * through {@link com.kazforge.jsonapi.jackson3.internal.mapping.RelationshipLinkageBinder}; this
 * adapter resolves the declared shape and configured mapper against the unwrapped {@code
 * PatchPresence} inner type.
 *
 * <p>Ordinary attributes reserve null for omission. Wrapped attributes retain their JSON-compatible
 * wire values inside an internal {@link PresenceMarker}. The marker deserializer performs the sole
 * inner-type conversion while the bean is constructed with a single {@link
 * JsonMapper#convertValue(Object, JavaType)}. Creators, deserializers, converters, and configured
 * modules therefore remain authoritative. Omitted wrappers bind to {@code PatchPresence.omitted()}.
 * Document {@code included} is never read.
 */
public final class DomainPatchDtoBinder implements TypedPatchBackend<MappingProperty, JavaType> {

  private static final MappingLocation ID_LOCATION = MappingLocation.of("id");

  private final JsonMapper mapper;
  private final MappingDefinitionCache cache;
  private final PatchMemberConverter converter;
  private final StructuredValueBinder structuredBinder;
  private final WholeMetaTarget wholeMetaTarget;
  private final TypedPatchBinder<MappingProperty, JavaType> binder;
  private final Map<Class<?>, RelationshipLinkageMapper> linkageMappers;
  private final ResourceReferenceReader references;

  public DomainPatchDtoBinder(
      JsonMapper mapper,
      IdentifierConverter identifierConverter,
      MappingDefinitionCache cache,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.cache = Objects.requireNonNull(cache, "cache");
    this.linkageMappers = Map.copyOf(linkageMappers);
    this.references = new ResourceReferenceReader(mapper, cache, identifierConverter);
    this.converter = new PatchMemberConverter(mapper, identifierConverter, linkageMappers);
    this.structuredBinder = new StructuredValueBinder(mapper);
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    this.binder = new TypedPatchBinder<>(this, structuredBinder);
  }

  /** Binds one resource object into a PATCH DTO instance of {@code targetType}. */
  public Object fromResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    Class<?> rawType = targetType.getRawClass();
    ResourceMapping mapping = cache.resolve(targetType);
    return binder.bind(resource, toDefinition(mapping), targetType, rawType);
  }

  /** Binds once and captures sources for a Level-1 primary-resource operation. */
  public <T> BoundResource<T> fromResourceWithSources(
      ResourceObject resource, JavaType targetType, Class<T> resultType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    Objects.requireNonNull(resultType, "resultType");
    TypedPatchDefinition<MappingProperty, JavaType> definition =
        toDefinition(cache.resolve(targetType));
    T dto =
        resultType.cast(binder.bind(resource, definition, targetType, targetType.getRawClass()));
    return new BindingSources(mapper, linkageMappers, references, structuredBinder)
        .patch(dto, resource, definition, targetType);
  }

  private TypedPatchDefinition<MappingProperty, JavaType> toDefinition(ResourceMapping mapping) {
    for (var property : ResolvedTypeSupport.allProperties(mapping)) {
      if (WrapperCustomization.invalidWrapper(
          mapper, mapping.domainType(), property.type(), property.accessor())) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
            mapping.domainType().getRawClass(),
            ResolvedTypeSupport.location(property),
            "Expected a parameterized PATCH presence wrapper with one boolean flag and one value of type T");
      }
    }
    for (MappingProperty relationship : mapping.relationships()) {
      ResolvedTypeSupport.requireResolvedReference(
          mapping.domainType(), relationship, relationship.accessor());
    }
    return new TypedPatchDefinition<>(
        mapping.resourceType(),
        typedOrNull(mapping.identifierProperty(), false),
        typedProperties(mapping.attributes(), false),
        typedProperties(mapping.relationships(), false),
        typedOrNull(mapping.resourceMeta(), true),
        typedProperties(mapping.relationshipMetaProperties(), true));
  }

  private List<TypedPatchProperty<MappingProperty, JavaType>> typedProperties(
      List<MappingProperty> properties, boolean meta) {
    return properties.stream()
        .map(property -> typedProperty(property, meta))
        .collect(Collectors.toCollection(ArrayList::new));
  }

  private @Nullable TypedPatchProperty<MappingProperty, JavaType> typedOrNull(
      @Nullable MappingProperty property, boolean meta) {
    return property == null ? null : typedProperty(property, meta);
  }

  private TypedPatchProperty<MappingProperty, JavaType> typedProperty(
      MappingProperty property, boolean meta) {
    JavaType declared = property.accessor().getType();
    return new TypedPatchProperty<>(
        property,
        property.metadata(),
        declared,
        WrapperCustomization.isPatchPresence(declared),
        WrapperCustomization.has(
            mapper, declared, property.accessor(), property.definition().getMutator()),
        meta && wholeMetaTarget.validTypedPatchTarget(property.definition().getPrimaryType()));
  }

  // ============================== TypedPatchBackend ==============================

  @Override
  public void validateRelationshipLinkageMeta(
      TypedPatchDefinition<MappingProperty, JavaType> definition, Class<?> rawType) {
    wholeMetaTarget.validateRelationshipLinkageMeta(
        definition.relationships().stream().map(TypedPatchProperty::token).toList(), rawType);
  }

  @Override
  public boolean acceptsOrdinaryAttribute(
      JavaType targetType, TypedPatchProperty<MappingProperty, JavaType> property) {
    return structuredBinder.ordinaryReference(property.declaredType())
        && cache.resolveRead(targetType).attributes().stream()
            .anyMatch(p ->
                p.externalName().equals(property.externalName())
                    && p.deserializable()
                    && p.type().equals(property.declaredType()));
  }

  @Override
  public Object parseIdentity(String wireIdentifier, Class<?> rawType) {
    return converter.parseIdentity(wireIdentifier, rawType);
  }

  @Override
  public @Nullable Object convertRelationship(
      TypedPatchProperty<MappingProperty, JavaType> property, RelationshipData data) {
    JavaType inner = property.declaredType().containedType(0);
    return converter.convertRelationshipForPatchDto(property.token(), data, inner, references);
  }

  @Override
  public Object construct(
      JavaType targetType,
      Map<String, @Nullable Object> properties,
      Class<?> rawType,
      @Nullable TypedPatchProperty<MappingProperty, JavaType> identifier) {
    ResourceMapping mapping = cache.resolve(targetType);
    Map<String, MappingConstructionStart> startsByJacksonName =
        mapping.constructionStartsByJacksonName(ID_LOCATION, null);
    MappingProperty identifierProperty = identifier == null ? null : identifier.token();
    try {
      Object dto =
          BeanConstruction.convertBean(
              mapper,
              properties,
              targetType,
              rawType,
              (failure, ignored) ->
                  structuredBinder.translateConstructionPath(
                      BeanConstruction.pathNames(failure), startsByJacksonName),
              cache.creatorPropertyNames(targetType));
      for (MappingProperty property : ResolvedTypeSupport.allProperties(mapping)) {
        if (properties.get(property.externalName()) instanceof PresenceMarker
            || property.role() == PropertyRole.ATTRIBUTE) {
          structuredBinder.verifyMember(
              dto, property, properties.get(property.externalName()), rawType);
        }
      }
      return dto;
    } catch (JsonApiMappingException e) {
      if (isIdentifierConstructionFailure(e, identifierProperty)) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        throw new JsonApiMappingException(
            MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED,
            rawType,
            ID_LOCATION,
            "Failed to convert the wire identifier at '"
                + ID_LOCATION
                + "' for "
                + rawType.getName(),
            cause);
      }
      throw e;
    }
  }

  private static boolean isIdentifierConstructionFailure(
      JsonApiMappingException failure, @Nullable MappingProperty identifierProperty) {
    if (identifierProperty == null) {
      return false;
    }
    return BeanConstruction.isConstructionFailureForProperty(
        failure, identifierProperty, ID_LOCATION);
  }

  /** Read-only projection. Resolve lazy linkage only when this operation is requested. */
  public Optional<ResourceDescription> describe(JavaType type) {
    var mapping = cache.resolve(type);
    var definition = toDefinition(mapping);
    binder.validatePatchDtoDeclaration(definition, type.getRawClass(), type);
    var identifier = definition.identifier();
    if (identifier == null
        || mapping.localIdProperty() != null
        || definition.resourceMeta() != null
        || !definition.relationshipMetaProperties().isEmpty()) {
      return Optional.empty();
    }
    var attributes = new ArrayList<ResourceDescription.Attribute>();
    for (var attribute : definition.attributes()) {
      var payload =
          attribute.patchPresence()
              ? structuredBinder.patchPresenceInner(attribute.declaredType())
              : attribute.declaredType();
      attributes.add(
          new ResourceDescription.Attribute(
              attribute.jsonapiName(),
              attribute.logicalName(),
              payload.getRawClass(),
              attribute.patchPresence()
                  ? ResourceDescription.Omission.TRACKED
                  : ResourceDescription.Omission.JAVA_NULL,
              structuredBinder.acceptsNull(attribute.declaredType())
                  ? ResourceDescription.ExplicitNull.ACCEPTED
                  : ResourceDescription.ExplicitNull.REJECTED));
    }
    var relationships = new ArrayList<ResourceDescription.Linkage>();
    for (var relationship : definition.relationships()) {
      var shape =
          RelationshipLinkageSupport.readRelationshipShape(
              structuredBinder.patchPresenceInner(relationship.declaredType()),
              relationship.token(),
              linkageMappers,
              references);
      if (!(shape
          instanceof
          ReadRelationshipShape.Reference<?>(
              boolean many,
              String targetType,
              Class<?> targetClass,
              var ignored))) {
        return Optional.empty();
      }
      relationships.add(
          new ResourceDescription.Linkage(
              relationship.jsonapiName(), targetType, many, null, targetClass));
    }
    return Optional.of(
        new ResourceDescription(
            ResourceDescription.Use.TYPED_PATCH,
            definition.resourceType(),
            attributes,
            relationships,
            new ResourceDescription.Identifier(
                identifier.logicalName(), identifier.declaredType().getRawClass())));
  }
}
