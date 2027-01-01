package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceBinder;
import com.kazforge.jsonapi.jackson3.internal.mapping.MappingDefinitionCache;
import com.kazforge.jsonapi.jackson3.internal.mapping.TypedEnvelopeBinder;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import com.kazforge.jsonapi.mapping.IdentifierConverter;
import com.kazforge.jsonapi.mapping.ResourceTypeRegistry;
import java.io.InputStream;
import java.util.Map;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads documents that may mix resource types into a {@link JsonApiDomainDocument}. The {@link
 * ResourceTypeRegistry} selects the DTO type for each primary or included resource. Relationships
 * still bind from linkage. Identifier primary data and errors do not need DTO registrations.
 *
 * <p>Use {@link JsonApiJackson3#domainDocumentReader(JsonMapper, DocumentReadContext,
 * ResourceTypeRegistry)} or an overload. At construction, the reader checks each registry key
 * against the target's resource type using configured Jackson. A mismatch raises {@link
 * MappingDiagnostic#RESOURCE_TYPE_MISMATCH} without a document location. Missing or invalid mapping
 * metadata retains its original diagnostic. The reader can be shared across threads when the
 * identifier converter and linkage mappers support concurrent calls.
 *
 * <p>The read overloads use the same validation, diagnostics, and input ownership rules as {@link
 * JsonApiDocumentReader}. An unregistered type raises {@link
 * MappingDiagnostic#UNREGISTERED_RESOURCE_TYPE} at the resource's document path. Other binding
 * errors prefix the resource-relative path with {@code /data}, {@code /data/<index>}, or {@code
 * /included/<index>}. If the binder supplies no path, only that prefix is reported.
 */
public final class JsonApiDomainDocumentReader {

  private final JsonApiDocumentReader documentReader;
  private final TypedEnvelopeBinder envelopeBinder;
  private final JsonMapper binderMapper;

  JsonApiDomainDocumentReader(
      JsonMapper base,
      DocumentReadContext context,
      ResourceTypeRegistry registry,
      IdentifierConverter identifierConverter,
      Map<Class<?>, RelationshipLinkageMapper> linkageMappers) {
    this.documentReader = new JsonApiDocumentReader(base, context);
    this.binderMapper = JsonApiJackson3Assembly.resourceBindingMapper(base);
    MappingDefinitionCache metadataAuthority = new MappingDefinitionCache(binderMapper);
    DomainResourceBinder binder =
        new DomainResourceBinder(
            binderMapper, identifierConverter, metadataAuthority, linkageMappers);
    this.envelopeBinder =
        new TypedEnvelopeBinder(registry, binderMapper, metadataAuthority, binder);
  }

  /** Decodes, validates, and binds the JSON:API document in the given string. */
  public JsonApiDomainDocument readValue(String json) {
    return fromDocument(documentReader.readValue(json));
  }

  /** Decodes, validates, and binds the UTF-8 JSON:API document in the given bytes. */
  public JsonApiDomainDocument readValue(byte[] utf8Json) {
    return fromDocument(documentReader.readValue(utf8Json));
  }

  /**
   * Reads and binds a document from a UTF-8 stream using the input contract of {@link
   * JsonApiDocumentReader#readValue(InputStream)}.
   */
  public JsonApiDomainDocument readValue(InputStream utf8Stream) {
    return fromDocument(documentReader.readValue(utf8Stream));
  }

  /**
   * Reads and binds a document from a parser using the input contract of {@link
   * JsonApiDocumentReader#readValue(JsonParser)}.
   */
  public JsonApiDomainDocument readValue(JsonParser parser) {
    return fromDocument(documentReader.readValue(parser));
  }

  /**
   * Binds an already-validated document into a domain envelope; never re-parses or re-validates.
   */
  public JsonApiDomainDocument fromDocument(JsonApiDocument document) {
    return new JsonApiDomainDocument(envelopeBinder.bind(document), binderMapper);
  }
}
