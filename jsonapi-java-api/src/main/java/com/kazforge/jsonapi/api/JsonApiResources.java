package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.core.validation.EndpointIdentity;
import com.kazforge.jsonapi.mapping.BoundResource;
import com.kazforge.jsonapi.representation.RepresentationSelection;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes resource documents and prepares create and update requests.
 *
 * <h2>Reads</h2>
 *
 * <p>Reads bind directly to the supplied Java type without a resource-type registry. {@code
 * readOne} and {@code readCreate} require one resource object. {@code readMany} requires a resource
 * array, which may be empty. All three reject null or absent primary data, identifiers, error
 * documents, and the wrong resource shape. The {@code readOneDocument} and {@code readManyDocument}
 * methods add top-level members to the corresponding read result.
 *
 * <p>The complete document is validated before binding, including included-resource identities and
 * full linkage. Relationships bind from their required {@code data} linkage, independently of
 * {@code included}. Included resources are available as core values on the document results.
 *
 * <h2>Writes</h2>
 *
 * <p>Writes map resources, apply configured decoration, validate the mapped document, and encode it
 * as JSON. Methods without {@link ResourceWriteOptions} use {@link
 * ResourceWriteOptions#defaults()}. The create and update writers select core {@code
 * CREATE_REQUEST} and {@code UPDATE_REQUEST} validation, respectively. All update writers accept a
 * null {@code expectedIdentity} to skip the endpoint-identity comparison.
 */
public interface JsonApiResources {

  /** Reads one resource DTO. */
  <T> T readOne(String json, Class<T> type);

  /** Reads one resource DTO from a caller-owned stream. */
  <T> T readOne(InputStream json, Class<T> type);

  /** Reads one resource DTO using its full generic type. */
  Object readOne(String json, Type type);

  /** Reads one resource DTO with a generic type from a caller-owned stream. */
  Object readOne(InputStream json, Type type);

  /**
   * Reads one resource DTO under core {@code CREATE_REQUEST} validation.
   *
   * <p>The primary {@code id} may be absent. A supplied {@code lid} may identify a matching primary
   * self-reference. A create DTO may omit both identity roles. A supplied {@code id} or {@code lid}
   * is validated and binds only to its corresponding mapped property, if declared. The relaxed
   * mapping requirement applies only to create reads.
   */
  <T> T readCreate(String json, Class<T> type);

  /** Reads a create request as in {@link #readCreate(String, Class)} from a caller-owned stream. */
  <T> T readCreate(InputStream json, Class<T> type);

  /**
   * Reads a create request as in {@link #readCreate(String, Class)} using a full generic DTO type.
   */
  Object readCreate(String json, Type type);

  /** Reads a create request with a generic DTO type from a caller-owned stream. */
  Object readCreate(InputStream json, Type type);

  /**
   * Reads a create DTO as in {@link #readCreate(String, Class)} and returns it with request-local
   * {@linkplain BoundResource source lookup}. Source-aware reads are optional.
   *
   * @throws UnsupportedOperationException by default
   */
  default <T> BoundResource<T> readCreateWithSources(String json, Class<T> type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Reads a create DTO with sources from a caller-owned stream.
   *
   * @see #readCreateWithSources(String, Class)
   */
  default <T> BoundResource<T> readCreateWithSources(InputStream json, Class<T> type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Reads a create DTO with sources using its full generic type.
   *
   * @see #readCreateWithSources(String, Class)
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(String json, Type type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Reads a generic create DTO with sources from a caller-owned stream.
   *
   * @see #readCreateWithSources(String, Class)
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(InputStream json, Type type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Reads a create DTO with sources and applies the given ID policy. {@link CreateIdPolicy#REJECT}
   * checks for a supplied primary {@code id} after create-document, shape, and mapped resource-type
   * validation and before identifier conversion or DTO construction. This includes DTOs with
   * neither identity role.
   *
   * <p>By default, {@link CreateIdPolicy#ALLOW} delegates to {@link #readCreateWithSources(String,
   * Class)}. The default rejects other policies before reading input.
   *
   * @throws com.kazforge.jsonapi.diagnostic.JsonApiMappingException with {@link
   *     com.kazforge.jsonapi.diagnostic.MappingDiagnostic#CLIENT_GENERATED_ID_NOT_ALLOWED} at
   *     {@code /id} when a supplied ID is rejected
   * @throws UnsupportedOperationException when attribution or the requested policy is unsupported
   * @throws NullPointerException when {@code idPolicy} is null
   */
  default <T> BoundResource<T> readCreateWithSources(
      String json, Class<T> type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  /**
   * Reads a create DTO with sources and an ID policy from a caller-owned stream.
   *
   * @see #readCreateWithSources(String, Class, CreateIdPolicy)
   */
  default <T> BoundResource<T> readCreateWithSources(
      InputStream json, Class<T> type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  /**
   * Reads a generic create DTO with sources and an ID policy.
   *
   * @see #readCreateWithSources(String, Class, CreateIdPolicy)
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(String json, Type type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  /**
   * Reads a generic create DTO with sources and an ID policy from a caller-owned stream.
   *
   * @see #readCreateWithSources(String, Class, CreateIdPolicy)
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(
      InputStream json, Type type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  private static void requireDefaultCreateIdPolicy(CreateIdPolicy idPolicy) {
    if (Objects.requireNonNull(idPolicy, "idPolicy") != CreateIdPolicy.ALLOW) {
      throw new UnsupportedOperationException("Rejecting client-generated IDs is not supported");
    }
  }

  /** Reads a collection of resource DTOs. */
  <T> List<T> readMany(String json, Class<T> type);

  /** Reads a collection of resource DTOs from a caller-owned stream. */
  <T> List<T> readMany(InputStream json, Class<T> type);

  /** Reads a resource collection. Supply the full generic type of one element. */
  List<Object> readMany(String json, Type type);

  /** Reads a resource collection from a caller-owned stream. Supply the type of one element. */
  List<Object> readMany(InputStream json, Type type);

  /** Reads one resource DTO with its top-level document members. */
  <T> ResourceDocument<T> readOneDocument(String json, Class<T> type);

  /** Reads one resource document from a caller-owned stream. */
  <T> ResourceDocument<T> readOneDocument(InputStream json, Class<T> type);

  /** Reads a collection of resource DTOs with its top-level document members. */
  <T> ResourceCollectionDocument<T> readManyDocument(String json, Class<T> type);

  /** Reads a resource collection document from a caller-owned stream. */
  <T> ResourceCollectionDocument<T> readManyDocument(InputStream json, Class<T> type);

  /**
   * Checks a selection against the configured write mapping and policy without constructing or
   * reading any resources. Supply the fully resolved declared resource type: the element type for a
   * collection, or the unwrapped type for a nullable response.
   *
   * <p>Checks the primary fieldset, include paths, and fieldsets of declared mapped targets along
   * those paths, even when a relationship is empty or omitted by a fieldset. Unreached types and
   * terminal raw linkage have no target fieldset to check. Use the same runtime and selection for
   * the write. Runtime subtypes, values, materialization, conflicts, and counts can still cause a
   * write to fail.
   *
   * @throws UnsupportedOperationException when this implementation does not support validation,
   *     even for an empty selection
   * @throws IllegalArgumentException when the supplied declaration is ambiguous or incomplete
   * @throws com.kazforge.jsonapi.diagnostic.JsonApiMappingException for mapping or selection
   *     failures
   */
  default void validateRepresentation(Type resourceType, RepresentationSelection selection) {
    throw new UnsupportedOperationException("Representation validation is not supported");
  }

  /** Returns JSON for one resource using default options. */
  String writeOne(Object resource);

  /** Returns JSON for one resource using the given options. */
  String writeOne(Object resource, ResourceWriteOptions options);

  /** Writes one resource to a caller-owned stream using default options. */
  void writeOne(Object resource, OutputStream out);

  /** Writes one resource to a caller-owned stream using the given options. */
  void writeOne(Object resource, ResourceWriteOptions options, OutputStream out);

  /**
   * Returns JSON for a nullable resource using default options.
   *
   * @see #writeNullableOne(Object, Type, ResourceWriteOptions)
   */
  default String writeNullableOne(@Nullable Object resource, Type resourceType) {
    return writeNullableOne(resource, resourceType, ResourceWriteOptions.defaults());
  }

  /**
   * Returns JSON for a nullable resource using the given options.
   *
   * <p>Supply the complete declared resource type, including generic arguments, even for a null
   * resource. A present resource must be assignable to that type and follows the ordinary typed
   * write path. A null resource emits explicit {@code "data": null}.
   *
   * <p>Envelope and {@linkplain RepresentationSelection selection} rules apply to both cases. For a
   * null resource, include paths and fieldsets are still checked against the declared primary type.
   * An include request then emits an empty {@code included} array.
   *
   * <p>The overloads without options delegate with default options.
   *
   * @throws UnsupportedOperationException by default for both string and stream writes
   */
  default String writeNullableOne(
      @Nullable Object resource, Type resourceType, ResourceWriteOptions options) {
    throw new UnsupportedOperationException(
        "Typed nullable single-resource writes are not supported");
  }

  /**
   * Writes a nullable resource to a caller-owned stream using default options.
   *
   * @see #writeNullableOne(Object, Type, ResourceWriteOptions)
   */
  default void writeNullableOne(@Nullable Object resource, Type resourceType, OutputStream out) {
    writeNullableOne(resource, resourceType, ResourceWriteOptions.defaults(), out);
  }

  /**
   * Writes a nullable resource to a caller-owned stream using the given options.
   *
   * @see #writeNullableOne(Object, Type, ResourceWriteOptions)
   */
  default void writeNullableOne(
      @Nullable Object resource,
      Type resourceType,
      ResourceWriteOptions options,
      OutputStream out) {
    throw new UnsupportedOperationException(
        "Typed nullable single-resource writes are not supported");
  }

  /** Returns JSON for a resource collection using default options. */
  String writeMany(Iterable<?> resources);

  /** Returns JSON for a resource collection using the given options. */
  String writeMany(Iterable<?> resources, ResourceWriteOptions options);

  /** Writes a resource collection to a caller-owned stream using default options. */
  void writeMany(Iterable<?> resources, OutputStream out);

  /** Writes a resource collection to a caller-owned stream using the given options. */
  void writeMany(Iterable<?> resources, ResourceWriteOptions options, OutputStream out);

  /** Returns JSON for a create request using default options. */
  String writeCreateDocument(Object resource);

  /** Returns JSON for a create request using the given options. */
  String writeCreateDocument(Object resource, ResourceWriteOptions options);

  /** Writes a create request to a caller-owned stream using default options. */
  void writeCreateDocument(Object resource, OutputStream out);

  /** Writes a create request to a caller-owned stream using the given options. */
  void writeCreateDocument(Object resource, ResourceWriteOptions options, OutputStream out);

  /** Returns JSON for an update request using default options. */
  String writeUpdateDocument(Object resource, @Nullable EndpointIdentity expectedIdentity);

  /** Returns JSON for an update request using the given options. */
  String writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, ResourceWriteOptions options);

  /** Writes an update request to a caller-owned stream using default options. */
  void writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, OutputStream out);

  /** Writes an update request to a caller-owned stream using the given options. */
  void writeUpdateDocument(
      Object resource,
      @Nullable EndpointIdentity expectedIdentity,
      ResourceWriteOptions options,
      OutputStream out);
}
