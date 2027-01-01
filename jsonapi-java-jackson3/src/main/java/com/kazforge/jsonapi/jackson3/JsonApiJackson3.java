package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceBinder;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceWriter;
import com.kazforge.jsonapi.jackson3.internal.mapping.MappingDefinitionCache;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.mapping.ResourceDecoratorRegistry;
import com.kazforge.jsonapi.mapping.ResourceTypeRegistry;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates the Jackson 3 runtime and its individual readers, writers, and mappers.
 *
 * <p>Use {@link #jsonApi(JsonMapper)} for application defaults or {@link #builder(JsonMapper)} to
 * configure settings shared across requests. Use the individual factories to work with the document
 * codec or resource mapping separately, or to bind a document containing different resource types.
 *
 * <p>Supply an already-configured {@link JsonMapper}. The factories leave it unchanged. Document
 * readers parse with the supplied mapper. Document writers and resource mapping and binding derive
 * mappers via {@link JsonMapper#rebuild()} to install their own modules or isolate introspection.
 * Readers that also bind resources use the supplied mapper to parse and a derived mapper to bind.
 */
public final class JsonApiJackson3 {

  private static final String CONTEXT = "context";
  private static final String IDENTIFIER_CONVERTER = "identifierConverter";
  private static final String LINKAGE_MAPPERS = "linkageMappers";

  private JsonApiJackson3() {}

  /** Creates the runtime with the defaults listed on {@link Jackson3JsonApi.Builder}. */
  public static Jackson3JsonApi jsonApi(JsonMapper base) {
    Objects.requireNonNull(base, "base");
    return builder(base).build();
  }

  /** Starts configuring a runtime. Pass per-request settings to the runtime's operation methods. */
  public static Jackson3JsonApi.Builder builder(JsonMapper base) {
    Objects.requireNonNull(base, "base");
    return new Jackson3JsonApi.Builder(base);
  }

  /**
   * Creates a {@linkplain #writer(JsonMapper, ValidationContext) document writer} using {@link
   * ValidationContext#defaults()}.
   */
  public static JsonApiDocumentWriter writer(JsonMapper base) {
    return writer(base, ValidationContext.defaults());
  }

  /**
   * Creates a document writer that validates each document with the given context before writing.
   */
  public static JsonApiDocumentWriter writer(JsonMapper base, ValidationContext context) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(context, CONTEXT);
    return new JsonApiDocumentWriter(documentMapper(base), context);
  }

  /** Creates a document reader with the given decoding and validation context. */
  public static JsonApiDocumentReader reader(JsonMapper base, DocumentReadContext context) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(context, CONTEXT);
    return new JsonApiDocumentReader(base, context);
  }

  /**
   * Creates a resource mapper with {@link IdentifierConverter#defaults()} and no decorators.
   *
   * @see #resourceMapper(JsonMapper, IdentifierConverter, ResourceDecoratorRegistry)
   */
  public static JsonApiResourceMapper resourceMapper(JsonMapper base) {
    return resourceMapper(base, IdentifierConverter.defaults());
  }

  /**
   * Creates a resource mapper with the given identifier converter and no decorators.
   *
   * @see #resourceMapper(JsonMapper, IdentifierConverter, ResourceDecoratorRegistry)
   */
  public static JsonApiResourceMapper resourceMapper(
      JsonMapper base, IdentifierConverter identifierConverter) {
    return resourceMapper(base, identifierConverter, ResourceDecoratorRegistry.empty());
  }

  /**
   * Creates a resource mapper with default identifier conversion and the given decorators.
   *
   * @see #resourceMapper(JsonMapper, IdentifierConverter, ResourceDecoratorRegistry)
   */
  public static JsonApiResourceMapper resourceMapper(
      JsonMapper base, ResourceDecoratorRegistry decorators) {
    return resourceMapper(base, IdentifierConverter.defaults(), decorators);
  }

  /**
   * Creates a resource mapper with the given identifier converter and decorators. See {@link
   * com.kazforge.jsonapi.mapping.ResourceDecorator} for which links decorators can add and how to
   * identify a relationship property.
   */
  public static JsonApiResourceMapper resourceMapper(
      JsonMapper base,
      IdentifierConverter identifierConverter,
      ResourceDecoratorRegistry decorators) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(identifierConverter, IDENTIFIER_CONVERTER);
    Objects.requireNonNull(decorators, "decorators");
    JsonMapper derived = JsonApiJackson3Assembly.resourceMappingMapper(base);
    DomainResourceWriter writer =
        new DomainResourceWriter(
            derived, identifierConverter, new MappingDefinitionCache(derived), decorators);
    return new JsonApiResourceMapper(writer);
  }

  /**
   * Creates a DTO binder with default identifier conversion and no custom linkage mappers.
   *
   * @see #resourceBinder(JsonMapper, IdentifierConverter, Map)
   */
  public static JsonApiResourceBinder resourceBinder(JsonMapper base) {
    return resourceBinder(base, IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a DTO binder with the given identifier converter and no custom linkage mappers.
   *
   * @see #resourceBinder(JsonMapper, IdentifierConverter, Map)
   */
  public static JsonApiResourceBinder resourceBinder(
      JsonMapper base, IdentifierConverter identifierConverter) {
    return resourceBinder(base, identifierConverter, Map.of());
  }

  /**
   * Creates a DTO binder with the given identifier converter and a snapshot of the custom linkage
   * mappers keyed by relationship target class.
   */
  public static JsonApiResourceBinder resourceBinder(
      JsonMapper base,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(identifierConverter, IDENTIFIER_CONVERTER);
    Objects.requireNonNull(linkageMappers, LINKAGE_MAPPERS);
    JsonMapper derived = JsonApiJackson3Assembly.resourceBindingMapper(base);
    DomainResourceBinder binder =
        new DomainResourceBinder(
            derived, identifierConverter, new MappingDefinitionCache(derived), linkageMappers);
    return new JsonApiResourceBinder(derived, binder);
  }

  /**
   * Creates a domain document reader with default identifier conversion and no custom linkage
   * mappers.
   *
   * @see #domainDocumentReader(JsonMapper, DocumentReadContext, ResourceTypeRegistry,
   *     IdentifierConverter, Map)
   */
  public static JsonApiDomainDocumentReader domainDocumentReader(
      JsonMapper base, DocumentReadContext context, ResourceTypeRegistry registry) {
    return domainDocumentReader(base, context, registry, IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a domain document reader with the given identifier converter and no custom linkage
   * mappers.
   *
   * @see #domainDocumentReader(JsonMapper, DocumentReadContext, ResourceTypeRegistry,
   *     IdentifierConverter, Map)
   */
  public static JsonApiDomainDocumentReader domainDocumentReader(
      JsonMapper base,
      DocumentReadContext context,
      ResourceTypeRegistry registry,
      IdentifierConverter identifierConverter) {
    return domainDocumentReader(base, context, registry, identifierConverter, Map.of());
  }

  /**
   * Creates a reader that validates using the given context and binds resources to DTOs selected by
   * the registry. The reader copies the custom linkage mapper registrations. See {@link
   * JsonApiDomainDocumentReader} for registry and binding diagnostics.
   */
  public static JsonApiDomainDocumentReader domainDocumentReader(
      JsonMapper base,
      DocumentReadContext context,
      ResourceTypeRegistry registry,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(context, CONTEXT);
    Objects.requireNonNull(registry, "registry");
    Objects.requireNonNull(identifierConverter, IDENTIFIER_CONVERTER);
    Objects.requireNonNull(linkageMappers, LINKAGE_MAPPERS);
    return new JsonApiDomainDocumentReader(
        base, context, registry, identifierConverter, linkageMappers);
  }

  /**
   * Creates a PATCH command reader using {@link ValidationContext#defaults()}, default identifier
   * conversion, and no custom linkage mappers.
   *
   * @see #patchCommandReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchCommandReader patchCommandReader(JsonMapper base) {
    return patchCommandReader(
        base, ValidationContext.defaults(), IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a PATCH command reader with default identifier conversion and no custom linkage
   * mappers.
   *
   * @see #patchCommandReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchCommandReader patchCommandReader(
      JsonMapper base, ValidationContext validationContext) {
    return patchCommandReader(base, validationContext, IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a PATCH command reader with the given identifier converter and no custom linkage
   * mappers.
   *
   * @see #patchCommandReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchCommandReader patchCommandReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter) {
    return patchCommandReader(base, validationContext, identifierConverter, Map.of());
  }

  /**
   * Creates a PATCH command reader with a snapshot of the custom linkage mappers. See {@link
   * JsonApiPatchCommandReader} for the validation context used for reads.
   */
  public static JsonApiPatchCommandReader patchCommandReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(validationContext, CONTEXT);
    Objects.requireNonNull(identifierConverter, IDENTIFIER_CONVERTER);
    Objects.requireNonNull(linkageMappers, LINKAGE_MAPPERS);
    return new JsonApiPatchCommandReader(
        base, validationContext, identifierConverter, linkageMappers);
  }

  /**
   * Creates a typed PATCH DTO reader using {@link ValidationContext#defaults()}, default identifier
   * conversion, and no custom linkage mappers.
   *
   * @see #patchDtoReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchDtoReader patchDtoReader(JsonMapper base) {
    return patchDtoReader(
        base, ValidationContext.defaults(), IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a typed PATCH DTO reader with default identifier conversion and no custom linkage
   * mappers.
   *
   * @see #patchDtoReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchDtoReader patchDtoReader(
      JsonMapper base, ValidationContext validationContext) {
    return patchDtoReader(base, validationContext, IdentifierConverter.defaults(), Map.of());
  }

  /**
   * Creates a typed PATCH DTO reader with the given identifier converter and no custom linkage
   * mappers.
   *
   * @see #patchDtoReader(JsonMapper, ValidationContext, IdentifierConverter, Map)
   */
  public static JsonApiPatchDtoReader patchDtoReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter) {
    return patchDtoReader(base, validationContext, identifierConverter, Map.of());
  }

  /**
   * Creates a typed PATCH DTO reader with a snapshot of the custom linkage mappers. See {@link
   * JsonApiPatchDtoReader} for the validation context used for reads.
   */
  public static JsonApiPatchDtoReader patchDtoReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    Objects.requireNonNull(base, "base");
    Objects.requireNonNull(validationContext, CONTEXT);
    Objects.requireNonNull(identifierConverter, IDENTIFIER_CONVERTER);
    Objects.requireNonNull(linkageMappers, LINKAGE_MAPPERS);
    return new JsonApiPatchDtoReader(base, validationContext, identifierConverter, linkageMappers);
  }

  static JsonMapper documentMapper(JsonMapper base) {
    return JsonApiJackson3Assembly.documentMapper(base);
  }
}
