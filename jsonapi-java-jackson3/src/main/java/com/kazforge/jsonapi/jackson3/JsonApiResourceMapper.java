package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.document.DocumentEnvelope;
import com.kazforge.jsonapi.jackson3.internal.mapping.CompoundInclusionEngine;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceWriter;
import com.kazforge.jsonapi.jackson3.internal.mapping.EffectiveRepresentation;
import com.kazforge.jsonapi.jackson3.internal.mapping.IncludedResourcesResult;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.MappedDocument;
import com.kazforge.jsonapi.representation.RepresentationPolicy;
import com.kazforge.jsonapi.representation.RepresentationSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Maps annotated domain objects to JSON:API resource objects and documents. Pass a mapped document
 * to {@link JsonApiDocumentWriter} to validate and serialize it. Use {@link JsonApiResourceBinder}
 * to bind resource objects to DTOs.
 *
 * <p>Create and reuse a mapper with {@link
 * JsonApiJackson3#resourceMapper(tools.jackson.databind.json.JsonMapper)} or its overloads. The
 * mapper is safe to share across threads. Shared mappers require thread-safe identifier converters
 * and {@linkplain com.kazforge.jsonapi.mapping.ResourceDecorator decorators}. See the {@linkplain
 * com.kazforge.jsonapi.jackson3 package documentation} for how configured Jackson properties and
 * JSON:API roles work together. {@code @JsonApiId} maps to {@link ResourceObject#id()} and
 * {@code @JsonApiLocalId} maps to {@link ResourceObject#lid()}.
 *
 * <p>Overloads without a declared type use the concrete runtime class. Pass a {@link JavaType} for
 * a parameterized root such as {@code Container<Thing>} to preserve its type arguments in resource
 * mapping, relationship linkage, and compound inclusion. The inferred form also works for concrete
 * subclasses whose generic superclass bindings Jackson can resolve. If a member requires a type
 * argument missing from a raw root type, mapping fails at that member.
 *
 * <p>Use {@link RepresentationSelection} and {@link RepresentationPolicy} to request and govern
 * inclusion. Mapping relationship linkage alone never adds included resources. Pass {@code null}
 * for the envelope to omit its members. Collection methods consume the supplied iterable once.
 *
 * <p>For sparse fieldsets, use the methods that return {@link MappedDocument}. The result records
 * included resource identities whose linking relationship was removed by a fieldset while inclusion
 * still followed it. The writer uses those exemptions during validation. Overloads that return a
 * plain document reject non-empty fieldset maps with {@link
 * MappingDiagnostic#FIELDSETS_REQUIRE_MAPPED_DOCUMENT}.
 */
public final class JsonApiResourceMapper {

  private static final String SELECTION = "selection";
  private static final String POLICY = "policy";
  private static final String RESOURCES = "resources";
  private static final String RESOURCE = "resource";
  private static final String RESOURCE_TYPE = "resourceType";

  private final DomainResourceWriter writer;
  private final CompoundInclusionEngine inclusionEngine;

  JsonApiResourceMapper(DomainResourceWriter writer) {
    this.writer = Objects.requireNonNull(writer, "writer");
    this.inclusionEngine = new CompoundInclusionEngine(writer);
  }

  void validateRepresentation(
      JavaType resourceType, RepresentationSelection selection, RepresentationPolicy policy) {
    EffectiveRepresentation representation = effectiveRepresentation(selection, policy);
    writer.validateDeclaredResource(resourceType, representation);
    for (JavaType target : inclusionEngine.validateDeclaredPaths(resourceType, representation)) {
      writer.validateDeclaredResource(target, representation);
    }
  }

  /** Maps a domain object using a Jackson type inferred from its concrete runtime class. */
  public ResourceObject toResource(Object resource) {
    return writer.toResource(resource, writer.inferredType(resource));
  }

  /** Maps a domain object using the complete declared Jackson type supplied by the caller. */
  public ResourceObject toResource(Object resource, JavaType resourceType) {
    return writer.toResource(resource, resourceType);
  }

  /** Maps a domain object to a single-resource document without envelope members. */
  public JsonApiDocument toDocument(Object resource) {
    return toDocument(resource, null);
  }

  /** Maps a domain object to a single-resource document with optional envelope members. */
  public JsonApiDocument toDocument(Object resource, @Nullable DocumentEnvelope envelope) {
    JavaType resourceType = writer.inferredType(resource);
    return toDocument(resource, resourceType, envelope);
  }

  /** Maps a domain object to a document using a complete declared type and optional envelope. */
  public JsonApiDocument toDocument(
      Object resource, JavaType resourceType, @Nullable DocumentEnvelope envelope) {
    ResourceObject resourceObject = writer.toResource(resource, resourceType);
    return buildDocument(new DocumentData.SingleResource(resourceObject), envelope, null);
  }

  /** Maps one resource with an optional envelope and requested compound inclusion. */
  public JsonApiDocument toDocument(
      Object resource,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    return toDocument(resource, writer.inferredType(resource), envelope, selection, policy);
  }

  /**
   * Uses the declared type for {@link #toDocument(Object, DocumentEnvelope,
   * RepresentationSelection, RepresentationPolicy)}.
   */
  public JsonApiDocument toDocument(
      Object resource,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    EffectiveRepresentation representation = effectiveRepresentation(selection, policy);
    rejectNonEmptyFieldsets(representation);
    List<Object> snapshot = List.of(resource);
    ResourceObject resourceObject = writer.toResource(resource, resourceType, representation);
    List<ResourceObject> primary = List.of(resourceObject);
    List<ResourceObject> included =
        inclusionEngine
            .collectIncluded(snapshot, List.of(resourceType), primary, null, representation)
            .included();
    return buildDocument(new DocumentData.SingleResource(resourceObject), envelope, included);
  }

  /** Maps one resource with requested inclusion and sparse fieldsets. */
  public MappedDocument toMappedDocument(
      Object resource,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    return toMappedDocument(resource, writer.inferredType(resource), envelope, selection, policy);
  }

  /**
   * Uses the declared type for {@link #toMappedDocument(Object, DocumentEnvelope,
   * RepresentationSelection, RepresentationPolicy)}.
   */
  public MappedDocument toMappedDocument(
      Object resource,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return toMappedDocument(
        resource, resourceType, envelope, effectiveRepresentation(selection, policy));
  }

  /**
   * Maps an optional domain object using a complete declared type. A present resource uses the
   * ordinary typed mapped-document path. An absent resource emits explicit {@link
   * DocumentData.NullData} while the declared type still governs primary fieldset validation and
   * include-path validation, without a resource instance.
   */
  MappedDocument toMappedNullableDocument(
      @Nullable Object resource,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    EffectiveRepresentation representation = effectiveRepresentation(selection, policy);
    if (resource != null) {
      return toMappedDocument(resource, resourceType, envelope, representation);
    }
    writer.validateDeclaredResource(resourceType, representation);
    IncludedResourcesResult includedResult =
        inclusionEngine.collectIncluded(
            List.of(), List.of(), List.of(), resourceType, representation);
    JsonApiDocument document =
        buildDocument(DocumentData.NullData.INSTANCE, envelope, includedResult.included());
    return new MappedDocument(document, includedResult.sparseFieldsetLinkageExemptions());
  }

  private MappedDocument toMappedDocument(
      Object resource,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      EffectiveRepresentation representation) {
    List<Object> snapshot = List.of(resource);
    ResourceObject resourceObject = writer.toResource(resource, resourceType, representation);
    List<ResourceObject> primary = List.of(resourceObject);
    IncludedResourcesResult includedResult =
        inclusionEngine.collectIncluded(
            snapshot, List.of(resourceType), primary, null, representation);
    JsonApiDocument document =
        buildDocument(
            new DocumentData.SingleResource(resourceObject), envelope, includedResult.included());
    return new MappedDocument(document, includedResult.sparseFieldsetLinkageExemptions());
  }

  /**
   * Maps a create request with requested inclusion and sparse fieldsets. The primary resource may
   * omit both {@code id} and {@code lid}, even when inclusion follows a relationship from it.
   * Included resources still require identity, and relationship linkage uses the usual identifier
   * mapping. Write the result with a context for {@link
   * com.kazforge.jsonapi.core.validation.DocumentUsage#CREATE_REQUEST} to apply create validation.
   */
  public MappedDocument toMappedCreateDocument(
      Object resource,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    return toMappedCreateDocument(
        resource, writer.inferredType(resource), envelope, selection, policy);
  }

  /**
   * Uses the declared type for {@link #toMappedCreateDocument(Object, DocumentEnvelope,
   * RepresentationSelection, RepresentationPolicy)}.
   */
  public MappedDocument toMappedCreateDocument(
      Object resource,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    EffectiveRepresentation representation = effectiveRepresentation(selection, policy);
    List<Object> snapshot = List.of(resource);
    ResourceObject resourceObject = writer.toCreateResource(resource, resourceType, representation);
    List<ResourceObject> primary = List.of(resourceObject);
    IncludedResourcesResult includedResult =
        inclusionEngine.collectIncluded(
            snapshot, List.of(resourceType), primary, null, representation, true);
    JsonApiDocument document =
        buildDocument(
            new DocumentData.SingleResource(resourceObject), envelope, includedResult.included());
    return new MappedDocument(document, includedResult.sparseFieldsetLinkageExemptions());
  }

  /** Maps domain objects to a resource-collection document without envelope members. */
  public JsonApiDocument toCollectionDocument(Iterable<?> resources) {
    return toCollectionDocument(resources, null);
  }

  /** Maps domain objects to a resource-collection document with optional envelope members. */
  public JsonApiDocument toCollectionDocument(
      Iterable<?> resources, @Nullable DocumentEnvelope envelope) {
    Objects.requireNonNull(resources, RESOURCES);
    List<Object> snapshot = materialize(resources);
    List<JavaType> resourceTypes = inferredTypes(snapshot);
    return toCollectionDocument(snapshot, resourceTypes, envelope);
  }

  /** Maps a homogeneous collection using a complete declared element type and optional envelope. */
  public JsonApiDocument toCollectionDocument(
      Iterable<?> resources, JavaType resourceType, @Nullable DocumentEnvelope envelope) {
    Objects.requireNonNull(resources, RESOURCES);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    List<Object> snapshot = materialize(resources);
    return toCollectionDocument(
        snapshot, effectiveTypes(snapshot, repeatedType(snapshot.size(), resourceType)), envelope);
  }

  private JsonApiDocument toCollectionDocument(
      List<Object> snapshot, List<JavaType> resourceTypes, @Nullable DocumentEnvelope envelope) {
    List<ResourceObject> resourceObjects = new ArrayList<>(snapshot.size());
    for (int i = 0; i < snapshot.size(); i++) {
      resourceObjects.add(writer.toResource(snapshot.get(i), resourceTypes.get(i)));
    }
    return buildDocument(
        new DocumentData.ResourceCollection(List.copyOf(resourceObjects)), envelope, null);
  }

  /** Maps a collection with an optional envelope and requested compound inclusion. */
  public JsonApiDocument toCollectionDocument(
      Iterable<?> resources,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resources, RESOURCES);
    List<Object> snapshot = materialize(resources);
    return toCollectionDocument(
        snapshot,
        inferredTypes(snapshot),
        envelope,
        effectiveRepresentation(selection, policy),
        null);
  }

  /**
   * Uses the declared element type for {@link #toCollectionDocument(Iterable, DocumentEnvelope,
   * RepresentationSelection, RepresentationPolicy)}.
   */
  public JsonApiDocument toCollectionDocument(
      Iterable<?> resources,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resources, RESOURCES);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    List<Object> snapshot = materialize(resources);
    return toCollectionDocument(
        snapshot,
        effectiveTypes(snapshot, repeatedType(snapshot.size(), resourceType)),
        envelope,
        effectiveRepresentation(selection, policy),
        resourceType);
  }

  private JsonApiDocument toCollectionDocument(
      List<Object> snapshot,
      List<JavaType> resourceTypes,
      @Nullable DocumentEnvelope envelope,
      EffectiveRepresentation representation,
      @Nullable JavaType emptyCollectionType) {
    rejectNonEmptyFieldsets(representation);
    List<ResourceObject> resourceObjects = new ArrayList<>(snapshot.size());
    for (int i = 0; i < snapshot.size(); i++) {
      resourceObjects.add(writer.toResource(snapshot.get(i), resourceTypes.get(i), representation));
    }
    List<ResourceObject> primary = List.copyOf(resourceObjects);
    List<ResourceObject> included =
        inclusionEngine
            .collectIncluded(snapshot, resourceTypes, primary, emptyCollectionType, representation)
            .included();
    return buildDocument(new DocumentData.ResourceCollection(primary), envelope, included);
  }

  /** Maps a collection with requested inclusion and sparse fieldsets. */
  public MappedDocument toMappedCollectionDocument(
      Iterable<?> resources,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resources, RESOURCES);
    List<Object> snapshot = materialize(resources);
    return toMappedCollectionDocument(
        snapshot,
        inferredTypes(snapshot),
        envelope,
        effectiveRepresentation(selection, policy),
        null);
  }

  /**
   * Uses the declared element type for {@link #toMappedCollectionDocument(Iterable,
   * DocumentEnvelope, RepresentationSelection, RepresentationPolicy)}.
   */
  public MappedDocument toMappedCollectionDocument(
      Iterable<?> resources,
      JavaType resourceType,
      @Nullable DocumentEnvelope envelope,
      RepresentationSelection selection,
      RepresentationPolicy policy) {
    Objects.requireNonNull(resources, RESOURCES);
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    List<Object> snapshot = materialize(resources);
    return toMappedCollectionDocument(
        snapshot,
        effectiveTypes(snapshot, repeatedType(snapshot.size(), resourceType)),
        envelope,
        effectiveRepresentation(selection, policy),
        resourceType);
  }

  private MappedDocument toMappedCollectionDocument(
      List<Object> snapshot,
      List<JavaType> resourceTypes,
      @Nullable DocumentEnvelope envelope,
      EffectiveRepresentation representation,
      @Nullable JavaType emptyCollectionType) {
    List<ResourceObject> resourceObjects = new ArrayList<>(snapshot.size());
    for (int i = 0; i < snapshot.size(); i++) {
      resourceObjects.add(writer.toResource(snapshot.get(i), resourceTypes.get(i), representation));
    }
    List<ResourceObject> primary = List.copyOf(resourceObjects);
    IncludedResourcesResult includedResult =
        inclusionEngine.collectIncluded(
            snapshot, resourceTypes, primary, emptyCollectionType, representation);
    JsonApiDocument document =
        buildDocument(
            new DocumentData.ResourceCollection(primary), envelope, includedResult.included());
    return new MappedDocument(document, includedResult.sparseFieldsetLinkageExemptions());
  }

  private static EffectiveRepresentation effectiveRepresentation(
      RepresentationSelection selection, RepresentationPolicy policy) {
    return new EffectiveRepresentation(
        Objects.requireNonNull(selection, SELECTION), Objects.requireNonNull(policy, POLICY));
  }

  private static void rejectNonEmptyFieldsets(EffectiveRepresentation representation) {
    if (!representation.selection().fieldsets().isEmpty()) {
      throw JsonApiMappingException.withoutLocation(
          MappingDiagnostic.FIELDSETS_REQUIRE_MAPPED_DOCUMENT,
          null,
          "Non-empty fieldsets require toMappedDocument / toMappedCollectionDocument; types: "
              + representation.selection().fieldsets().keySet());
    }
  }

  private static List<Object> materialize(Iterable<?> resources) {
    List<Object> snapshot = new ArrayList<>();
    for (Object resource : resources) {
      Objects.requireNonNull(resource, "resource element");
      snapshot.add(resource);
    }
    return List.copyOf(snapshot);
  }

  private List<JavaType> inferredTypes(List<Object> resources) {
    List<JavaType> types = new ArrayList<>(resources.size());
    for (Object resource : resources) {
      types.add(writer.inferredType(resource));
    }
    return List.copyOf(types);
  }

  private List<JavaType> effectiveTypes(List<Object> resources, List<JavaType> declaredTypes) {
    List<JavaType> types = new ArrayList<>(resources.size());
    for (int i = 0; i < resources.size(); i++) {
      types.add(writer.effectiveType(resources.get(i), declaredTypes.get(i)));
    }
    return List.copyOf(types);
  }

  private static List<JavaType> repeatedType(int size, JavaType resourceType) {
    return java.util.Collections.nCopies(size, resourceType);
  }

  private static JsonApiDocument buildDocument(
      DocumentData data,
      @Nullable DocumentEnvelope envelope,
      @Nullable List<ResourceObject> included) {
    if (envelope == null) {
      return new JsonApiDocument(data, null, null, null, null, included, Map.of());
    }
    return new JsonApiDocument(
        data, null, envelope.meta(), envelope.jsonapi(), envelope.links(), included, Map.of());
  }

  Optional<ResourceDescription> describe(JavaType type) {
    return writer.describe(type);
  }
}
