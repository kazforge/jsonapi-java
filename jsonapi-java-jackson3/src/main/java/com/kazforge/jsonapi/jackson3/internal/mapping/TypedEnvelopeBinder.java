package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.mapping.DomainData;
import com.kazforge.jsonapi.mapping.IncludedResources;
import com.kazforge.jsonapi.mapping.ResourceTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the registry against configured resource metadata at construction and binds primary and
 * included resources with document-relative diagnostics and identity indexing.
 */
public final class TypedEnvelopeBinder {

  private final ResourceTypeRegistry registry;
  private final JsonMapper mapper;
  private final DomainResourceBinder resourceBinder;

  public TypedEnvelopeBinder(
      ResourceTypeRegistry registry,
      JsonMapper mapper,
      MappingDefinitionCache metadataAuthority,
      DomainResourceBinder resourceBinder) {
    this.registry = Objects.requireNonNull(registry, "registry");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.resourceBinder = Objects.requireNonNull(resourceBinder, "resourceBinder");
    requireRegistryCoherence(metadataAuthority);
  }

  /**
   * Binds an already-validated document into a domain envelope payload; never re-parses or
   * re-validates.
   */
  public TypedEnvelopeComponents bind(JsonApiDocument document) {
    Objects.requireNonNull(document, "document");
    return new TypedEnvelopeComponents(
        bindData(document.data()),
        document.errors(),
        document.meta(),
        document.jsonapi(),
        document.links(),
        bindIncluded(document.included()),
        document.additionalMembers());
  }

  private void requireRegistryCoherence(MappingDefinitionCache metadataAuthority) {
    for (ResourceTypeRegistry.Registration registered : registry.registrations()) {
      JavaType targetType = mapper.constructType(registered.targetType());
      String configuredType = metadataAuthority.requireResourceTypeName(targetType);
      if (!configuredType.equals(registered.jsonApiType())) {
        Class<?> rawClass = targetType.getRawClass();
        throw JsonApiMappingException.withoutLocation(
            MappingDiagnostic.RESOURCE_TYPE_MISMATCH,
            rawClass,
            "Registered JSON:API type '"
                + registered.jsonApiType()
                + "' for "
                + rawClass.getName()
                + " does not match configured resource type '"
                + configuredType
                + "'");
      }
    }
  }

  private @Nullable DomainData bindData(@Nullable DocumentData data) {
    if (data == null) {
      return null;
    }
    return switch (data) {
      case DocumentData.NullData() -> DomainData.NullData.INSTANCE;
      case DocumentData.SingleResource(ResourceObject resource) ->
          new DomainData.SingleResource(bindResource(resource, MappingLocation.of("data")));
      case DocumentData.ResourceCollection(List<ResourceObject> resources) -> {
        List<Object> bound = new ArrayList<>(resources.size());
        for (int i = 0; i < resources.size(); i++) {
          bound.add(
              bindResource(resources.get(i), MappingLocation.of("data", Integer.toString(i))));
        }
        yield new DomainData.ResourceCollection(bound);
      }
      case DocumentData.SingleIdentifier(ResourceIdentifier identifier) ->
          new DomainData.SingleIdentifier(identifier);
      case DocumentData.IdentifierCollection(List<ResourceIdentifier> identifiers) ->
          new DomainData.IdentifierCollection(identifiers);
    };
  }

  private @Nullable IncludedResources bindIncluded(@Nullable List<ResourceObject> included) {
    if (included == null) {
      return null;
    }
    List<Object> bound = new ArrayList<>(included.size());
    List<Set<ResourceIdentity>> identitiesByPosition = new ArrayList<>(included.size());
    Set<ResourceIdentity> seen = new LinkedHashSet<>();
    for (int i = 0; i < included.size(); i++) {
      ResourceObject resource = included.get(i);
      MappingLocation pointer = MappingLocation.of("included", Integer.toString(i));
      Object dto = bindResource(resource, pointer);
      bound.add(dto);
      Set<ResourceIdentity> identities = new LinkedHashSet<>();
      if (resource.hasId()) {
        ResourceIdentity identity =
            ResourceIdentity.ofId(resource.type(), Objects.requireNonNull(resource.id()));
        putIdentity(seen, identity, pointer);
        identities.add(identity);
      }
      if (resource.hasLid()) {
        ResourceIdentity identity =
            ResourceIdentity.ofLid(resource.type(), Objects.requireNonNull(resource.lid()));
        putIdentity(seen, identity, pointer);
        identities.add(identity);
      }
      identitiesByPosition.add(identities);
    }
    return IncludedResources.of(bound, identitiesByPosition);
  }

  private static void putIdentity(
      Set<ResourceIdentity> seen, ResourceIdentity identity, MappingLocation pointer) {
    if (!seen.add(identity)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.CONFLICTING_INCLUDED_REPRESENTATION,
          null,
          pointer,
          "Duplicate included identity " + identity);
    }
  }

  /**
   * Binds one resource under the given document-relative prefix. Registry misses fail at the prefix
   * itself; binder failures compose structurally: the document prefix joins the binder's
   * resource-relative location ({@code /data/2} + {@code /attributes/title} = {@code
   * /data/2/attributes/title}), and a binder failure without a location reports just the document
   * prefix rather than inventing a member.
   */
  private Object bindResource(ResourceObject resource, MappingLocation documentPrefix) {
    ResourceObject checkedResource = Objects.requireNonNull(resource, "resource");
    ResourceTypeRegistry.Registration registered = registry.resolve(checkedResource.type());
    if (registered == null) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNREGISTERED_RESOURCE_TYPE,
          null,
          documentPrefix,
          "No DTO target registered for JSON:API resource type '" + checkedResource.type() + "'");
    }
    JavaType targetType = mapper.constructType(registered.targetType());
    try {
      return resourceBinder.fromResource(checkedResource, targetType);
    } catch (JsonApiMappingException ex) {
      String message = ex.getMessage() != null ? ex.getMessage() : ex.diagnostic().name();
      MappingLocation relative = ex.location();
      MappingLocation composed =
          relative == null ? documentPrefix : documentPrefix.append(relative);
      throw new JsonApiMappingException(ex.diagnostic(), ex.resourceClass(), composed, message, ex);
    }
  }
}
