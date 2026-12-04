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
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Backend-neutral compound-inclusion semantics: pre-validates include paths and walks domain
 * graphs.
 *
 * <p>This engine knows nothing about a concrete backend. Native type tokens, mapping definitions,
 * property access, declared to-many cardinality, conversion, and selective rendering stay behind
 * {@link InclusionBackend}. Optional unwrap, to-many materialization, relationship-linkage target
 * unwrapping, includable filtering, traversal order, include policy, identity aliasing,
 * deduplication, sparse-fieldset omissions, limits, and diagnostics live here once for every
 * backend.
 *
 * <p>All visit, identity, and included-output state is allocated per {@link #collectIncluded}
 * invocation. The engine instance itself is immutable and safe to share. Included resources are
 * emitted through the backend's fieldset-aware selective write path.
 *
 * @param <T> opaque backend-native type token
 */
public final class CompoundInclusionEngine<T> {

  private static final String INCLUDE_PATH_CONTEXT = " in include path '";
  private static final String INCLUDE = "include";

  private final InclusionBackend<T> backend;

  public CompoundInclusionEngine(InclusionBackend<T> backend) {
    this.backend = Objects.requireNonNull(backend, "backend");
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
      List<T> primaryTypes,
      List<ResourceObject> primaryResources,
      @Nullable T emptyPrimaryType,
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
      List<T> primaryTypes,
      List<ResourceObject> primaryResources,
      @Nullable T emptyPrimaryType,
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

    List<T> validationTypes =
        primaryTypes.isEmpty() && emptyPrimaryType != null
            ? List.of(emptyPrimaryType)
            : primaryTypes;
    List<T> distinctTypes = distinctTypesInOrder(validationTypes);
    Map<IncludePath, Set<T>> referencePaths = preValidate(distinctTypes, representation, null);

    return new Traversal(
            representation,
            primarySnapshot,
            primaryTypes,
            primaryResources,
            allowIdentitylessRoots,
            referencePaths)
        .run();
  }

  private static <T> List<T> distinctTypesInOrder(List<T> primaryTypes) {
    return primaryTypes.stream().distinct().collect(Collectors.toCollection(ArrayList::new));
  }

  /** Checks the paths without instances and returns their distinct mapped target types in order. */
  public Set<T> validateDeclaredPaths(T primaryType, EffectiveRepresentation representation) {
    Set<T> targets = new LinkedHashSet<>();
    preValidate(List.of(primaryType), representation, targets);
    targets.remove(primaryType); // The caller has already checked the primary definition.
    targets.removeIf(type -> {
      Class<?> raw = backend.rawClass(type);
      return raw == ResourceIdentifier.class || RelationshipData.class.isAssignableFrom(raw);
    });
    return targets;
  }

  private Map<IncludePath, Set<T>> preValidate(
      List<T> distinctTypes, EffectiveRepresentation representation, @Nullable Set<T> targets) {
    Map<IncludePath, Set<T>> referencePaths = new HashMap<>();
    for (IncludePath path : representation.selection().includePaths()) {
      if (path.segments().size() > representation.policy().maxIncludeDepth()) {
        Class<?> resourceClass =
            distinctTypes.isEmpty() ? null : backend.rawClass(distinctTypes.getFirst());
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
      for (T resourceType : distinctTypes) {
        if (validatePathAgainstType(path, resourceType, representation, targets)) {
          referencePaths.computeIfAbsent(path, ignored -> new HashSet<>()).add(resourceType);
        }
      }
    }
    return referencePaths;
  }

  private boolean validatePathAgainstType(
      IncludePath path,
      T resourceType,
      EffectiveRepresentation representation,
      @Nullable Set<T> targets) {
    T currentType = resourceType;
    IncludePolicy policy = representation.policy().includePolicy();
    boolean referencePath = false;
    for (int i = 0; i < path.segments().size(); i++) {
      String segment = path.segments().get(i);
      String dottedThrough = path.dottedThrough(i);
      requireIncludableRelationship(currentType, segment, dottedThrough, policy, null);
      referencePath |= backend.referenceRelationship(currentType, segment);
      currentType = backend.relatedType(currentType, segment, dottedThrough);
      if (targets != null) {
        targets.add(currentType);
      }
    }
    return referencePath;
  }

  private String requireIncludableRelationship(
      T ownerType,
      String segment,
      String path,
      IncludePolicy policy,
      @Nullable Class<?> domainClass) {
    String wireType = backend.resourceType(ownerType);
    if (!backend.hasRelationship(ownerType, segment)) {
      throw unknownRelationship(ownerType, wireType, segment, path);
    }
    if (!policy.allows(wireType, segment)) {
      throw JsonApiMappingException.forParameter(
          MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE,
          domainClass == null ? backend.rawClass(ownerType) : domainClass,
          INCLUDE,
          "Include denied for " + wireType + "." + segment + INCLUDE_PATH_CONTEXT + path + "'");
    }
    return wireType;
  }

  private JsonApiMappingException unknownRelationship(
      T ownerType, String resourceType, String segment, String dottedThrough) {
    return JsonApiMappingException.forParameter(
        MappingDiagnostic.INVALID_INCLUDE_PATH,
        backend.rawClass(ownerType),
        INCLUDE,
        "Unknown relationship '"
            + segment
            + "' on "
            + resourceType
            + INCLUDE_PATH_CONTEXT
            + dottedThrough
            + "'");
  }

  private final class Traversal {
    private final EffectiveRepresentation representation;
    private final List<?> primarySnapshot;
    private final List<T> primaryTypes;
    private final List<ResourceObject> primaryResources;
    private final boolean allowIdentitylessRoots;
    private final CompoundInclusionState state;
    private final Map<VisitKey<T>, Set<Object>> visited = new HashMap<>();
    private final Map<IncludePath, Set<T>> referencePaths;

    Traversal(
        EffectiveRepresentation representation,
        List<?> primarySnapshot,
        List<T> primaryTypes,
        List<ResourceObject> primaryResources,
        boolean allowIdentitylessRoots,
        Map<IncludePath, Set<T>> referencePaths) {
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
        T primaryType = primaryTypes.get(primaryIndex);
        for (int pathIndex = 0; pathIndex < paths.size(); pathIndex++) {
          walkPath(primaryDomain, primaryType, paths.get(pathIndex), pathIndex);
        }
      }
      return state.result();
    }

    private void walkPath(Object primaryDomain, T primaryType, IncludePath path, int pathIndex) {
      boolean checkOccurrences = referencePaths.getOrDefault(path, Set.of()).contains(primaryType);
      Queue<DomainAtSegment<T>> queue = new ArrayDeque<>();
      queue.add(new DomainAtSegment<>(primaryDomain, primaryType, 0, true));
      while (!queue.isEmpty()) {
        processSegment(queue.remove(), path, pathIndex, checkOccurrences, queue);
      }
    }

    private void processSegment(
        DomainAtSegment<T> current,
        IncludePath path,
        int pathIndex,
        boolean checkOccurrences,
        Queue<DomainAtSegment<T>> queue) {
      Set<Object> occurrences = visitedOccurrences(current, pathIndex, checkOccurrences);
      if (occurrences == null) {
        return;
      }
      // Check distinct instances even when a legacy wire-identity visit already owns the output.
      boolean include = current.include() && (checkOccurrences || occurrences.isEmpty());
      if (occurrences.add(current.domain())) {
        followRelationship(current, path, include, queue);
      }
    }

    private void followRelationship(
        DomainAtSegment<T> current,
        IncludePath path,
        boolean include,
        Queue<DomainAtSegment<T>> queue) {
      Object domain = current.domain();
      T declaredType = current.declaredType();

      String segment = path.segments().get(current.segmentIndex());
      String dottedThrough = path.dottedThrough(current.segmentIndex());
      String mappedResourceType =
          requireIncludableRelationship(
              declaredType,
              segment,
              dottedThrough,
              representation.policy().includePolicy(),
              domain.getClass());

      boolean referenceRelationship = backend.referenceRelationship(declaredType, segment);
      List<Object> related =
          relatedDomainObjects(
              backend.relationshipValue(domain, declaredType, segment),
              backend.relationshipToMany(declaredType, segment),
              referenceRelationship,
              segment,
              dottedThrough);
      int nextSegment = current.segmentIndex() + 1;
      boolean hasNext = nextSegment < path.segments().size();
      if (!include && !hasNext) {
        return;
      }
      T relatedType = backend.relatedType(declaredType, segment, dottedThrough);
      // When the owning resource's fieldset omits this segment, the traversed relationship is
      // absent from its wire representation while inclusion still follows it; resources reached
      // through such an edge legitimately lack inbound linkage in the produced document.
      List<String> ownerFields = representation.fieldsFor(mappedResourceType);
      boolean edgeOmittedByFieldset = ownerFields != null && !ownerFields.contains(segment);
      for (Object relatedDomain : related) {
        if (referenceRelationship && !backend.rawClass(relatedType).isInstance(relatedDomain)) {
          throw new JsonApiMappingException(
              MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
              relatedDomain.getClass(),
              relationshipDataLocation(segment),
              "Resource does not match the declared reference target for include '"
                  + dottedThrough
                  + "'");
        }
        T effectiveType = backend.effectiveType(relatedDomain, relatedType);
        if (include) {
          ResourceIdentifier identifier =
              referenceRelationship
                  ? backend.relatedIdentifier(relatedDomain, effectiveType, declaredType, segment)
                  : backend.identifier(relatedDomain, effectiveType);
          includeRelated(
              relatedDomain, effectiveType, identifier, edgeOmittedByFieldset, dottedThrough);
        }
        if (hasNext) {
          queue.add(new DomainAtSegment<>(relatedDomain, effectiveType, nextSegment, include));
        }
      }
    }

    private @Nullable Set<Object> visitedOccurrences(
        DomainAtSegment<T> current, int pathIndex, boolean checkOccurrences) {
      Object domain = current.domain();
      T declaredType = current.declaredType();
      int segment = current.segmentIndex();
      ResourceIdentity identity = null;
      if (current.include()) {
        if (isLenientRoot(domain, declaredType, segment)) {
          return new HashSet<>();
        }
        identity = identityOf(domain, declaredType);
        if (identity == null) {
          return null;
        }
      }
      // A null key identity marks descendants scanned only for materialization; they cannot
      // consume a later output visit, and do not need to resolve a wire identity.
      VisitKey<T> key =
          new VisitKey<>(identity, declaredType, pathIndex, segment, checkOccurrences);
      return visited.computeIfAbsent(
          key, ignored -> Collections.newSetFromMap(new IdentityHashMap<>(1)));
    }

    private void includeRelated(
        Object domain,
        T type,
        ResourceIdentifier identifier,
        boolean omittedByFieldset,
        String path) {
      // A related occurrence matching a primary under any id/lid alias is already emitted.
      if (!state.matchesPrimary(identifier)) {
        if (omittedByFieldset) {
          state.addLinkageExemption(identifier);
        }
        state.offerIncluded(backend.render(domain, type, representation), path);
      }
    }

    private @Nullable ResourceIdentity identityOf(Object domain, T declaredType) {
      return state.preferredIdentity(backend.identifier(domain, declaredType));
    }

    /**
     * Returns {@code true} for a create-request primary root carrying no wire identity. Only the
     * traversal roots (segment zero) qualify, and only when the invocation allows identity-less
     * roots; such a root is enqueued exactly once per path, so visit-key dedup is vacuous for it.
     * Present-but-unconvertible identity values still fail through the backend exactly as on the
     * strict path.
     */
    private boolean isLenientRoot(Object domain, T declaredType, int segmentIndex) {
      return allowIdentitylessRoots
          && segmentIndex == 0
          && !backend.hasIdentity(domain, declaredType);
    }
  }

  /**
   * Normalizes one already-read relationship value into includable domain objects. Related-value
   * failures run before {@link InclusionBackend#relatedType} so an unsupported to-many container
   * keeps that precedence.
   */
  private static List<Object> relatedDomainObjects(
      @Nullable Object raw, boolean toMany, boolean reference, String segment, String path) {
    Object value = unwrapOptional(raw);
    if (toMany) {
      if (value == null) {
        return List.of();
      }
      List<@Nullable Object> items = BasicResourceWriter.materializeToMany(value, null);
      List<Object> domainObjects = new ArrayList<>();
      for (Object item : items) {
        Object unwrapped =
            inclusionTarget(unwrapOptional(item), reference, segment, path, domainObjects.size());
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

  private static @Nullable Object unwrapOptional(@Nullable Object value) {
    if (value instanceof Optional<?> optional) {
      return optional.orElse(null);
    }
    return value;
  }

  private record DomainAtSegment<T>(
      Object domain, T declaredType, int segmentIndex, boolean include) {}

  private record VisitKey<T>(
      @Nullable ResourceIdentity identity,
      T declaredType,
      int pathIndex,
      int segmentIndex,
      boolean checkOccurrences) {}
}
