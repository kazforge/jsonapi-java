package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import com.kazforge.jsonapi.mapping.ResourceReference;
import com.kazforge.jsonapi.representation.IncludePath;
import com.kazforge.jsonapi.representation.IncludePolicy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Validates include paths and traverses domain graphs using the writer's configured mappings.
 * Visit, identity, and output state is local to each {@link #collectIncluded} invocation.
 */
public final class CompoundInclusionEngine {

  private static final String INCLUDE_PATH_CONTEXT = " in include path '";
  private static final String INCLUDE = "include";

  private final DomainResourceWriter writer;

  public CompoundInclusionEngine(DomainResourceWriter writer) {
    this.writer = Objects.requireNonNull(writer, "writer");
  }

  /**
   * Collects included resources for the given primary domain snapshot and context.
   *
   * @return included list {@code null} when inclusion was not requested, an empty list for an
   *     explicit empty include request, plus the identities of included resources whose inbound
   *     linkage was removed by an applied fieldset while inclusion still traversed the linking
   *     relationship
   */
  public IncludedResourcesResult collectIncluded(
      List<?> primarySnapshot,
      List<JavaType> primaryTypes,
      List<ResourceObject> primaryResources,
      @Nullable JavaType emptyPrimaryType,
      EffectiveRepresentation representation) {
    return collectIncluded(
        primarySnapshot, primaryTypes, primaryResources, emptyPrimaryType, representation, false);
  }

  /**
   * Collects included resources, additionally allowing identity-less primary roots for
   * create-request authoring: a primary domain object with neither {@code id} nor {@code lid} value
   * is traversed without a wire-identity visit key instead of failing. Related and included
   * resources still require identity wherever linkage semantics need it.
   *
   * @return included list {@code null} when inclusion was not requested, an empty list for an
   *     explicit empty include request, plus the identities of included resources whose inbound
   *     linkage was removed by an applied fieldset while inclusion still traversed the linking
   *     relationship
   */
  public IncludedResourcesResult collectIncluded(
      List<?> primarySnapshot,
      List<JavaType> primaryTypes,
      List<ResourceObject> primaryResources,
      @Nullable JavaType emptyPrimaryType,
      EffectiveRepresentation representation,
      boolean allowIdentitylessRoots) {
    Objects.requireNonNull(primarySnapshot, "primarySnapshot");
    Objects.requireNonNull(primaryTypes, "primaryTypes");
    Objects.requireNonNull(primaryResources, "primaryResources");
    Objects.requireNonNull(representation, "representation");
    if (primarySnapshot.size() != primaryResources.size()
        || primarySnapshot.size() != primaryTypes.size()) {
      throw new IllegalArgumentException(
          "primary snapshot, type, and resource lists must match in size");
    }

    List<IncludePath> paths = representation.selection().includePaths();
    if (paths.isEmpty()) {
      return new IncludedResourcesResult(
          representation.selection().includeRequested() ? List.of() : null, Set.of());
    }

    List<JavaType> validationTypes =
        primaryTypes.isEmpty() && emptyPrimaryType != null
            ? List.of(emptyPrimaryType)
            : primaryTypes;
    List<JavaType> distinctTypes = validationTypes.stream().distinct().toList();
    Map<IncludePath, Set<JavaType>> referencePaths =
        preValidate(distinctTypes, representation, null);

    return new Traversal(
            representation,
            primarySnapshot,
            primaryTypes,
            primaryResources,
            allowIdentitylessRoots,
            referencePaths)
        .run();
  }

  /** Checks the paths without instances and returns their distinct mapped target types in order. */
  public Set<JavaType> validateDeclaredPaths(
      JavaType primaryType, EffectiveRepresentation representation) {
    Set<JavaType> targets = new LinkedHashSet<>();
    preValidate(List.of(primaryType), representation, targets);
    targets.remove(primaryType); // The caller has already checked the primary definition.
    targets.removeIf(type -> {
      Class<?> raw = type.getRawClass();
      return raw == ResourceIdentifier.class || RelationshipData.class.isAssignableFrom(raw);
    });
    return targets;
  }

  private Map<IncludePath, Set<JavaType>> preValidate(
      List<JavaType> distinctTypes,
      EffectiveRepresentation representation,
      @Nullable Set<JavaType> targets) {
    Map<IncludePath, Set<JavaType>> referencePaths = new HashMap<>();
    for (IncludePath path : representation.selection().includePaths()) {
      if (path.segments().size() > representation.policy().maxIncludeDepth()) {
        Class<?> resourceClass =
            distinctTypes.isEmpty() ? null : distinctTypes.getFirst().getRawClass();
        // Include-path specification failures have no document member location; the dotted path
        // stays in the message per the mapping-location contract.
        throw JsonApiMappingException.forParameter(
            MappingDiagnostic.INCLUDE_DEPTH_EXCEEDED,
            resourceClass,
            INCLUDE,
            "Include path exceeds maxIncludeDepth "
                + representation.policy().maxIncludeDepth()
                + ": "
                + path.dotted());
      }
      for (JavaType resourceType : distinctTypes) {
        if (validatePathAgainstType(path, resourceType, representation, targets)) {
          referencePaths.computeIfAbsent(path, ignored -> new HashSet<>()).add(resourceType);
        }
      }
    }
    return referencePaths;
  }

  private boolean validatePathAgainstType(
      IncludePath path,
      JavaType resourceType,
      EffectiveRepresentation representation,
      @Nullable Set<JavaType> targets) {
    JavaType currentType = resourceType;
    IncludePolicy policy = representation.policy().includePolicy();
    boolean referencePath = false;
    for (int i = 0; i < path.segments().size(); i++) {
      String segment = path.segments().get(i);
      String dottedThrough = path.dottedThrough(i);
      ResourceMapping owner = writer.mappingFor(currentType);
      MappingProperty property =
          requireIncludableRelationship(
              owner, segment, dottedThrough, policy, currentType.getRawClass());
      JavaType propertyType = property.type();
      ResolvedReference reference =
          resolveReference(MappingTypeSupport.referenceOccurrenceType(propertyType), property);
      referencePath |= reference != null;
      currentType = resolveRelatedType(currentType, propertyType, reference, dottedThrough);
      if (targets != null) {
        targets.add(currentType);
      }
    }
    return referencePath;
  }

  private static MappingProperty requireIncludableRelationship(
      ResourceMapping owner,
      String segment,
      String path,
      IncludePolicy policy,
      Class<?> domainClass) {
    String wireType = owner.resourceType();
    for (MappingProperty property : owner.relationships()) {
      if (!property.jsonapiName().equals(segment)) {
        continue;
      }
      if (!policy.allows(wireType, segment)) {
        throw JsonApiMappingException.forParameter(
            MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE,
            domainClass,
            INCLUDE,
            "Include denied for " + wireType + "." + segment + INCLUDE_PATH_CONTEXT + path + "'");
      }
      return property;
    }
    throw JsonApiMappingException.forParameter(
        MappingDiagnostic.INVALID_INCLUDE_PATH,
        owner.domainType().getRawClass(),
        INCLUDE,
        "Unknown relationship '"
            + segment
            + "' on "
            + wireType
            + INCLUDE_PATH_CONTEXT
            + path
            + "'");
  }

  private record ResolvedReference(
      ResourceReferenceType type, ResourceMapping mapping, MappingLocation location) {}

  private @Nullable ResolvedReference resolveReference(
      @Nullable JavaType referenceType, MappingProperty property) {
    if (referenceType == null) {
      return null;
    }
    MappingLocation location = ResolvedTypeSupport.location(property);
    ResourceReferenceType reference = ResourceReferenceType.resolve(referenceType, location);
    return new ResolvedReference(reference, writer.referenceMapping(reference, location), location);
  }

  private static JavaType resolveRelatedType(
      JavaType ownerType,
      JavaType propertyType,
      @Nullable ResolvedReference reference,
      String dottedPath) {
    if (reference != null) {
      return reference.type().resource();
    }
    JavaType relatedType = MappingTypeSupport.unwrapOptionalType(propertyType);
    if (MappingTypeSupport.isToManyType(relatedType)) {
      JavaType contentType = MappingTypeSupport.resolveContentType(relatedType);
      if (contentType == null) {
        throw JsonApiMappingException.withoutLocation(
            MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE,
            ownerType.getRawClass(),
            "Cannot resolve collection content type for include path '" + dottedPath + "'");
      }
      relatedType = MappingTypeSupport.unwrapOptionalType(contentType);
    }
    JavaType linkageType = MappingTypeSupport.linkageJavaType(relatedType);
    if (linkageType != null) {
      return MappingTypeSupport.unwrapOptionalType(
          MappingTypeSupport.linkageTargetType(linkageType));
    }
    return relatedType;
  }

  private final class Traversal {
    private final EffectiveRepresentation representation;
    private final List<?> primarySnapshot;
    private final List<JavaType> primaryTypes;
    private final List<ResourceObject> primaryResources;
    private final boolean allowIdentitylessRoots;
    private final CompoundInclusionState state;
    private final Map<VisitKey, Set<Object>> visited = new HashMap<>();
    private final Map<IncludePath, Set<JavaType>> referencePaths;

    Traversal(
        EffectiveRepresentation representation,
        List<?> primarySnapshot,
        List<JavaType> primaryTypes,
        List<ResourceObject> primaryResources,
        boolean allowIdentitylessRoots,
        Map<IncludePath, Set<JavaType>> referencePaths) {
      this.representation = representation;
      this.primarySnapshot = primarySnapshot;
      this.primaryTypes = primaryTypes;
      this.primaryResources = primaryResources;
      this.allowIdentitylessRoots = allowIdentitylessRoots;
      this.state = new CompoundInclusionState(representation.policy());
      this.referencePaths = referencePaths;
    }

    IncludedResourcesResult run() {
      for (ResourceObject primary : primaryResources) {
        state.registerPrimary(primary);
      }

      List<IncludePath> paths = representation.selection().includePaths();
      for (int primaryIndex = 0; primaryIndex < primarySnapshot.size(); primaryIndex++) {
        Object primaryDomain = primarySnapshot.get(primaryIndex);
        JavaType primaryType = primaryTypes.get(primaryIndex);
        for (int pathIndex = 0; pathIndex < paths.size(); pathIndex++) {
          walkPath(primaryDomain, primaryType, paths.get(pathIndex), pathIndex);
        }
      }
      return state.result();
    }

    private void walkPath(
        Object primaryDomain, JavaType primaryType, IncludePath path, int pathIndex) {
      boolean checkOccurrences = referencePaths.getOrDefault(path, Set.of()).contains(primaryType);
      Queue<DomainAtSegment> queue = new ArrayDeque<>();
      queue.add(new DomainAtSegment(primaryDomain, primaryType, 0, true));
      while (!queue.isEmpty()) {
        processSegment(queue.remove(), path, pathIndex, checkOccurrences, queue);
      }
    }

    private void processSegment(
        DomainAtSegment current,
        IncludePath path,
        int pathIndex,
        boolean checkOccurrences,
        Queue<DomainAtSegment> queue) {
      ResourceMapping owner = writer.mappingFor(current.declaredType());
      Set<Object> occurrences = visitedOccurrences(current, owner, pathIndex, checkOccurrences);
      if (occurrences == null) {
        return;
      }
      // Check distinct instances even when a legacy wire-identity visit already owns the output.
      boolean include = current.include() && (checkOccurrences || occurrences.isEmpty());
      if (occurrences.add(current.domain())) {
        followRelationship(current, owner, path, include, queue);
      }
    }

    private void followRelationship(
        DomainAtSegment current,
        ResourceMapping owner,
        IncludePath path,
        boolean include,
        Queue<DomainAtSegment> queue) {
      Object domain = current.domain();
      JavaType declaredType = current.declaredType();

      String segment = path.segments().get(current.segmentIndex());
      String dottedThrough = path.dottedThrough(current.segmentIndex());
      MappingProperty property =
          requireIncludableRelationship(
              owner,
              segment,
              dottedThrough,
              representation.policy().includePolicy(),
              domain.getClass());
      JavaType propertyType = property.type();
      JavaType referenceType = MappingTypeSupport.referenceOccurrenceType(propertyType);
      List<Object> related =
          relatedDomainObjects(
              DomainResourceWriter.readValue(domain, property),
              MappingTypeSupport.isToManyType(MappingTypeSupport.unwrapOptionalType(propertyType)),
              referenceType != null,
              segment,
              dottedThrough);
      int nextSegment = current.segmentIndex() + 1;
      boolean hasNext = nextSegment < path.segments().size();
      if (!include && !hasNext) {
        return;
      }
      ResolvedReference reference = resolveReference(referenceType, property);
      JavaType relatedType =
          resolveRelatedType(declaredType, propertyType, reference, dottedThrough);
      // When the owning resource's fieldset omits this segment, the traversed relationship is
      // absent from its wire representation while inclusion still follows it; resources reached
      // through such an edge legitimately lack inbound linkage in the produced document.
      List<String> ownerFields = representation.fieldsFor(owner.resourceType());
      boolean edgeOmittedByFieldset = ownerFields != null && !ownerFields.contains(segment);
      for (Object relatedDomain : related) {
        if (reference != null && !relatedType.getRawClass().isInstance(relatedDomain)) {
          throw new JsonApiMappingException(
              MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
              relatedDomain.getClass(),
              reference.location(),
              "Resource does not match the declared reference target for include '"
                  + dottedThrough
                  + "'");
        }
        JavaType effectiveType = writer.effectiveType(relatedDomain, relatedType);
        if (include) {
          includeRelated(
              relatedDomain, effectiveType, reference, edgeOmittedByFieldset, dottedThrough);
        }
        if (hasNext) {
          queue.add(new DomainAtSegment(relatedDomain, effectiveType, nextSegment, include));
        }
      }
    }

    private @Nullable Set<Object> visitedOccurrences(
        DomainAtSegment current, ResourceMapping owner, int pathIndex, boolean checkOccurrences) {
      Object domain = current.domain();
      JavaType declaredType = current.declaredType();
      int segment = current.segmentIndex();
      ResourceIdentity identity = null;
      if (current.include()) {
        if (isLenientRoot(domain, owner, segment)) {
          return new HashSet<>();
        }
        identity = state.preferredIdentity(writer.extractIdentifier(domain, owner));
        if (identity == null) {
          return null;
        }
      }
      // A null key identity marks descendants scanned only for materialization; they cannot
      // consume a later output visit, and do not need to resolve a wire identity.
      VisitKey key = new VisitKey(identity, declaredType, pathIndex, segment, checkOccurrences);
      return visited.computeIfAbsent(
          key, ignored -> Collections.newSetFromMap(new IdentityHashMap<>(1)));
    }

    private void includeRelated(
        Object domain,
        JavaType type,
        @Nullable ResolvedReference reference,
        boolean omittedByFieldset,
        String path) {
      ResourceMapping mapping;
      ResourceIdentifier identifier;
      if (reference == null) {
        mapping = writer.mappingFor(type);
        identifier = writer.extractIdentifier(domain, mapping);
      } else {
        mapping =
            writer.materializedReferenceMapping(
                type, reference.type(), reference.mapping(), reference.location());
        identifier = writer.materializedReferenceIdentifier(domain, mapping, reference.location());
      }
      // A related occurrence matching a primary under any id/lid alias is already emitted.
      if (!state.matchesPrimary(identifier)) {
        if (omittedByFieldset) {
          state.addLinkageExemption(identifier);
        }
        state.offerIncluded(writer.toResource(domain, mapping, representation), path);
      }
    }

    /**
     * Returns {@code true} for a create-request primary root carrying no wire identity. Only the
     * traversal roots (segment zero) qualify, and only when the invocation allows identity-less
     * roots; such a root is enqueued exactly once per path, so visit-key dedup is vacuous for it.
     * Present-but-unconvertible identity values still fail through the writer exactly as on the
     * strict path.
     */
    private boolean isLenientRoot(Object domain, ResourceMapping mapping, int segmentIndex) {
      return allowIdentitylessRoots && segmentIndex == 0 && !writer.hasIdentity(domain, mapping);
    }
  }

  /**
   * Normalizes one already-read relationship value into includable domain objects. Related-value
   * failures run before target type resolution so an unsupported to-many container keeps that
   * precedence.
   */
  private static List<Object> relatedDomainObjects(
      @Nullable Object raw, boolean toMany, boolean reference, String segment, String path) {
    Object value = DomainResourceWriter.unwrapOptional(raw);
    if (toMany) {
      if (value == null) {
        return List.of();
      }
      List<@Nullable Object> items = BasicResourceWriter.materializeToMany(value, null);
      List<Object> domainObjects = new ArrayList<>();
      for (Object item : items) {
        Object unwrapped =
            inclusionTarget(
                DomainResourceWriter.unwrapOptional(item),
                reference,
                segment,
                path,
                domainObjects.size());
        if (unwrapped != null && isIncludableDomainObject(unwrapped)) {
          domainObjects.add(unwrapped);
        }
      }
      return domainObjects;
    }
    Object unwrapped = inclusionTarget(value, reference, segment, path, -1);
    if (unwrapped != null && isIncludableDomainObject(unwrapped)) {
      return List.of(unwrapped);
    }
    return List.of();
  }

  private static @Nullable Object inclusionTarget(
      @Nullable Object value, boolean reference, String segment, String path, int index) {
    if (value instanceof RelationshipLinkage<?, ?>(Object target, Object ignored)) {
      value = target;
    }
    if (value == null || (!reference && !(value instanceof ResourceReference.ById<?, ?>))) {
      return value;
    }
    if (value instanceof ResourceReference.Materialized<?, ?>(Object resource)) {
      return resource;
    }
    MappingLocation data = relationshipDataLocation(segment);
    MappingLocation location = index < 0 ? data : data.append(Integer.toString(index));
    if (value instanceof ResourceReference.ById<?, ?>) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED,
          value.getClass(),
          location,
          "Requested include '" + path + "' requires a materialized resource");
    }
    throw new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
        value.getClass(),
        location,
        "Expected a typed resource reference for include '" + path + "'");
  }

  private static MappingLocation relationshipDataLocation(String name) {
    return MappingLocation.of("relationships", name, "data");
  }

  private static boolean isIncludableDomainObject(Object value) {
    return !(value instanceof ResourceIdentifier)
        && !(value instanceof RelationshipData)
        && !(value instanceof RelationshipLinkage<?, ?>);
  }

  private record DomainAtSegment(
      Object domain, JavaType declaredType, int segmentIndex, boolean include) {}

  private record VisitKey(
      @Nullable ResourceIdentity identity,
      JavaType declaredType,
      int pathIndex,
      int segmentIndex,
      boolean checkOccurrences) {}
}
