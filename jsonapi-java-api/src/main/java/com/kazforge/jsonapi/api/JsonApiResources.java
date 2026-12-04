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
 * Backend-independent Level-1 ordinary resource operations: strict homogeneous reads,
 * single/collection writes, and create/update document authoring. The current Jackson adapters
 * implement these operations through caller-configured Jackson.
 *
 * <p>Reads bind directly to the caller-supplied target type and never require a resource-type
 * registry. {@code readOne} requires primary data that is exactly one resource object; {@code
 * readCreate} requires one resource object validated as a create request; {@code readMany} requires
 * a resource collection. Null, absent, identifier, error, and cross-shape document states are never
 * silently coerced. The {@code Class} overloads cover ordinary DTOs; the {@code Type} overloads
 * cover generic targets whose fidelity genuinely requires a full type. Generic typed-document
 * envelopes and heterogeneous binding remain advanced.
 *
 * <p>Writes coordinate mapping, configured decoration, mapped-document validation, and document
 * emission internally. {@code writeCreateDocument} selects core {@code CREATE_REQUEST} validation
 * and {@code writeUpdateDocument} selects core {@code UPDATE_REQUEST} validation; neither
 * reimplements core rules. Where the caller has expected-identity context for an update, it is
 * supplied explicitly as an {@link EndpointIdentity}. Operation names express JSON:API semantics
 * and encode no HTTP transport.
 *
 * <p>Configured Jackson remains the sole property-naming authority; {@code id} and {@code lid} stay
 * independent roles; ordinary relationships stay linkage-oriented with a present {@code data}
 * member. Failures retain the document-read, core validation, and mapping diagnostic families.
 */
public interface JsonApiResources {

  /** Reads exactly one resource DTO. Requires single-resource primary data. */
  <T> T readOne(String json, Class<T> type);

  /** Stream variant of {@link #readOne(String, Class)}. The stream is not closed. */
  <T> T readOne(InputStream json, Class<T> type);

  /**
   * Reads exactly one resource DTO using a full generic type. The caller ensures {@code type}
   * denotes {@code T}.
   */
  Object readOne(String json, Type type);

  /**
   * Stream variant of {@link #readOne(String, Type)}. The stream is not closed. The caller ensures
   * {@code type} denotes the returned value.
   */
  Object readOne(InputStream json, Type type);

  /**
   * Reads exactly one primary resource DTO using core {@code CREATE_REQUEST} validation. The
   * primary {@code id} may be absent; {@code lid} remains independent and may identify a matching
   * primary self-reference. Supplied primary relationships require {@code data}. The complete
   * document, including included-resource identities and full linkage, is validated before binding;
   * {@code included} is not used to hydrate DTO relationships.
   *
   * <p>Create DTOs may omit both identity roles. A supplied {@code id} or {@code lid} is validated
   * and binds only to its corresponding mapped property, if declared. The relaxed mapping
   * requirement applies only to create reads.
   */
  <T> T readCreate(String json, Class<T> type);

  /** Stream variant of {@link #readCreate(String, Class)}. The stream is not closed. */
  <T> T readCreate(InputStream json, Class<T> type);

  /**
   * Generic-target variant of {@link #readCreate(String, Class)}. The caller ensures {@code type}
   * denotes the returned value.
   */
  Object readCreate(String json, Type type);

  /** Stream variant of {@link #readCreate(String, Type)}. The stream is not closed. */
  Object readCreate(InputStream json, Type type);

  /**
   * Opt-in variant of {@link #readCreate(String, Class)} returning the same binding's DTO and exact
   * request-local source attribution. The default implementation explicitly does not support
   * attribution; custom implementations need not change their existing DTO-only operations.
   *
   * @throws UnsupportedOperationException when this implementation does not support attribution
   */
  default <T> BoundResource<T> readCreateWithSources(String json, Class<T> type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Stream variant of {@link #readCreateWithSources(String, Class)}. The stream is not closed.
   *
   * @throws UnsupportedOperationException when this implementation does not support attribution
   */
  default <T> BoundResource<T> readCreateWithSources(InputStream json, Class<T> type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Generic-target variant of {@link #readCreateWithSources(String, Class)}. A plain {@code Type}
   * cannot recover the result's type argument; callers narrow the DTO themselves.
   *
   * @throws UnsupportedOperationException when this implementation does not support attribution
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(String json, Type type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Stream variant of {@link #readCreateWithSources(String, Type)}. The stream is not closed.
   *
   * @throws UnsupportedOperationException when this implementation does not support attribution
   */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(InputStream json, Type type) {
    throw new UnsupportedOperationException("Create binding source attribution is not supported");
  }

  /**
   * Applies a primary ID policy to {@link #readCreateWithSources(String, Class)}. With {@link
   * CreateIdPolicy#REJECT}, a supplied primary {@code id} fails after create-document, shape, and
   * mapped resource-type validation but before identifier conversion or DTO construction. This
   * check also applies to DTOs with no identity roles. A validated {@code lid} remains unbound if
   * the DTO has no local-ID role.
   *
   * <p>The default delegates {@link CreateIdPolicy#ALLOW} to the existing source-aware read.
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
   * Stream variant of {@link #readCreateWithSources(String, Class, CreateIdPolicy)}. The stream
   * remains open; the default rejects an unsupported policy without reading from it.
   */
  default <T> BoundResource<T> readCreateWithSources(
      InputStream json, Class<T> type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  /** Generic-target variant of {@link #readCreateWithSources(String, Class, CreateIdPolicy)}. */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readCreateWithSources(String json, Type type, CreateIdPolicy idPolicy) {
    requireDefaultCreateIdPolicy(idPolicy);
    return readCreateWithSources(json, type);
  }

  /**
   * Generic-target variant of {@link #readCreateWithSources(InputStream, Class, CreateIdPolicy)}.
   * The stream is not closed.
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

  /**
   * Reads a resource collection. Requires collection primary data; never coerces one resource,
   * null, identifiers, or absent data into a collection.
   */
  <T> List<T> readMany(String json, Class<T> type);

  /** Stream variant of {@link #readMany(String, Class)}. The stream is not closed. */
  <T> List<T> readMany(InputStream json, Class<T> type);

  /**
   * Reads a resource collection using a full generic element type. The caller ensures {@code type}
   * denotes the collection element type.
   */
  List<Object> readMany(String json, Type type);

  /**
   * Stream variant of {@link #readMany(String, Type)}. The stream is not closed. The caller ensures
   * {@code type} denotes the collection element type.
   */
  List<Object> readMany(InputStream json, Type type);

  /**
   * Reads one resource DTO together with top-level document state. Requires single-resource primary
   * data.
   */
  <T> ResourceDocument<T> readOneDocument(String json, Class<T> type);

  /** Stream variant of {@link #readOneDocument(String, Class)}. The stream is not closed. */
  <T> ResourceDocument<T> readOneDocument(InputStream json, Class<T> type);

  /**
   * Reads a resource collection together with top-level document state. Requires collection primary
   * data.
   */
  <T> ResourceCollectionDocument<T> readManyDocument(String json, Class<T> type);

  /** Stream variant of {@link #readManyDocument(String, Class)}. The stream is not closed. */
  <T> ResourceCollectionDocument<T> readManyDocument(InputStream json, Class<T> type);

  /**
   * Validates a selection against the configured write mapping and policy without constructing or
   * reading any resources. Supply the fully resolved declared response resource type (the element
   * type for a collection, or the unwrapped type for a nullable response).
   *
   * <p>Checks the primary fieldset, include paths and fieldsets of declared mapped targets along
   * those paths, even when a relationship is empty or omitted by a fieldset. Unreached types and
   * terminal raw linkage have no target fieldset to validate. Use the same runtime and selection
   * for the write; runtime subtypes, values, materialization, conflicts and counts can still cause
   * a write to fail.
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

  /** Writes one resource with default options and returns the JSON document. */
  String writeOne(Object resource);

  /** Writes one resource with the given options and returns the JSON document. */
  String writeOne(Object resource, ResourceWriteOptions options);

  /** Writes one resource with default options to the given stream. The stream is not closed. */
  void writeOne(Object resource, OutputStream out);

  /** Writes one resource with the given options to the given stream. The stream is not closed. */
  void writeOne(Object resource, ResourceWriteOptions options, OutputStream out);

  /**
   * Writes one optional resource with default options and returns the JSON document.
   *
   * <p>A null {@code resource} emits explicit {@code "data": null}; it never omits {@code data} or
   * coerces the result to another shape. {@code resourceType} is mandatory and denotes the complete
   * declared Java resource type, including generic arguments, even when {@code resource} is null. A
   * present resource must be assignable to that type and is written through the ordinary typed
   * document path.
   *
   * @throws UnsupportedOperationException when this implementation does not support nullable writes
   */
  default String writeNullableOne(@Nullable Object resource, Type resourceType) {
    return writeNullableOne(resource, resourceType, ResourceWriteOptions.defaults());
  }

  /**
   * Writes one optional resource with the given options and returns the JSON document.
   *
   * <p>Envelope, inclusion, and sparse-fieldset semantics match {@link #writeOne(Object,
   * ResourceWriteOptions)}. An explicit include request produces {@code "included": []} when the
   * resource is absent, while an omitted include request leaves {@code included} absent. Fieldset
   * entries and include paths are validated against the declared primary type even when the
   * resource is null.
   *
   * @throws UnsupportedOperationException when this implementation does not support nullable writes
   */
  default String writeNullableOne(
      @Nullable Object resource, Type resourceType, ResourceWriteOptions options) {
    throw new UnsupportedOperationException(
        "Typed nullable single-resource writes are not supported");
  }

  /**
   * Writes one optional resource with default options to the given stream. The stream is not
   * closed.
   *
   * @throws UnsupportedOperationException when this implementation does not support nullable writes
   */
  default void writeNullableOne(@Nullable Object resource, Type resourceType, OutputStream out) {
    writeNullableOne(resource, resourceType, ResourceWriteOptions.defaults(), out);
  }

  /**
   * Writes one optional resource with the given options to the given stream. The stream is not
   * closed.
   *
   * @throws UnsupportedOperationException when this implementation does not support nullable writes
   */
  default void writeNullableOne(
      @Nullable Object resource,
      Type resourceType,
      ResourceWriteOptions options,
      OutputStream out) {
    throw new UnsupportedOperationException(
        "Typed nullable single-resource writes are not supported");
  }

  /** Writes a resource collection with default options and returns the JSON document. */
  String writeMany(Iterable<?> resources);

  /** Writes a resource collection with the given options and returns the JSON document. */
  String writeMany(Iterable<?> resources, ResourceWriteOptions options);

  /**
   * Writes a resource collection with default options to the given stream. The stream is not
   * closed.
   */
  void writeMany(Iterable<?> resources, OutputStream out);

  /**
   * Writes a resource collection with the given options to the given stream. The stream is not
   * closed.
   */
  void writeMany(Iterable<?> resources, ResourceWriteOptions options, OutputStream out);

  /**
   * Authors a create-request document for one resource with default options and returns its JSON.
   * Selects core {@code CREATE_REQUEST} validation.
   */
  String writeCreateDocument(Object resource);

  /**
   * Authors a create-request document for one resource with the given options and returns its JSON.
   * Selects core {@code CREATE_REQUEST} validation.
   */
  String writeCreateDocument(Object resource, ResourceWriteOptions options);

  /**
   * Authors a create-request document for one resource with default options to the given stream.
   * The stream is not closed. Selects core {@code CREATE_REQUEST} validation.
   */
  void writeCreateDocument(Object resource, OutputStream out);

  /**
   * Authors a create-request document for one resource with the given options to the given stream.
   * The stream is not closed. Selects core {@code CREATE_REQUEST} validation.
   */
  void writeCreateDocument(Object resource, ResourceWriteOptions options, OutputStream out);

  /**
   * Authors an update-request document for one resource with default options and returns its JSON.
   * Selects core {@code UPDATE_REQUEST} validation. A null {@code expectedIdentity} disables the
   * endpoint-identity comparison.
   */
  String writeUpdateDocument(Object resource, @Nullable EndpointIdentity expectedIdentity);

  /**
   * Authors an update-request document for one resource with the given options and returns its
   * JSON. Selects core {@code UPDATE_REQUEST} validation. A null {@code expectedIdentity} disables
   * the endpoint-identity comparison.
   */
  String writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, ResourceWriteOptions options);

  /**
   * Authors an update-request document for one resource with default options to the given stream.
   * The stream is not closed. Selects core {@code UPDATE_REQUEST} validation. A null {@code
   * expectedIdentity} disables the endpoint-identity comparison.
   */
  void writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, OutputStream out);

  /**
   * Authors an update-request document for one resource with the given options to the given stream.
   * The stream is not closed. Selects core {@code UPDATE_REQUEST} validation. A null {@code
   * expectedIdentity} disables the endpoint-identity comparison.
   */
  void writeUpdateDocument(
      Object resource,
      @Nullable EndpointIdentity expectedIdentity,
      ResourceWriteOptions options,
      OutputStream out);
}
