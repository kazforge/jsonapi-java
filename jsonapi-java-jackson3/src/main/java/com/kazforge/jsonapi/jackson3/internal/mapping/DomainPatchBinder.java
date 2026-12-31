package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.patch.PatchCommand;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/** Resolves command PATCH targets and supplies native linkage conversion. */
public final class DomainPatchBinder
    implements RelationshipLinkageBinder.Backend<JavaType, ReadMappingProperty> {

  private final JsonMapper mapper;
  private final MappingDefinitionCache cache;
  private final Map<Class<?>, RelationshipLinkageMapper> linkageMappers;
  private final WholeMetaTarget wholeMetaTarget;
  private final PatchCommandBinder binder;

  public DomainPatchBinder(
      JsonMapper mapper,
      IdentifierConverter identifierConverter,
      MappingDefinitionCache cache,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.cache = Objects.requireNonNull(cache, "cache");
    this.linkageMappers = Map.copyOf(Objects.requireNonNull(linkageMappers, "linkageMappers"));
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    this.binder =
        new PatchCommandBinder(
            new PatchMemberConverter(mapper, identifierConverter, this.linkageMappers),
            new StructuredValueBinder(mapper),
            new RelationshipLinkageBinder<>(this));
  }

  /** Binds one resource object into a presence-aware patch command for {@code targetType}. */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> fromResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, "resource");
    Objects.requireNonNull(targetType, "targetType");
    Class<?> rawType = targetType.getRawClass();
    ReadResourceMapping mapping = cache.resolveRead(targetType);
    ResourceTypeMatch.requireMatching(mapping.resourceType(), resource, rawType);
    wholeMetaTarget.validateDeclaredPatchTargets(mapping, rawType);
    return binder.bind(resource, mapping, targetType, rawType);
  }

  @Override
  public Class<?> rawType(ReadMappingProperty property) {
    return RelationshipLinkageSupport.rawTypeOf(property);
  }

  @Override
  public ReadRelationshipShape<JavaType> readRelationshipShape(ReadMappingProperty property) {
    return RelationshipLinkageSupport.readRelationshipShape(
        property.type(), property, linkageMappers, null);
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
}
