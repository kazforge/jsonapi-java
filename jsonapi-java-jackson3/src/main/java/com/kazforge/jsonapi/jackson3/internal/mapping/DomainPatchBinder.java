package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.patch.PatchCommand;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/** Resolves command PATCH targets and supplies native linkage conversion. */
public final class DomainPatchBinder {

  private final MappingDefinitionCache cache;
  private final WholeMetaTarget wholeMetaTarget;
  private final PatchCommandBinder binder;

  public DomainPatchBinder(
      JsonMapper mapper,
      IdentifierConverter identifierConverter,
      MappingDefinitionCache cache,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    this.cache = Objects.requireNonNull(cache, "cache");
    this.wholeMetaTarget = new WholeMetaTarget(mapper);
    var converter = new PatchMemberConverter(mapper, identifierConverter);
    this.binder =
        new PatchCommandBinder(
            converter,
            new StructuredPatchBinder(new StructuredPatchShapes(mapper), converter),
            new RelationshipLinkageBinder(mapper, Map.copyOf(linkageMappers), null));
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
}
