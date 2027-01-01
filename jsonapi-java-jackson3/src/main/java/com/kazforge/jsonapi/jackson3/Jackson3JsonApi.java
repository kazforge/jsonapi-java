package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.api.JsonApi;
import com.kazforge.jsonapi.api.JsonApiDocuments;
import com.kazforge.jsonapi.api.JsonApiPatches;
import com.kazforge.jsonapi.api.JsonApiRelationships;
import com.kazforge.jsonapi.api.JsonApiResources;
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.core.validation.PrimaryDataContext;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.document.PrimaryDataKind;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceBinder;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceWriter;
import com.kazforge.jsonapi.jackson3.internal.mapping.MappingDefinitionCache;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.mapping.ResourceDecoratorRegistry;
import com.kazforge.jsonapi.representation.RepresentationPolicy;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Jackson 3 implementation of {@link JsonApi} for applications that read and write JSON:API
 * documents. Reuse one runtime to validate documents, map resources, and bind create and PATCH DTOs
 * with the same configuration.
 *
 * <p>Create it with {@link JsonApiJackson3#jsonApi(JsonMapper)} or {@link
 * JsonApiJackson3#builder(JsonMapper)}. The runtime is immutable and safe to share across threads.
 * If you share it, supply collaborators such as identifier converters, linkage mappers, and
 * decorators that are safe to call concurrently.
 *
 * <p>Pass request-specific settings, such as a representation selection, document envelope, or
 * expected update identity, to the operation. See {@link JsonApiResources}, {@link
 * JsonApiRelationships}, {@link JsonApiDocuments}, and {@link JsonApiPatches} for their respective
 * validation rules and use cases.
 */
public final class Jackson3JsonApi implements JsonApi {

  private final Jackson3JsonApiResources resources;
  private final Jackson3JsonApiRelationships relationships;
  private final Jackson3JsonApiDocuments documents;
  private final Jackson3JsonApiPatches patches;

  Jackson3JsonApi(
      JsonMapper baseMapper,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers,
      RepresentationPolicy representationPolicy,
      ResourceDecoratorRegistry decorators,
      @Nullable JsonApiObject defaultJsonApi) {
    Objects.requireNonNull(baseMapper, "baseMapper");
    Objects.requireNonNull(representationPolicy, "representationPolicy");
    JsonMapper documentMapper = JsonApiJackson3Assembly.documentMapper(baseMapper);
    JsonMapper mappingMapper = JsonApiJackson3Assembly.resourceMappingMapper(baseMapper);
    JsonMapper binderMapper = JsonApiJackson3Assembly.resourceBindingMapper(baseMapper);
    JsonApiResourceMapper resourceMapper =
        new JsonApiResourceMapper(
            new DomainResourceWriter(
                mappingMapper,
                identifierConverter,
                new MappingDefinitionCache(mappingMapper),
                decorators));
    JsonApiResourceBinder resourceBinder =
        new JsonApiResourceBinder(
            binderMapper,
            new DomainResourceBinder(
                binderMapper,
                identifierConverter,
                new MappingDefinitionCache(binderMapper),
                linkageMappers));
    JsonApiDocumentReader resourceReader =
        new JsonApiDocumentReader(baseMapper, DocumentReadContext.resourceDefaults());
    JsonApiDocumentReader createReader =
        new JsonApiDocumentReader(
            baseMapper,
            DocumentReadContext.resourceDefaults()
                .withValidationContext(
                    ValidationContext.defaults().withDocumentUsage(DocumentUsage.CREATE_REQUEST)));
    JsonApiDocumentReader relationshipReader =
        new JsonApiDocumentReader(
            baseMapper,
            DocumentReadContext.of(
                ValidationContext.defaults()
                    .withPrimaryDataContext(PrimaryDataContext.RELATIONSHIP),
                PrimaryDataKind.RESOURCE_IDENTIFIER));
    JsonApiDocumentWriter responseWriter =
        new JsonApiDocumentWriter(documentMapper, ValidationContext.defaults());
    JsonApiDocumentWriter relationshipWriter =
        new JsonApiDocumentWriter(
            documentMapper,
            ValidationContext.defaults().withPrimaryDataContext(PrimaryDataContext.RELATIONSHIP));
    JsonApiDocumentWriter createWriter =
        new JsonApiDocumentWriter(
            documentMapper,
            ValidationContext.defaults().withDocumentUsage(DocumentUsage.CREATE_REQUEST));
    JsonApiPatchCommandReader patchCommandReader =
        new JsonApiPatchCommandReader(
            baseMapper, ValidationContext.defaults(), identifierConverter, linkageMappers);
    JsonApiPatchDtoReader patchDtoReader =
        new JsonApiPatchDtoReader(
            baseMapper, ValidationContext.defaults(), identifierConverter, linkageMappers);
    this.resources =
        new Jackson3JsonApiResources(
            baseMapper,
            new Jackson3JsonApiResources.ResourceConfiguration(
                representationPolicy, defaultJsonApi),
            resourceMapper,
            resourceBinder,
            new Jackson3JsonApiResources.ResourceReaders(resourceReader, createReader),
            responseWriter,
            createWriter);
    this.relationships = new Jackson3JsonApiRelationships(relationshipReader, relationshipWriter);
    this.documents = new Jackson3JsonApiDocuments(baseMapper, responseWriter);
    this.patches = new Jackson3JsonApiPatches(baseMapper, patchCommandReader, patchDtoReader);
  }

  @Override
  public JsonApiResources resources() {
    return resources;
  }

  @Override
  public JsonApiRelationships relationships() {
    return relationships;
  }

  @Override
  public JsonApiDocuments documents() {
    return documents;
  }

  @Override
  public JsonApiPatches patches() {
    return patches;
  }

  /**
   * Describes one resolved DTO or resource type using this runtime's configured reader or writer.
   * Pass the element type for a collection. No instance is created or serialized.
   *
   * <p>All uses support bare typed references. Writes also support direct relationships to mapped
   * resources. Create DTOs may omit identity.
   *
   * <p>Returns empty when the mapping cannot be described as a whole, including local IDs, mapped
   * metadata and untyped linkage. Invalid declarations retain their mapping diagnostics.
   *
   * @param type concrete class or resolved parameterized type
   * @param use binding or writing operation to describe
   * @return an immutable snapshot, or empty for an unsupported mapping
   */
  public Optional<ResourceDescription> describe(Type type, ResourceDescription.Use use) {
    Objects.requireNonNull(type, "type");
    return switch (use) {
      case CREATE_READ -> resources.describeCreate(type);
      case TYPED_PATCH -> patches.describe(type);
      case RESOURCE_WRITE -> resources.describe(type);
    };
  }

  /**
   * Sets defaults shared across requests. By default the runtime uses {@link
   * IdentifierConverter#defaults()} and {@link RepresentationPolicy#defaults()}, with no custom
   * linkage mappers, resource decorators, or default {@code jsonapi} member.
   */
  public static final class Builder {

    private final JsonMapper baseMapper;
    private IdentifierConverter identifierConverter = IdentifierConverter.defaults();
    private Map<Class<?>, RelationshipLinkageMapper> linkageMappers = Map.of();
    private RepresentationPolicy representationPolicy = RepresentationPolicy.defaults();
    private ResourceDecoratorRegistry decorators = ResourceDecoratorRegistry.empty();
    private @Nullable JsonApiObject defaultJsonApi;

    Builder(JsonMapper baseMapper) {
      this.baseMapper = Objects.requireNonNull(baseMapper, "baseMapper");
    }

    /** Uses the given identifier converter for both identity roles. */
    public Builder identifierConverter(IdentifierConverter identifierConverter) {
      this.identifierConverter = Objects.requireNonNull(identifierConverter, "identifierConverter");
      return this;
    }

    /**
     * Registers custom linkage mappers by relationship target class. Copies the map when called.
     */
    public Builder linkageMappers(Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
      Objects.requireNonNull(linkageMappers, "linkageMappers");
      this.linkageMappers = Map.copyOf(linkageMappers);
      return this;
    }

    /**
     * Sets the policy for per-request representation selections on runtime resource writes. Use
     * {@link JsonApiResourceMapper} to supply a policy directly for a mapping operation.
     */
    public Builder representationPolicy(RepresentationPolicy representationPolicy) {
      this.representationPolicy =
          Objects.requireNonNull(representationPolicy, "representationPolicy");
      return this;
    }

    /** Uses the given resource decorator registry for domain writes. */
    public Builder decorators(ResourceDecoratorRegistry decorators) {
      this.decorators = Objects.requireNonNull(decorators, "decorators");
      return this;
    }

    /**
     * Sets the default {@code jsonapi.version} on resource writes that supply no {@code jsonapi}
     * object. A supplied object takes precedence in full. Raw document and minimal linkage writes
     * use their own document members.
     *
     * <p>The version string must be non-null and is preserved as supplied. This setting does not
     * negotiate media type extensions or profiles or control the application's API version.
     */
    public Builder jsonApiVersion(String jsonApiVersion) {
      this.defaultJsonApi =
          JsonApiObject.ofVersion(Objects.requireNonNull(jsonApiVersion, "jsonApiVersion"));
      return this;
    }

    /** Builds an immutable runtime. */
    public Jackson3JsonApi build() {
      return new Jackson3JsonApi(
          baseMapper,
          identifierConverter,
          Map.copyOf(linkageMappers),
          representationPolicy,
          decorators,
          defaultJsonApi);
    }
  }
}
