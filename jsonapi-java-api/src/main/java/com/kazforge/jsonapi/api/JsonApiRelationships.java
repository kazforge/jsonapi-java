package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes relationship-linkage documents.
 *
 * <p>The facet is linkage-only: it expresses to-one, explicit-null, and to-many identifier primary
 * data without domain DTO registration and without hydrating related-resource documents. A to-one
 * read never accepts a collection and a to-many read never accepts one identifier or null;
 * cross-shape states fail instead of coercing. Reads reject {@code attributes}, {@code
 * relationships}, and {@code links} on primary identifiers. Use {@link JsonApiDocuments} for
 * top-level document members, or the advanced adapter API for related-resource handling.
 */
public interface JsonApiRelationships {

  /**
   * Reads a to-one linkage document. Returns the identifier, or {@code null} for explicit {@code
   * data: null} linkage.
   */
  @Nullable ResourceIdentifier readToOne(String json);

  /** Reads to-one linkage as in {@link #readToOne(String)} from a caller-owned stream. */
  @Nullable ResourceIdentifier readToOne(InputStream json);

  /** Reads a to-many linkage document, including the empty collection. */
  List<ResourceIdentifier> readToMany(String json);

  /** Reads to-many linkage from a caller-owned stream. */
  List<ResourceIdentifier> readToMany(InputStream json);

  /**
   * Writes a to-one linkage document and returns its JSON. A {@code null} identifier emits explicit
   * {@code data: null} linkage.
   */
  String writeToOne(@Nullable ResourceIdentifier identifier);

  /**
   * Writes to-one linkage as in {@link #writeToOne(ResourceIdentifier)} to a caller-owned stream.
   */
  void writeToOne(@Nullable ResourceIdentifier identifier, OutputStream out);

  /** Returns JSON for a to-many linkage document. */
  @SuppressWarnings("java:S4968")
  String writeToMany(List<? extends ResourceIdentifier> identifiers);

  /** Writes a to-many linkage document to a caller-owned stream. */
  @SuppressWarnings("java:S4968")
  void writeToMany(List<? extends ResourceIdentifier> identifiers, OutputStream out);
}
