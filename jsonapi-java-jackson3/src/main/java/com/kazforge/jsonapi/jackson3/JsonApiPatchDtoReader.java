package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.document.PrimaryDataKind;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainPatchDtoBinder;
import com.kazforge.jsonapi.jackson3.internal.mapping.MappingDefinitionCache;
import com.kazforge.jsonapi.jackson3.internal.mapping.MetaBindingModule;
import com.kazforge.jsonapi.jackson3.internal.mapping.PatchPresenceModule;
import com.kazforge.jsonapi.jackson3.internal.mapping.ResourceReferenceModule;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription;
import com.kazforge.jsonapi.mapping.BoundResource;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Binds a resource update directly to an application-defined PATCH DTO. Ordinary reference
 * attributes use Java {@code null} for omission and reject explicit JSON null. Use {@link
 * com.kazforge.jsonapi.patch.PatchPresence} for attributes or relationships that need to
 * distinguish {@code omitted()}, {@code present(value)}, and {@code present(null)}. A {@link
 * com.kazforge.jsonapi.annotation.JsonApiPatchPresence} wrapper can represent the same states. The
 * identifier binds through the configured {@link IdentifierConverter}.
 *
 * <p>Create one with {@link JsonApiJackson3#patchDtoReader(JsonMapper)} or an overload. It can be
 * shared when its identifier converter and linkage mappers support concurrent calls. PATCH presence
 * support is installed on the derived binder mapper.
 *
 * <p>Reads decode resource primary data and validate it for {@link DocumentUsage#UPDATE_REQUEST}.
 * All other validation settings, including the expected endpoint identity, are preserved. Input
 * ownership and codec diagnostics follow {@link JsonApiDocumentReader}. Binding failures raise
 * {@link com.kazforge.jsonapi.diagnostic.JsonApiMappingException} with resource-relative pointers,
 * without a {@code /data} prefix.
 */
public final class JsonApiPatchDtoReader {

  private static final String DTO_TYPE = "dtoType";

  private final JsonApiDocumentReader documentReader;
  private final JsonMapper binderMapper;
  private final DomainPatchDtoBinder binder;

  JsonApiPatchDtoReader(
      JsonMapper base,
      ValidationContext validationContext,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    ValidationContext forced =
        Objects.requireNonNull(validationContext, "validationContext")
            .withDocumentUsage(DocumentUsage.UPDATE_REQUEST);
    DocumentReadContext readContext = DocumentReadContext.of(forced, PrimaryDataKind.RESOURCE);
    this.documentReader = new JsonApiDocumentReader(base, readContext);
    this.binderMapper =
        base.rebuild()
            .addModule(new PatchPresenceModule(base.serializationConfig()))
            .addModule(new MetaBindingModule())
            .addModule(new ResourceReferenceModule())
            .build();
    this.binder =
        new DomainPatchDtoBinder(
            binderMapper,
            identifierConverter,
            new MappingDefinitionCache(binderMapper),
            linkageMappers);
  }

  /** Decodes, validates, and binds the JSON:API update document in the given string. */
  public <T> T readValue(String json, Class<T> dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(json), dtoType);
  }

  /** Decodes, validates, and binds the UTF-8 JSON:API update document in the given bytes. */
  public <T> T readValue(byte[] utf8Json, Class<T> dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(utf8Json), dtoType);
  }

  /**
   * Reads and binds an update from a UTF-8 stream. See {@link
   * JsonApiDocumentReader#readValue(InputStream)} for the input contract.
   */
  public <T> T readValue(InputStream utf8Stream, Class<T> dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(utf8Stream), dtoType);
  }

  /**
   * Reads and binds an update from a parser. See {@link
   * JsonApiDocumentReader#readValue(JsonParser)} for the input contract.
   */
  public <T> T readValue(JsonParser parser, Class<T> dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(parser), dtoType);
  }

  /** Reads and binds an update using the full parameterized type. */
  public Object readValue(String json, JavaType dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(json), dtoType);
  }

  /** Byte-array overload of {@link #readValue(String, JavaType)}. */
  public Object readValue(byte[] utf8Json, JavaType dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(utf8Json), dtoType);
  }

  /** Stream overload of {@link #readValue(String, JavaType)}. */
  public Object readValue(InputStream utf8Stream, JavaType dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(utf8Stream), dtoType);
  }

  /** Parser overload of {@link #readValue(String, JavaType)}. */
  public Object readValue(JsonParser parser, JavaType dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return fromDocument(documentReader.readValue(parser), dtoType);
  }

  /**
   * Binds an already-validated document without re-parsing or re-validating. Requires non-null
   * {@link DocumentData.SingleResource} primary data; other primary-data states throw {@link
   * IllegalArgumentException}.
   */
  public <T> T fromDocument(JsonApiDocument document, Class<T> dtoType) {
    Objects.requireNonNull(dtoType, DTO_TYPE);
    return dtoType.cast(fromDocument(document, binderMapper.constructType(dtoType)));
  }

  /**
   * Binds a parameterized type under the same prevalidated-document contract as {@link
   * #fromDocument(JsonApiDocument, Class)}.
   */
  public Object fromDocument(JsonApiDocument document, JavaType dtoType) {
    Objects.requireNonNull(document, "document");
    Objects.requireNonNull(dtoType, DTO_TYPE);
    DocumentData data = document.data();
    if (!(data instanceof DocumentData.SingleResource(ResourceObject resource))) {
      throw new IllegalArgumentException(
          "fromDocument requires DocumentData.SingleResource primary data");
    }
    return binder.fromResource(resource, dtoType);
  }

  <T> BoundResource<T> readWithSources(String json, Class<T> dtoType) {
    return fromDocumentWithSources(documentReader.readValue(json), dtoType);
  }

  <T> BoundResource<T> readWithSources(InputStream json, Class<T> dtoType) {
    return fromDocumentWithSources(documentReader.readValue(json), dtoType);
  }

  BoundResource<Object> readWithSources(String json, JavaType dtoType) {
    return fromDocumentWithSources(documentReader.readValue(json), dtoType, Object.class);
  }

  BoundResource<Object> readWithSources(InputStream json, JavaType dtoType) {
    return fromDocumentWithSources(documentReader.readValue(json), dtoType, Object.class);
  }

  <T> BoundResource<T> fromDocumentWithSources(JsonApiDocument document, Class<T> dtoType) {
    return fromDocumentWithSources(document, binderMapper.constructType(dtoType), dtoType);
  }

  <T> BoundResource<T> fromDocumentWithSources(
      JsonApiDocument document, JavaType dtoType, Class<T> resultType) {
    Objects.requireNonNull(document, "document");
    Objects.requireNonNull(dtoType, DTO_TYPE);
    if (!(document.data() instanceof DocumentData.SingleResource(ResourceObject resource))) {
      throw new IllegalArgumentException(
          "fromDocument requires DocumentData.SingleResource primary data");
    }
    return binder.fromResourceWithSources(resource, dtoType, resultType);
  }

  Optional<ResourceDescription> describe(JavaType type) {
    return binder.describe(type);
  }
}
