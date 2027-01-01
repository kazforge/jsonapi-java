package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.api.CreateIdPolicy;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceBinder;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.BoundResource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Binds already-validated {@link ResourceObject} values to annotated flat DTOs. Use {@link
 * JsonApiJackson3#resourceBinder(JsonMapper)} or its overloads to create a reusable binder. Pass a
 * {@link JavaType} to keep the type arguments of a parameterized DTO.
 *
 * <p>Jackson constructs the DTO using its configured property rules and value conversion. See the
 * {@linkplain com.kazforge.jsonapi.jackson3 package documentation} for how JSON:API roles are
 * assigned. The binder works with resource objects and leaves JSON parsing and document validation
 * to the reader.
 *
 * <p>Relationships bind from linkage, independently of {@code included}. Built-in linkage supports
 * {@link com.kazforge.jsonapi.core.model.ResourceIdentifier}, including optional, list, set, and
 * array shapes. It preserves identifier {@code meta} and drops additional identifier members. For
 * other target classes register a {@link
 * com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper}. Use {@link
 * com.kazforge.jsonapi.mapping.RelationshipLinkage} to carry application-owned identifier metadata
 * when writing linkage.
 *
 * <p>The binder is safe to share across threads when its custom identifier converter and linkage
 * mappers are safe for concurrent calls. Binding failures raise {@link JsonApiMappingException}
 * with a stable {@link MappingDiagnostic} and a resource-relative path when available.
 */
public final class JsonApiResourceBinder {

  private static final String RESOURCE = "resource";
  private static final String TARGET_TYPE = "targetType";

  private final JsonMapper mapper;
  private final DomainResourceBinder binder;

  JsonApiResourceBinder(JsonMapper mapper, DomainResourceBinder binder) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.binder = Objects.requireNonNull(binder, "binder");
  }

  /** Binds one resource object to the given DTO type. */
  public <T> T fromResource(ResourceObject resource, Class<T> targetType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(targetType, TARGET_TYPE);
    return targetType.cast(binder.fromResource(resource, mapper.constructType(targetType)));
  }

  /** Binds one resource object to the given DTO Java type. */
  public Object fromResource(ResourceObject resource, JavaType targetType) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(targetType, TARGET_TYPE);
    return binder.fromResource(resource, targetType);
  }

  Object fromCreateResource(ResourceObject resource, JavaType targetType) {
    return binder.fromCreateResource(resource, targetType);
  }

  <T> BoundResource<T> fromCreateResourceWithSources(
      ResourceObject resource, JavaType targetType, Class<T> resultType, CreateIdPolicy idPolicy) {
    return binder.fromCreateResourceWithSources(resource, targetType, resultType, idPolicy);
  }

  /**
   * Binds a homogeneous collection of resource objects to DTOs of the given type. Every element's
   * {@code type} must match the target's {@code @JsonApiResource.type()}; heterogeneous lists are
   * out of scope.
   */
  public <T> List<T> fromResources(List<ResourceObject> resources, Class<T> targetType) {
    Objects.requireNonNull(resources, "resources");
    Objects.requireNonNull(targetType, TARGET_TYPE);
    JavaType resolvedType = mapper.constructType(targetType);
    List<T> bound = new ArrayList<>(resources.size());
    for (ResourceObject resource : resources) {
      Objects.requireNonNull(resource, RESOURCE);
      bound.add(targetType.cast(binder.fromResource(resource, resolvedType)));
    }
    return List.copyOf(bound);
  }

  /**
   * Binds a parameterized element type under the same type-matching rules as {@link
   * #fromResources(List, Class)}.
   */
  public List<Object> fromResources(List<ResourceObject> resources, JavaType targetType) {
    Objects.requireNonNull(resources, "resources");
    Objects.requireNonNull(targetType, TARGET_TYPE);
    List<Object> bound = new ArrayList<>(resources.size());
    for (ResourceObject resource : resources) {
      bound.add(fromResource(resource, targetType));
    }
    return List.copyOf(bound);
  }

  Optional<ResourceDescription> describeCreate(JavaType type) {
    return binder.describeCreate(type);
  }
}
