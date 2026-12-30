package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.api.CreateIdPolicy;
import com.kazforge.jsonapi.core.model.JsonApiMembers;
import com.kazforge.jsonapi.core.model.Meta;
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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Binds validated {@link ResourceObject} values to annotated flat DTO types.
 *
 * <p>{@link BasicResourceReader} binds the supplied members in mapping order. This binder resolves
 * the configured mapping, validates the resource and declared meta targets, supplies relationship
 * conversion, and constructs the DTO once.
 *
 * <p>Identifier, attribute, relationship, and meta values are placed into a synthetic property map
 * keyed by Jackson logical property names, then the bean is constructed with a single {@link
 * JsonMapper#convertValue(Object, JavaType)} so creators, deserializers, converters, and configured
 * modules remain authoritative. The JSON:API identifier is parsed before it enters the map, so its
 * target property's configured deserializer still applies during construction. Document {@code
 * included} is never read; relationships bind from linkage only.
 *
 * <p>Read-side bindability is resolved from Jackson's effective deserialization model,
 * independently of the serialization-oriented {@link ResourceMapping}. Setter-only, creator-only,
 * and write-only properties can therefore bind normally, while a supplied member with no effective
 * deserialization target fails with {@link MappingDiagnostic#NON_DESERIALIZABLE_PROPERTY} at its
 * JSON:API wire location.
 *
 * <p>Diagnostic locations follow the shared mapping-location contract: resource-relative pointers
 * over wire names ({@code /type}, {@code /id}, {@code /lid}, {@code /attributes/<name>}, {@code
 * /relationships/<name>/data}, resource/relationship meta locations, identifier-meta locations).
 * Bean-construction failures translate their Jackson failure paths through this mapping; unmappable
 * paths carry an absent location instead of a logical property name.
 */
public final class DomainResourceBinder
    implements RelationshipLinkageBinder.Backend<JavaType, ReadMappingProperty> {

  private static final String RESOURCE = "resource";
  private static final String TARGET_TYPE = "targetType";

  private final JsonMapper mapper;
  private final MappingDefinitionCache cache;
  private final Map<Class<?>, RelationshipLinkageMapper> linkageMappers;
  private final WholeMetaTarget wholeMetaTarget;
  private final FlatConstructionPaths constructionPaths;
  private final BasicResourceReader<JavaType> reader;
  private final ResourceReferenceReader references;

  public DomainResourceBinder(
      JsonMapper mapper,
      IdentifierConverter identifierConverter,
      MappingDefinitionCache cache,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.cache = Objects.requireNonNull(cache, "cache");
    this.linkageMappers = Map.copyOf(Objects.requireNonNull(linkageMappers, "linkageMappers"));
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    this.constructionPaths = new FlatConstructionPaths(mapper);
    this.reader = new BasicResourceReader<>(this, identifierConverter::parse);
    this.references = new ResourceReferenceReader(mapper, cache, identifierConverter);
  }

  /** Binds one resource object to the given target type. */
  public Object fromResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(targetType, TARGET_TYPE);
    ReadResourceMapping mapping = cache.resolveRead(targetType);
    return bind(resource, targetType, mapping, CreateIdPolicy.ALLOW);
  }

  /** Binds a validated create resource without requiring a mapped identity role. */
  public Object fromCreateResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(targetType, TARGET_TYPE);
    ReadResourceMapping mapping = cache.resolveCreateRead(targetType);
    return bind(resource, targetType, mapping, CreateIdPolicy.ALLOW);
  }

  /** Applies the create ID policy, then binds once and captures primary-resource sources. */
  public <T> BoundResource<T> fromCreateResourceWithSources(
      ResourceObject resource, JavaType targetType, Class<T> resultType, CreateIdPolicy idPolicy) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(targetType, TARGET_TYPE);
    Objects.requireNonNull(resultType, "resultType");
    Objects.requireNonNull(idPolicy, "idPolicy");
    ReadResourceMapping mapping = cache.resolveCreateRead(targetType);
    T dto = resultType.cast(bind(resource, targetType, mapping, idPolicy));
    return new BindingSources(mapper, linkageMappers, references, null)
        .read(dto, resource, mapping, targetType);
  }

  private Object bind(
      ResourceObject resource,
      JavaType targetType,
      ReadResourceMapping mapping,
      CreateIdPolicy idPolicy) {
    Class<?> rawType = targetType.getRawClass();
    ResourceTypeMatch.requireMatching(mapping.resourceType(), resource, rawType);
    // Whole-meta declared-target validation for the read/write domain-mapping role.
    wholeMetaTarget.validateReadWriteTargets(mapping, rawType);
    if (idPolicy == CreateIdPolicy.REJECT && resource.hasId()) {
      throw new JsonApiMappingException(
          MappingDiagnostic.CLIENT_GENERATED_ID_NOT_ALLOWED,
          rawType,
          MappingLocation.of(JsonApiMembers.ID),
          "Client-generated IDs are not allowed on create");
    }
    Map<String, @Nullable Object> properties = reader.readBasic(resource, mapping, rawType);
    try {
      return BeanConstruction.convertBean(
          mapper,
          properties,
          targetType,
          rawType,
          (failure, ignored) ->
              constructionPaths.translateConstructionPath(
                  BeanConstruction.pathNames(failure), mapping, resource),
          mapping.creatorPropertyNames());
    } catch (JsonApiMappingException e) {
      ReadMappingProperty id = mapping.identifierProperty();
      if (id != null
          && resource.hasId()
          && BeanConstruction.isConstructionFailureForProperty(
              e, id, BasicResourceReader.ID_LOCATION)) {
        throw BasicResourceReader.identifierConversionFailure(
            rawType, BasicResourceReader.ID_LOCATION, e.getCause() == null ? e : e.getCause());
      }
      ReadMappingProperty lid = mapping.localIdProperty();
      if (lid != null
          && resource.hasLid()
          && BeanConstruction.isConstructionFailureForProperty(
              e, lid, BasicResourceReader.LID_LOCATION)) {
        throw BasicResourceReader.identifierConversionFailure(
            rawType, BasicResourceReader.LID_LOCATION, e.getCause() == null ? e : e.getCause());
      }
      throw e;
    }
  }

  @Override
  public Class<?> rawType(ReadMappingProperty property) {
    return RelationshipLinkageSupport.rawTypeOf(property);
  }

  @Override
  public ReadRelationshipShape<JavaType> readRelationshipShape(ReadMappingProperty property) {
    return RelationshipLinkageSupport.readRelationshipShape(
        property.type(), property, linkageMappers, references);
  }

  @Override
  public @Nullable Object mapLinkage(
      ReadMappingProperty property, RelationshipData data, JavaType target) {
    return RelationshipLinkageSupport.mapLinkage(data, target, property, linkageMappers);
  }

  @Override
  public @Nullable Object convertIdentifierMeta(
      ReadMappingProperty property, Meta meta, JavaType metaToken, int occurrenceIndex) {
    return RelationshipLinkageSupport.convertIdentifierMeta(
        meta, metaToken, mapper, property, occurrenceIndex);
  }

  /** Describes the resolved create mapping without constructing a DTO. */
  public Optional<ResourceDescription> describeCreate(JavaType type) {
    var mapping = cache.resolveCreateRead(type);
    var id = mapping.identifierProperty();
    if (mapping.localIdProperty() != null
        || mapping.resourceMeta() != null
        || !mapping.relationshipMetaProperties().isEmpty()
        || (id != null && !id.deserializable())) {
      return Optional.empty();
    }
    var attributes = new ArrayList<ResourceDescription.Attribute>();
    for (var attribute : mapping.attributes()) {
      if (!attribute.deserializable()) {
        return Optional.empty();
      }
      attributes.add(
          new ResourceDescription.Attribute(
              attribute.jsonapiName(),
              attribute.logicalName(),
              attribute.type().getRawClass(),
              ResourceDescription.Omission.UNSPECIFIED,
              ResourceDescription.ExplicitNull.UNKNOWN));
    }
    var relationships = new ArrayList<ResourceDescription.Linkage>();
    for (var relationship : mapping.relationships()) {
      if (!relationship.deserializable()
          || !(readRelationshipShape(relationship)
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
    ResourceDescription.Identifier identifier =
        id == null
            ? null
            : new ResourceDescription.Identifier(id.logicalName(), id.type().getRawClass());
    return Optional.of(
        new ResourceDescription(
            ResourceDescription.Use.CREATE_READ,
            mapping.resourceType(),
            attributes,
            relationships,
            identifier));
  }
}
