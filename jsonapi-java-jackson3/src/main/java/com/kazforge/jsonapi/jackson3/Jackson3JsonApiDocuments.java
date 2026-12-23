package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.api.JsonApiDocuments;
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.mapping.MappedDocument;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;

/**
 * Jackson 3 Level-1 raw/general JSON:API documents.
 *
 * <p>Reads stay explicit where inference is unsafe: callers supply the semantic read context rather
 * than relying on the facade to guess ambiguous shapes. Writes validate under the resource-endpoint
 * defaults or a caller-supplied validation context; raw create/update request writing stays
 * advanced.
 */
final class Jackson3JsonApiDocuments implements JsonApiDocuments {

  private static final String CONTEXT_PARAM = "context";
  private static final String DOCUMENT_PARAM = "document";

  private final JsonMapper baseMapper;
  private final JsonApiDocumentWriter responseWriter;

  Jackson3JsonApiDocuments(JsonMapper baseMapper, JsonApiDocumentWriter responseWriter) {
    this.baseMapper = Objects.requireNonNull(baseMapper, "baseMapper");
    this.responseWriter = Objects.requireNonNull(responseWriter, "responseWriter");
  }

  @Override
  public JsonApiDocument read(String json, DocumentReadContext context) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(context, CONTEXT_PARAM);
    return new JsonApiDocumentReader(baseMapper, context).readValue(json);
  }

  @Override
  public JsonApiDocument read(InputStream json, DocumentReadContext context) {
    Objects.requireNonNull(json, "json");
    Objects.requireNonNull(context, CONTEXT_PARAM);
    return new JsonApiDocumentReader(baseMapper, context).readValue(json);
  }

  @Override
  public String write(JsonApiDocument document) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    return responseWriter.writeValueAsString(document);
  }

  @Override
  public String write(JsonApiDocument document, ValidationContext context) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    Objects.requireNonNull(context, CONTEXT_PARAM);
    return contextWriter(context).writeValueAsString(document);
  }

  @Override
  public void write(JsonApiDocument document, OutputStream out) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    Objects.requireNonNull(out, "out");
    responseWriter.writeValue(out, document);
  }

  @Override
  public void write(JsonApiDocument document, ValidationContext context, OutputStream out) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    Objects.requireNonNull(context, CONTEXT_PARAM);
    Objects.requireNonNull(out, "out");
    contextWriter(context).writeValue(out, document);
  }

  private JsonApiDocumentWriter contextWriter(ValidationContext context) {
    return new JsonApiDocumentWriter(responseWriter.mapper(), context);
  }

  @Override
  public String write(MappedDocument mapped) {
    Objects.requireNonNull(mapped, "mapped");
    return responseWriter.writeValueAsString(mapped);
  }

  @Override
  public void write(MappedDocument mapped, OutputStream out) {
    Objects.requireNonNull(mapped, "mapped");
    Objects.requireNonNull(out, "out");
    responseWriter.writeValue(out, mapped);
  }
}
