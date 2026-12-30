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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.introspect.AnnotatedMember;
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
 * <p>Typed PATCH is an inbound operation, so member discovery uses the configured deserialization
 * model ({@link ReadResourceMapping}), the same authority as flat reads and command PATCH. A member
 * needs a configured deserialization target, not a readable accessor: setter-only, creator-only,
 * and Jackson write-only members bind normally. Serialization-only declarations stay in the
 * definition as non-bindable members. Supplying one fails with {@link
 * MappingDiagnostic#NON_DESERIALIZABLE_PROPERTY} at its wire path. The serialization-oriented
 * {@link ResourceMapping} is untouched and remains the authority for outgoing resources.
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
public final class DomainPatchDtoBinder
    implements TypedPatchBackend<ReadMappingProperty, JavaType> {

  private static final MappingLocation ID_LOCATION = MappingLocation.of("id");

  private final JsonMapper mapper;
  private final MappingDefinitionCache cache;
  private final PatchMemberConverter converter;
  private final StructuredValueBinder structuredBinder;
  private final WholeMetaTarget wholeMetaTarget;
  private final TypedPatchBinder<ReadMappingProperty, JavaType> binder;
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
    return binder.bind(resource, definition(targetType), targetType, targetType.getRawClass());
  }

  /** Binds once and captures sources for a Level-1 primary-resource operation. */
  public <T> BoundResource<T> fromResourceWithSources(
      ResourceObject resource, JavaType targetType, Class<T> resultType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    Objects.requireNonNull(resultType, "resultType");
    TypedPatchDefinition<ReadMappingProperty, JavaType> definition = definition(targetType);
    T dto =
        resultType.cast(binder.bind(resource, definition, targetType, targetType.getRawClass()));
    return new BindingSources(mapper, linkageMappers, references, structuredBinder)
        .patch(dto, resource, definition, targetType);
  }

  /** Read-only projection. Resolve lazy linkage only when this operation is requested. */
  public Optional<ResourceDescription> describe(JavaType type) {
    ReadResourceMapping mapping = cache.resolveRead(type);
    var definition = definition(mapping, type);
    binder.validatePatchDtoDeclaration(definition, type.getRawClass(), type);
    var identifier = definition.identifier();
    if (identifier == null
        || mapping.localIdProperty() != null
        || definition.resourceMeta() != null
        || !definition.relationshipMetaProperties().isEmpty()) {
      return Optional.empty();
    }
    var attributes = describeAttributes(definition.attributes());
    var relationships = new ArrayList<ResourceDescription.Linkage>();
    for (var relationship : definition.relationships()) {
      if (!relationship.bindable()) {
        continue;
      }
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

  private List<ResourceDescription.Attribute> describeAttributes(
      List<TypedPatchProperty<ReadMappingProperty, JavaType>> properties) {
    var attributes = new ArrayList<ResourceDescription.Attribute>();
    for (var attribute : properties) {
      if (!attribute.bindable()) {
        continue;
      }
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
    return attributes;
  }

  /** Projects the deserialization-oriented mapping of {@code targetType} into the typed shape. */
  private TypedPatchDefinition<ReadMappingProperty, JavaType> definition(JavaType targetType) {
    return definition(cache.resolveRead(targetType), targetType);
  }

  private TypedPatchDefinition<ReadMappingProperty, JavaType> definition(
      ReadResourceMapping mapping, JavaType targetType) {
    rejectLocalIdPresenceWrapper(mapping.localIdProperty(), targetType);
    ReadMappingProperty identifier = mapping.identifierProperty();
    if (identifier != null && !identifier.deserializable() && hasBeanDeserialization(targetType)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION,
          targetType.getRawClass(),
          ID_LOCATION,
          "PATCH DTO identifier '"
              + identifier.logicalName()
              + "' has no effective deserialization target on "
              + targetType.getRawClass().getName());
    }
    return new TypedPatchDefinition<>(
        mapping.resourceType(),
        typedOrNull(identifier, false, targetType),
        typedProperties(mapping.attributes(), false, targetType),
        typedProperties(mapping.relationships(), false, targetType),
        typedOrNull(mapping.resourceMeta(), true, targetType),
        typedProperties(mapping.relationshipMetaProperties(), true, targetType));
  }

  /**
   * Local identifiers never become patchable members, but a presence wrapper on a local-id role is
   * still a declaration error, as it is for the {@code id} identifier.
   */
  private void rejectLocalIdPresenceWrapper(@Nullable ReadMappingProperty localId, JavaType owner) {
    if (localId == null) {
      return;
    }
    JavaType declared = localId.type();
    requireValidWrapper(localId, owner, declared, localId.serializationMember());
    if (WrapperCustomization.isPresenceAttempt(declared)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
          owner.getRawClass(),
          ResolvedTypeSupport.location(localId),
          "PATCH DTO identifier '"
              + localId.logicalName()
              + "' must not use a presence wrapper on "
              + owner.getRawClass().getName());
    }
  }

  private List<TypedPatchProperty<ReadMappingProperty, JavaType>> typedProperties(
      List<ReadMappingProperty> properties, boolean meta, JavaType owner) {
    return properties.stream()
        .map(property -> typedProperty(property, meta, owner))
        .collect(Collectors.toCollection(ArrayList::new));
  }

  private @Nullable TypedPatchProperty<ReadMappingProperty, JavaType> typedOrNull(
      @Nullable ReadMappingProperty property, boolean meta, JavaType owner) {
    return property == null ? null : typedProperty(property, meta, owner);
  }

  private TypedPatchProperty<ReadMappingProperty, JavaType> typedProperty(
      ReadMappingProperty property, boolean meta, JavaType owner) {
    JavaType declared = property.type();
    JavaType declaredType = property.definition().getPrimaryType();
    AnnotatedMember mutator = property.definition().getMutator();
    AnnotatedMember wrapperMember =
        property.serializationMember() != null ? property.serializationMember() : mutator;
    requireValidWrapper(property, owner, declaredType, wrapperMember);
    if (property.role() == PropertyRole.RELATIONSHIP && property.serializationMember() != null) {
      ResolvedTypeSupport.requireResolvedReference(owner, property, property.serializationMember());
    }
    boolean patchPresence = WrapperCustomization.isPatchPresence(declared);
    boolean bindable = property.deserializable() || !hasBeanDeserialization(owner);
    if (patchPresence && !bindable && property.serializationMember() == null && mutator != null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION,
          owner.getRawClass(),
          ResolvedTypeSupport.location(property),
          "PATCH DTO member '"
              + property.logicalName()
              + "' has no effective deserialization target on "
              + owner.getRawClass().getName());
    }
    return new TypedPatchProperty<>(
        property,
        property.metadata(),
        declared,
        patchPresence,
        WrapperCustomization.has(mapper, declaredType, property.serializationMember(), mutator),
        meta && wholeMetaTarget.validTypedPatchTarget(declared),
        bindable);
  }

  private boolean hasBeanDeserialization(JavaType targetType) {
    return mapper._deserializationContext().findNonContextualValueDeserializer(targetType)
        instanceof BeanDeserializerBase;
  }

  private void requireValidWrapper(
      ReadMappingProperty property,
      JavaType owner,
      JavaType declared,
      @Nullable AnnotatedMember member) {
    if (WrapperCustomization.invalidWrapper(mapper, owner, declared, member)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
          owner.getRawClass(),
          ResolvedTypeSupport.location(property),
          "Expected a parameterized PATCH presence wrapper with one boolean flag and one value of type T");
    }
  }

  /**
   * Maps every typed member's configured Jackson external name to its construction-translation
   * start: the member's resource-relative wire location plus effective deserialization type.
   */
  private static Map<String, MappingConstructionStart> constructionStarts(
      TypedPatchDefinition<ReadMappingProperty, JavaType> definition) {
    Map<String, MappingConstructionStart> starts = new LinkedHashMap<>();
    for (TypedPatchProperty<ReadMappingProperty, JavaType> property : definition.members()) {
      starts.put(
          property.externalName(),
          new MappingConstructionStart(
              ResolvedTypeSupport.location(property.token()), property.declaredType()));
    }
    return starts;
  }

  // ============================== TypedPatchBackend ==============================

  @Override
  public void validateRelationshipLinkageMeta(
      TypedPatchDefinition<ReadMappingProperty, JavaType> definition, Class<?> rawType) {
    wholeMetaTarget.validateRelationshipLinkageMeta(
        definition.relationships().stream().map(TypedPatchProperty::token).toList(), rawType);
  }

  @Override
  public boolean acceptsOrdinaryAttribute(
      JavaType targetType, TypedPatchProperty<ReadMappingProperty, JavaType> property) {
    return structuredBinder.ordinaryReference(property.declaredType());
  }

  @Override
  public Object parseIdentity(String wireIdentifier, Class<?> rawType) {
    return converter.parseIdentity(wireIdentifier, rawType);
  }

  @Override
  public @Nullable Object convertRelationship(
      TypedPatchProperty<ReadMappingProperty, JavaType> property, RelationshipData data) {
    JavaType inner = property.declaredType().containedType(0);
    return converter.convertRelationshipForPatchDto(property.token(), data, inner, references);
  }

  @Override
  public Object construct(
      JavaType targetType,
      Map<String, @Nullable Object> properties,
      Class<?> rawType,
      TypedPatchDefinition<ReadMappingProperty, JavaType> definition) {
    ReadResourceMapping mapping = cache.resolveRead(targetType);
    try {
      Object dto =
          BeanConstruction.convertBean(
              mapper,
              properties,
              targetType,
              rawType,
              (failure, ignored) ->
                  structuredBinder.translateConstructionPath(
                      BeanConstruction.pathNames(failure), constructionStarts(definition)),
              mapping.creatorPropertyNames());
      for (TypedPatchProperty<ReadMappingProperty, JavaType> property : definition.members()) {
        boolean attribute = property.role() == PropertyRole.ATTRIBUTE;
        if (!property.bindable() && attribute) {
          continue;
        }
        // Verify read-only relationship and meta wrappers without passing them to Jackson.
        Object input =
            property.bindable()
                ? properties.get(property.externalName())
                : new PresenceMarker(false, null);
        if (input instanceof PresenceMarker || attribute) {
          structuredBinder.verifyMember(dto, property.token(), input, rawType);
        }
      }
      return dto;
    } catch (JsonApiMappingException e) {
      if (isIdentifierConstructionFailure(e, definition.identifier())) {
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
      JsonApiMappingException failure,
      @Nullable TypedPatchProperty<ReadMappingProperty, JavaType> identifier) {
    return identifier != null
        && BeanConstruction.isConstructionFailureForProperty(
            failure, identifier.token(), ID_LOCATION);
  }
}
