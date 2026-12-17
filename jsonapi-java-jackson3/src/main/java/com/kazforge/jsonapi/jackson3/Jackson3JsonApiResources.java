package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.api.CreateIdPolicy;
import com.kazforge.jsonapi.api.JsonApiResources;
import com.kazforge.jsonapi.api.ResourceCollectionDocument;
import com.kazforge.jsonapi.api.ResourceDocument;
import com.kazforge.jsonapi.api.ResourceWriteOptions;
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.core.validation.EndpointIdentity;
import com.kazforge.jsonapi.document.DocumentEnvelope;
import com.kazforge.jsonapi.jackson3.internal.mapping.PrimaryDataShape;
import com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.BoundResource;
import com.kazforge.jsonapi.mapping.MappedDocument;
import com.kazforge.jsonapi.representation.RepresentationPolicy;
import com.kazforge.jsonapi.representation.RepresentationSelection;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Jackson 3 Level-1 resource operations: strict homogeneous reads, single/collection writes, and
 * create/update authoring.
 *
 * <p>Reads decode and fully validate the document, require the declared primary shape, and bind
 * directly to the caller type without a resource-type registry. Writes map with configured
 * decoration, validate the mapped document, and emit — including sparse-fieldset provenance —
 * without caller choreography.
 */
final class Jackson3JsonApiResources implements JsonApiResources {

  private static final String RESOURCE = "resource";
  private static final String RESOURCE_TYPE = "resourceType";
  private static final String OPTIONS = "options";
  private static final String ID_POLICY = "idPolicy";

  private final JsonMapper baseMapper;
  private final RepresentationPolicy representationPolicy;
  private final JsonApiResourceMapper resourceMapper;
  private final JsonApiResourceBinder resourceBinder;
  private final JsonApiDocumentReader resourceReader;
  private final JsonApiDocumentReader createReader;
  private final JsonApiDocumentWriter responseWriter;
  private final JsonApiDocumentWriter createWriter;
  private final @Nullable JsonApiObject defaultJsonApi;

  Jackson3JsonApiResources(
      JsonMapper baseMapper,
      ResourceConfiguration configuration,
      JsonApiResourceMapper resourceMapper,
      JsonApiResourceBinder resourceBinder,
      ResourceReaders readers,
      JsonApiDocumentWriter responseWriter,
      JsonApiDocumentWriter createWriter) {
    this.baseMapper = Objects.requireNonNull(baseMapper, "baseMapper");
    Objects.requireNonNull(configuration, "configuration");
    this.representationPolicy =
        Objects.requireNonNull(configuration.representationPolicy(), "representationPolicy");
    this.resourceMapper = Objects.requireNonNull(resourceMapper, "resourceMapper");
    this.resourceBinder = Objects.requireNonNull(resourceBinder, "resourceBinder");
    Objects.requireNonNull(readers, "readers");
    this.resourceReader = Objects.requireNonNull(readers.response(), "resourceReader");
    this.createReader = Objects.requireNonNull(readers.create(), "createReader");
    this.responseWriter = Objects.requireNonNull(responseWriter, "responseWriter");
    this.createWriter = Objects.requireNonNull(createWriter, "createWriter");
    this.defaultJsonApi = configuration.defaultJsonApi();
  }

  @Override
  public <T> T readOne(String json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return type.cast(bindSingle(resourceReader.readValue(json), type));
  }

  @Override
  public <T> T readOne(InputStream json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return type.cast(bindSingle(resourceReader.readValue(json), type));
  }

  @Override
  public Object readOne(String json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindSingle(resourceReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public Object readOne(InputStream json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindSingle(resourceReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public <T> T readCreate(String json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return type.cast(bindCreate(createReader.readValue(json), baseMapper.constructType(type)));
  }

  @Override
  public <T> T readCreate(InputStream json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return type.cast(bindCreate(createReader.readValue(json), baseMapper.constructType(type)));
  }

  @Override
  public Object readCreate(String json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCreate(createReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public Object readCreate(InputStream json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCreate(createReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public <T> BoundResource<T> readCreateWithSources(String json, Class<T> type) {
    return readCreateWithSources(json, type, CreateIdPolicy.ALLOW);
  }

  @Override
  public <T> BoundResource<T> readCreateWithSources(InputStream json, Class<T> type) {
    return readCreateWithSources(json, type, CreateIdPolicy.ALLOW);
  }

  @Override
  @SuppressWarnings("java:S1452")
  public BoundResource<?> readCreateWithSources(String json, Type type) {
    return readCreateWithSources(json, type, CreateIdPolicy.ALLOW);
  }

  @Override
  @SuppressWarnings("java:S1452")
  public BoundResource<?> readCreateWithSources(InputStream json, Type type) {
    return readCreateWithSources(json, type, CreateIdPolicy.ALLOW);
  }

  @Override
  public <T> BoundResource<T> readCreateWithSources(
      String json, Class<T> type, CreateIdPolicy idPolicy) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(idPolicy, ID_POLICY);
    return bindCreateWithSources(
        createReader.readValue(json), baseMapper.constructType(type), type, idPolicy);
  }

  @Override
  public <T> BoundResource<T> readCreateWithSources(
      InputStream json, Class<T> type, CreateIdPolicy idPolicy) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(idPolicy, ID_POLICY);
    return bindCreateWithSources(
        createReader.readValue(json), baseMapper.constructType(type), type, idPolicy);
  }

  @Override
  @SuppressWarnings("java:S1452")
  public BoundResource<?> readCreateWithSources(String json, Type type, CreateIdPolicy idPolicy) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(idPolicy, ID_POLICY);
    return bindCreateWithSources(
        createReader.readValue(json), baseMapper.constructType(type), Object.class, idPolicy);
  }

  @Override
  @SuppressWarnings("java:S1452")
  public BoundResource<?> readCreateWithSources(
      InputStream json, Type type, CreateIdPolicy idPolicy) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(idPolicy, ID_POLICY);
    return bindCreateWithSources(
        createReader.readValue(json), baseMapper.constructType(type), Object.class, idPolicy);
  }

  @Override
  public <T> List<T> readMany(String json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCollection(resourceReader.readValue(json), baseMapper.constructType(type), type);
  }

  @Override
  public <T> List<T> readMany(InputStream json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCollection(resourceReader.readValue(json), baseMapper.constructType(type), type);
  }

  @Override
  public List<Object> readMany(String json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCollection(resourceReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public List<Object> readMany(InputStream json, Type type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return bindCollection(resourceReader.readValue(json), baseMapper.constructType(type));
  }

  @Override
  public <T> ResourceDocument<T> readOneDocument(String json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return documentSingle(resourceReader.readValue(json), type);
  }

  @Override
  public <T> ResourceDocument<T> readOneDocument(InputStream json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return documentSingle(resourceReader.readValue(json), type);
  }

  @Override
  public <T> ResourceCollectionDocument<T> readManyDocument(String json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return documentCollection(resourceReader.readValue(json), type);
  }

  @Override
  public <T> ResourceCollectionDocument<T> readManyDocument(InputStream json, Class<T> type) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(type, "type");
    return documentCollection(resourceReader.readValue(json), type);
  }

  @Override
  public void validateRepresentation(Type resourceType, RepresentationSelection selection) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    Objects.requireNonNull(selection, "selection");
    // Jackson resolves variables and wildcards to their bounds, losing the original ambiguity.
    if (resourceType == Object.class || !fullyResolved(resourceType)) {
      throw new IllegalArgumentException(
          "Expected a fully resolved resource type: " + resourceType);
    }
    resourceMapper.validateRepresentation(
        baseMapper.constructType(resourceType), selection, representationPolicy);
  }

  private static boolean fullyResolved(Type type) {
    return switch (type) {
      case Class<?> raw when raw.isArray() -> fullyResolved(raw.componentType());
      case Class<?> raw ->
          raw.getTypeParameters().length == 0 && resolvedOwner(raw, raw.getDeclaringClass());
      case ParameterizedType parameterized
          when parameterized.getRawType() instanceof Class<?> raw ->
          resolvedOwner(raw, parameterized.getOwnerType())
              && Arrays.stream(parameterized.getActualTypeArguments())
                  .allMatch(Jackson3JsonApiResources::fullyResolved);
      case GenericArrayType array -> fullyResolved(array.getGenericComponentType());
      default -> false;
    };
  }

  private static boolean resolvedOwner(Class<?> raw, @Nullable Type owner) {
    return owner == null || Modifier.isStatic(raw.getModifiers()) || fullyResolved(owner);
  }

  @Override
  public String writeOne(Object resource) {
    return writeOne(resource, ResourceWriteOptions.defaults());
  }

  @Override
  public String writeOne(Object resource, ResourceWriteOptions options) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    return responseWriter.writeValueAsString(mappedSingle(resource, options));
  }

  @Override
  public void writeOne(Object resource, OutputStream out) {
    writeOne(resource, ResourceWriteOptions.defaults(), out);
  }

  @Override
  public void writeOne(Object resource, ResourceWriteOptions options, OutputStream out) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    Objects.requireNonNull(out, "out");
    responseWriter.writeValue(out, mappedSingle(resource, options));
  }

  @Override
  public String writeNullableOne(
      @Nullable Object resource, Type resourceType, ResourceWriteOptions options) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    Objects.requireNonNull(options, OPTIONS);
    return responseWriter.writeValueAsString(mappedNullableSingle(resource, resourceType, options));
  }

  @Override
  public void writeNullableOne(
      @Nullable Object resource,
      Type resourceType,
      ResourceWriteOptions options,
      OutputStream out) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    Objects.requireNonNull(options, OPTIONS);
    Objects.requireNonNull(out, "out");
    responseWriter.writeValue(out, mappedNullableSingle(resource, resourceType, options));
  }

  @Override
  public String writeMany(Iterable<?> resources) {
    return writeMany(resources, ResourceWriteOptions.defaults());
  }

  @Override
  public String writeMany(Iterable<?> resources, ResourceWriteOptions options) {
    Objects.requireNonNull(resources, "resources");
    Objects.requireNonNull(options, OPTIONS);
    return responseWriter.writeValueAsString(mappedCollection(resources, options));
  }

  @Override
  public void writeMany(Iterable<?> resources, OutputStream out) {
    writeMany(resources, ResourceWriteOptions.defaults(), out);
  }

  @Override
  public void writeMany(Iterable<?> resources, ResourceWriteOptions options, OutputStream out) {
    Objects.requireNonNull(resources, "resources");
    Objects.requireNonNull(options, OPTIONS);
    Objects.requireNonNull(out, "out");
    responseWriter.writeValue(out, mappedCollection(resources, options));
  }

  @Override
  public String writeCreateDocument(Object resource) {
    return writeCreateDocument(resource, ResourceWriteOptions.defaults());
  }

  @Override
  public String writeCreateDocument(Object resource, ResourceWriteOptions options) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    return createWriter.writeValueAsString(mappedCreate(resource, options));
  }

  @Override
  public void writeCreateDocument(Object resource, OutputStream out) {
    writeCreateDocument(resource, ResourceWriteOptions.defaults(), out);
  }

  @Override
  public void writeCreateDocument(Object resource, ResourceWriteOptions options, OutputStream out) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    Objects.requireNonNull(out, "out");
    createWriter.writeValue(out, mappedCreate(resource, options));
  }

  @Override
  public String writeUpdateDocument(Object resource, @Nullable EndpointIdentity expectedIdentity) {
    Objects.requireNonNull(resource, RESOURCE);
    return updateWriter(expectedIdentity)
        .writeValueAsString(mappedSingle(resource, ResourceWriteOptions.defaults()));
  }

  @Override
  public String writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, ResourceWriteOptions options) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    return updateWriter(expectedIdentity).writeValueAsString(mappedSingle(resource, options));
  }

  @Override
  public void writeUpdateDocument(
      Object resource, @Nullable EndpointIdentity expectedIdentity, OutputStream out) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(out, "out");
    updateWriter(expectedIdentity)
        .writeValue(out, mappedSingle(resource, ResourceWriteOptions.defaults()));
  }

  @Override
  public void writeUpdateDocument(
      Object resource,
      @Nullable EndpointIdentity expectedIdentity,
      ResourceWriteOptions options,
      OutputStream out) {
    Objects.requireNonNull(resource, RESOURCE);
    Objects.requireNonNull(options, OPTIONS);
    Objects.requireNonNull(out, "out");
    updateWriter(expectedIdentity).writeValue(out, mappedSingle(resource, options));
  }

  private Object bindSingle(JsonApiDocument document, Class<?> type) {
    ResourceObject resource = PrimaryDataShape.requireSingleResource(document, type);
    return resourceBinder.fromResource(resource, baseMapper.constructType(type));
  }

  private Object bindSingle(JsonApiDocument document, JavaType javaType) {
    ResourceObject resource =
        PrimaryDataShape.requireSingleResource(document, javaType.getRawClass());
    return resourceBinder.fromResource(resource, javaType);
  }

  private Object bindCreate(JsonApiDocument document, JavaType type) {
    ResourceObject resource = PrimaryDataShape.requireSingleResource(document, type.getRawClass());
    return resourceBinder.fromCreateResource(resource, type);
  }

  private <T> BoundResource<T> bindCreateWithSources(
      JsonApiDocument document, JavaType type, Class<T> resultType, CreateIdPolicy idPolicy) {
    ResourceObject resource = PrimaryDataShape.requireSingleResource(document, type.getRawClass());
    return resourceBinder.fromCreateResourceWithSources(resource, type, resultType, idPolicy);
  }

  private <T> List<T> bindCollection(JsonApiDocument document, JavaType javaType, Class<T> type) {
    List<T> narrowed = bindCollection(document, javaType).stream().map(type::cast).toList();
    return List.copyOf(narrowed);
  }

  private List<Object> bindCollection(JsonApiDocument document, JavaType javaType) {
    List<ResourceObject> resources = PrimaryDataShape.requireResourceCollection(document);
    return List.copyOf(resourceBinder.fromResources(resources, javaType));
  }

  private <T> ResourceDocument<T> documentSingle(JsonApiDocument document, Class<T> type) {
    ResourceObject resource = PrimaryDataShape.requireSingleResource(document, type);
    T bound = type.cast(resourceBinder.fromResource(resource, baseMapper.constructType(type)));
    return new ResourceDocument<>(
        bound, document.meta(), document.links(), document.jsonapi(), document.included());
  }

  private <T> ResourceCollectionDocument<T> documentCollection(
      JsonApiDocument document, Class<T> type) {
    List<T> bound = bindCollection(document, baseMapper.constructType(type), type);
    return new ResourceCollectionDocument<>(
        bound, document.meta(), document.links(), document.jsonapi(), document.included());
  }

  private MappedDocument mappedSingle(Object resource, ResourceWriteOptions options) {
    return resourceMapper.toMappedDocument(
        resource, effectiveEnvelope(options), options.selection(), representationPolicy);
  }

  private MappedDocument mappedNullableSingle(
      @Nullable Object resource, Type resourceType, ResourceWriteOptions options) {
    return resourceMapper.toMappedNullableDocument(
        resource,
        baseMapper.constructType(resourceType),
        effectiveEnvelope(options),
        options.selection(),
        representationPolicy);
  }

  private MappedDocument mappedCreate(Object resource, ResourceWriteOptions options) {
    return resourceMapper.toMappedCreateDocument(
        resource, effectiveEnvelope(options), options.selection(), representationPolicy);
  }

  private MappedDocument mappedCollection(Iterable<?> resources, ResourceWriteOptions options) {
    return resourceMapper.toMappedCollectionDocument(
        resources, effectiveEnvelope(options), options.selection(), representationPolicy);
  }

  private DocumentEnvelope effectiveEnvelope(ResourceWriteOptions options) {
    DocumentEnvelope envelope = options.envelope();
    if (envelope.jsonapi() != null || defaultJsonApi == null) {
      return envelope;
    }
    return envelope.withJsonApi(defaultJsonApi);
  }

  private JsonApiDocumentWriter updateWriter(@Nullable EndpointIdentity expectedIdentity) {
    // Update authoring shares the response writer's codec mapper; only the usage changes.
    return new JsonApiDocumentWriter(
        createWriter.mapper(),
        ValidationContext.defaults()
            .withDocumentUsage(DocumentUsage.UPDATE_REQUEST)
            .withExpectedEndpointIdentity(expectedIdentity));
  }

  record ResourceConfiguration(
      RepresentationPolicy representationPolicy, @Nullable JsonApiObject defaultJsonApi) {}

  record ResourceReaders(JsonApiDocumentReader response, JsonApiDocumentReader create) {}

  Optional<ResourceDescription> describe(Type type) {
    return resourceMapper.describe(baseMapper.constructType(type));
  }

  Optional<ResourceDescription> describeCreate(Type type) {
    return resourceBinder.describeCreate(baseMapper.constructType(type));
  }
}
