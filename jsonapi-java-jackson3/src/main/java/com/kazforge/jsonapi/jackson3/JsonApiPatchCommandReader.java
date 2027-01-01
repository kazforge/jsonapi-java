package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.document.PrimaryDataKind;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainPatchBinder;
import com.kazforge.jsonapi.jackson3.internal.mapping.MappingDefinitionCache;
import com.kazforge.jsonapi.jackson3.internal.mapping.MetaBindingModule;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.patch.PatchCommand;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a resource update as an immutable {@link PatchCommand}. Use it when you need to inspect or
 * process the supplied mapped attributes and relationships as individual changes. Built-in linkage
 * conversion preserves identifier {@code meta}.
 *
 * <p>Create one with {@link JsonApiJackson3#patchCommandReader(JsonMapper)} or an overload. It can
 * be shared when its identifier converter and linkage mappers support concurrent calls.
 *
 * <p>Reads decode resource primary data and validate it for {@link DocumentUsage#UPDATE_REQUEST}.
 * All other validation settings, including the expected endpoint identity, are preserved. Input
 * ownership and codec diagnostics follow {@link JsonApiDocumentReader}. Binding failures raise
 * {@link com.kazforge.jsonapi.diagnostic.JsonApiMappingException} with resource-relative pointers,
 * without a {@code /data} prefix.
 */
public final class JsonApiPatchCommandReader {

  private static final String RESOURCE_TYPE = "resourceType";

  private final JsonApiDocumentReader documentReader;
  private final JsonMapper binderMapper;
  private final DomainPatchBinder binder;

  JsonApiPatchCommandReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    ValidationContext forced =
        Objects.requireNonNull(validationContext, "validationContext")
            .withDocumentUsage(DocumentUsage.UPDATE_REQUEST);
    DocumentReadContext readContext = DocumentReadContext.of(forced, PrimaryDataKind.RESOURCE);
    this.documentReader = new JsonApiDocumentReader(base, readContext);
    this.binderMapper = base.rebuild().addModule(new MetaBindingModule()).build();
    this.binder =
        new DomainPatchBinder(
            binderMapper,
            identifierConverter,
            new MappingDefinitionCache(binderMapper),
            linkageMappers);
  }

  /** Decodes, validates, and binds the JSON:API update document in the given string. */
  public <T> PatchCommand<T> readValue(String json, Class<T> resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(json), resourceType);
  }

  /** Decodes, validates, and binds the UTF-8 JSON:API update document in the given bytes. */
  public <T> PatchCommand<T> readValue(byte[] utf8Json, Class<T> resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(utf8Json), resourceType);
  }

  /**
   * Reads and binds an update from a UTF-8 stream. See {@link
   * JsonApiDocumentReader#readValue(InputStream)} for the input contract.
   */
  public <T> PatchCommand<T> readValue(InputStream utf8Stream, Class<T> resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(utf8Stream), resourceType);
  }

  /**
   * Reads and binds an update from a parser. See {@link
   * JsonApiDocumentReader#readValue(JsonParser)} for the input contract.
   */
  public <T> PatchCommand<T> readValue(JsonParser parser, Class<T> resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(parser), resourceType);
  }

  /**
   * Reads and binds an update using the full parameterized type. The command reports the raw class
   * via {@link PatchCommand#resourceType()}.
   */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> readValue(String json, JavaType resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(json), resourceType);
  }

  /** Byte-array overload of {@link #readValue(String, JavaType)}. */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> readValue(byte[] utf8Json, JavaType resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(utf8Json), resourceType);
  }

  /** Stream overload of {@link #readValue(String, JavaType)}. */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> readValue(InputStream utf8Stream, JavaType resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(utf8Stream), resourceType);
  }

  /** Parser overload of {@link #readValue(String, JavaType)}. */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> readValue(JsonParser parser, JavaType resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return fromDocument(documentReader.readValue(parser), resourceType);
  }

  /**
   * Binds an already-validated document without re-parsing or re-validating. Requires non-null
   * {@link DocumentData.SingleResource} primary data; other primary-data states throw {@link
   * IllegalArgumentException}.
   */
  @SuppressWarnings("unchecked")
  public <T> PatchCommand<T> fromDocument(JsonApiDocument document, Class<T> resourceType) {
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    return (PatchCommand<T>) fromDocument(document, binderMapper.constructType(resourceType));
  }

  /**
   * Binds a parameterized type under the same prevalidated-document contract as {@link
   * #fromDocument(JsonApiDocument, Class)}. The command reports the raw class via {@link
   * PatchCommand#resourceType()}.
   */
  @SuppressWarnings("java:S1452")
  public PatchCommand<?> fromDocument(JsonApiDocument document, JavaType resourceType) {
    Objects.requireNonNull(document, "document");
    Objects.requireNonNull(resourceType, RESOURCE_TYPE);
    DocumentData data = document.data();
    if (!(data instanceof DocumentData.SingleResource(ResourceObject resource))) {
      throw new IllegalArgumentException(
          "fromDocument requires DocumentData.SingleResource primary data");
    }
    return binder.fromResource(resource, resourceType);
  }
}
