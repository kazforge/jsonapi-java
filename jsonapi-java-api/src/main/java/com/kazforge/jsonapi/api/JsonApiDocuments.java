package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.mapping.MappedDocument;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Level-1 raw/general JSON:API document operations.
 *
 * <p>Raw document operations stay explicit where inference is unsafe: callers supply the semantic
 * {@link DocumentReadContext} (including the primary-data kind) rather than relying on the facade
 * to guess ambiguous document shapes. Writes validate before emission; the overloads without a
 * context validate as response/other usage under resource-endpoint defaults, while overloads
 * accepting a {@link ValidationContext} validate under that explicit policy, such as relationship
 * endpoints with top-level {@code links.related}. {@link MappedDocument} writes additionally
 * compose sparse-fieldset linkage provenance into validation. Raw create/update request writing
 * stays advanced: ordinary request authoring uses {@link
 * JsonApiResources#writeCreateDocument(Object)} and {@link
 * JsonApiResources#writeUpdateDocument(Object,
 * com.kazforge.jsonapi.core.validation.EndpointIdentity)}.
 */
public interface JsonApiDocuments {

  /** Decodes and validates one document under the given read context. */
  JsonApiDocument read(String json, DocumentReadContext context);

  /** Stream variant of {@link #read(String, DocumentReadContext)}. The stream is not closed. */
  JsonApiDocument read(InputStream json, DocumentReadContext context);

  /** Validates a document as response/other usage, then returns its JSON. */
  String write(JsonApiDocument document);

  /**
   * Validates a document against the given aggregate-validation context, then returns its JSON. Use
   * {@link
   * ValidationContext#withPrimaryDataContext(com.kazforge.jsonapi.core.validation.PrimaryDataContext)}
   * with {@code PrimaryDataContext.RELATIONSHIP} for relationship-endpoint documents, including
   * top-level {@code links.related}.
   *
   * <p>The default implementation explicitly does not support context-aware writes; custom
   * implementations need not change their existing write operations.
   *
   * @throws UnsupportedOperationException when this implementation does not support context-aware
   *     writes
   */
  default String write(JsonApiDocument document, ValidationContext context) {
    throw new UnsupportedOperationException("Context-aware document writes are not supported");
  }

  /**
   * Validates a document as response/other usage, then writes it to the given stream. The stream is
   * not closed.
   */
  void write(JsonApiDocument document, OutputStream out);

  /**
   * Validates a document against the given aggregate-validation context, then writes it to the
   * given stream. The stream is not closed. Use this overload with a context selecting {@code
   * PrimaryDataContext.RELATIONSHIP} for relationship-endpoint documents, including top-level
   * {@code links.related}.
   *
   * <p>The default implementation explicitly does not support context-aware writes; custom
   * implementations need not change their existing write operations.
   *
   * @throws UnsupportedOperationException when this implementation does not support context-aware
   *     writes
   */
  default void write(JsonApiDocument document, ValidationContext context, OutputStream out) {
    throw new UnsupportedOperationException("Context-aware document writes are not supported");
  }

  /**
   * Validates a mapped document as response/other usage against the bound context composed with its
   * sparse-fieldset linkage provenance, then returns its JSON.
   */
  String write(MappedDocument mapped);

  /**
   * Validates a mapped document as response/other usage against the bound context composed with its
   * sparse-fieldset linkage provenance, then writes it to the given stream. The stream is not
   * closed.
   */
  void write(MappedDocument mapped, OutputStream out);
}
