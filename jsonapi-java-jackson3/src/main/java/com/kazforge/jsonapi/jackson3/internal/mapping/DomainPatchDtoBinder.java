package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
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
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolves the typed PATCH declaration, then constructs and verifies one DTO from the bound input.
 */
public final class DomainPatchDtoBinder {

  private final JsonMapper mapper;
  private final MappingDefinitionCache cache;
  private final StructuredPatchShapes shapes;
  private final PatchPresenceVerifier verifier;
  private final WholeMetaTarget wholeMetaTarget;
  private final TypedPatchBinder binder;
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
    var converter = new PatchMemberConverter(mapper, identifierConverter);
    this.references =
        new ResourceReferenceReader(converter.propertyScoped(), cache, identifierConverter);
    this.shapes = new StructuredPatchShapes(mapper);
    this.verifier = new PatchPresenceVerifier(mapper, shapes);
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    this.binder =
        new TypedPatchBinder(
            converter,
            new StructuredPatchBinder(shapes, converter),
            new RelationshipLinkageBinder(mapper, this.linkageMappers, references));
  }

  /** Binds one resource object into a PATCH DTO instance of {@code targetType}. */
  public Object fromResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    return bind(resource, targetType, resolve(targetType, resource));
  }

  public <T> BoundResource<T> fromResourceWithSources(
      ResourceObject resource, JavaType targetType, Class<T> resultType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    Objects.requireNonNull(resultType, "resultType");
    ReadResourceMapping mapping = resolve(targetType, resource);
    T dto = resultType.cast(bind(resource, targetType, mapping));
    return new BindingSources(mapper, linkageMappers, references, shapes)
        .read(dto, resource, mapping, targetType);
  }

  private ReadResourceMapping resolve(JavaType type, @Nullable ResourceObject resource) {
    return cache.resolveTypedPatch(
        type,
        mapping -> {
          validateMembers(mapping, type);
          // Declaration errors for local IDs and unresolved wrappers precede type matching.
          if (resource != null) {
            ResourceTypeMatch.requireMatching(mapping.resourceType(), resource, type.getRawClass());
          }
          validatePatchDtoDeclaration(mapping, type.getRawClass());
        });
  }

  public Optional<ResourceDescription> describe(JavaType type) {
    ReadResourceMapping mapping = resolve(type, null);
    var identifier = mapping.identifierProperty();
    if (identifier == null
        || mapping.localIdProperty() != null
        || mapping.resourceMeta() != null
        || !mapping.relationshipMetaProperties().isEmpty()) {
      return Optional.empty();
    }
    var attributes = describeAttributes(mapping);
    var relationships = new ArrayList<ResourceDescription.Linkage>();
    for (var relationship : mapping.relationships()) {
      if (!mapping.patchBindable(relationship)) {
        continue;
      }
      var shape =
          RelationshipLinkageSupport.readRelationshipShape(
              relationship.type().containedType(0), relationship, linkageMappers, references);
      if (!(shape
          instanceof
          ReadRelationshipShape.Reference(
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
            mapping.resourceType(),
            attributes,
            relationships,
            new ResourceDescription.Identifier(
                identifier.logicalName(), identifier.type().getRawClass())));
  }

  private static List<ResourceDescription.Attribute> describeAttributes(
      ReadResourceMapping mapping) {
    var attributes = new ArrayList<ResourceDescription.Attribute>();
    for (var attribute : mapping.attributes()) {
      if (!mapping.patchBindable(attribute)) {
        continue;
      }
      boolean wrapped = WrapperCustomization.isPatchPresence(attribute.type());
      var payload = wrapped ? attribute.type().containedType(0) : attribute.type();
      attributes.add(
          new ResourceDescription.Attribute(
              attribute.jsonapiName(),
              attribute.logicalName(),
              payload.getRawClass(),
              wrapped
                  ? ResourceDescription.Omission.TRACKED
                  : ResourceDescription.Omission.JAVA_NULL,
              StructuredPatchBinder.acceptsNull(attribute.type())
                  ? ResourceDescription.ExplicitNull.ACCEPTED
                  : ResourceDescription.ExplicitNull.REJECTED));
    }
    return attributes;
  }

  private void validateMembers(ReadResourceMapping mapping, JavaType targetType) {
    rejectLocalIdPresenceWrapper(mapping.localIdProperty(), targetType);
    ReadMappingProperty identifier = mapping.identifierProperty();
    if (identifier != null && !mapping.patchBindable(identifier)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION,
          targetType.getRawClass(),
          TypedPatchBinder.ID_LOCATION,
          "PATCH DTO identifier '"
              + identifier.logicalName()
              + "' has no effective deserialization target on "
              + targetType.getRawClass().getName());
    }
    mapping.forEachPatchProperty(property -> validateMember(property, mapping, targetType));
  }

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

  private void validateMember(
      ReadMappingProperty property, ReadResourceMapping mapping, JavaType owner) {
    JavaType declared = property.definition().getPrimaryType();
    AnnotatedMember mutator = property.definition().getMutator();
    AnnotatedMember wrapperMember =
        property.serializationMember() != null ? property.serializationMember() : mutator;
    requireValidWrapper(property, owner, declared, wrapperMember);
    if (property.role() == PropertyRole.RELATIONSHIP && property.serializationMember() != null) {
      ResolvedTypeSupport.requireResolvedReference(owner, property, property.serializationMember());
    }
    if (!mapping.patchBindable(property)
        && property.serializationMember() == null
        && mutator != null
        && WrapperCustomization.isPatchPresence(property.type())) {
      throw new JsonApiMappingException(
          MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION,
          owner.getRawClass(),
          ResolvedTypeSupport.location(property),
          "PATCH DTO member '"
              + property.logicalName()
              + "' has no effective deserialization target on "
              + owner.getRawClass().getName());
    }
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

  private boolean customized(ReadMappingProperty property) {
    return WrapperCustomization.has(
        mapper,
        property.definition().getPrimaryType(),
        property.serializationMember(),
        property.definition().getMutator());
  }

  private void validatePatchDtoDeclaration(ReadResourceMapping mapping, Class<?> rawType) {
    ReadMappingProperty identifier = mapping.identifierProperty();
    if (identifier != null && WrapperCustomization.isPatchPresence(identifier.type())) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
          rawType,
          TypedPatchBinder.ID_LOCATION,
          "PATCH DTO identifier '"
              + identifier.logicalName()
              + "' must not use a presence wrapper on "
              + rawType.getName());
    }
    for (ReadMappingProperty property : mapping.attributes()) {
      if (WrapperCustomization.isPatchPresence(property.type())) {
        validatePatchableProperty(property, rawType);
      } else if (customized(property)
          || !StructuredPatchBinder.ordinaryReference(property.type())) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
            rawType,
            ResolvedTypeSupport.location(property),
            "Expected a reference attribute or a PATCH presence wrapper");
      }
    }
    for (ReadMappingProperty property : mapping.relationships()) {
      validatePatchableProperty(property, rawType);
    }
    ReadMappingProperty resourceMeta = mapping.resourceMeta();
    if (resourceMeta != null) {
      validatePatchableMetaProperty(resourceMeta, rawType);
    }
    for (ReadMappingProperty property : mapping.relationshipMetaProperties()) {
      validatePatchableMetaProperty(property, rawType);
    }
    wholeMetaTarget.validateRelationshipLinkageMeta(mapping.relationships(), rawType);
  }

  private void validatePatchableProperty(ReadMappingProperty property, Class<?> rawType) {
    if (!WrapperCustomization.isPatchPresence(property.type()) || customized(property)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
          rawType,
          ResolvedTypeSupport.location(property),
          "PATCH DTO member '"
              + property.logicalName()
              + "' requires a PATCH presence wrapper without wrapper-level "
              + "@JsonDeserialize/@JsonSerialize customization on "
              + rawType.getName());
    }
  }

  private void validatePatchableMetaProperty(ReadMappingProperty property, Class<?> rawType) {
    validatePatchableProperty(property, rawType);
    if (!wholeMetaTarget.validTypedPatchTarget(property.type())) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_META_TARGET,
          rawType,
          ResolvedTypeSupport.location(property),
          "PATCH DTO meta member '"
              + property.logicalName()
              + "' requires a presence wrapper around Bean, Map or Object (with at most one Optional inside) on "
              + rawType.getName());
    }
  }

  private static Map<String, MappingConstructionStart> constructionStarts(
      ReadResourceMapping mapping) {
    Map<String, MappingConstructionStart> starts = new LinkedHashMap<>();
    mapping.forEachPatchProperty(property ->
        starts.put(
            property.externalName(),
            new MappingConstructionStart(ResolvedTypeSupport.location(property), property.type())));
    return starts;
  }

  private Object bind(ResourceObject resource, JavaType targetType, ReadResourceMapping mapping) {
    Class<?> rawType = targetType.getRawClass();
    ResourceTypeMatch.requireMatching(mapping.resourceType(), resource, rawType);
    Map<String, @Nullable Object> properties = binder.bind(resource, mapping, rawType);
    try {
      Object dto =
          BeanConstruction.convertBean(
              mapper,
              properties,
              targetType,
              rawType,
              (failure, ignored) ->
                  shapes.translateConstructionPath(
                      BeanConstruction.pathNames(failure), constructionStarts(mapping)),
              mapping.creatorPropertyNames());
      mapping.forEachPatchProperty(property -> {
        boolean attribute = property.role() == PropertyRole.ATTRIBUTE;
        boolean bindable = mapping.patchBindable(property);
        if (!bindable && attribute) {
          return;
        }
        // Verify read-only relationship and meta wrappers without passing them to Jackson.
        Object input =
            bindable ? properties.get(property.externalName()) : new PresenceMarker(false, null);
        if (input instanceof PresenceMarker || attribute) {
          verifier.verifyMember(dto, property, input, rawType);
        }
      });
      return dto;
    } catch (JsonApiMappingException e) {
      ReadMappingProperty id = mapping.identifierProperty();
      if (id != null
          && BeanConstruction.isConstructionFailureForProperty(
              e, id, TypedPatchBinder.ID_LOCATION)) {
        throw BasicResourceReader.identifierConversionFailure(
            rawType, TypedPatchBinder.ID_LOCATION, e.getCause() == null ? e : e.getCause());
      }
      throw e;
    }
  }
}
