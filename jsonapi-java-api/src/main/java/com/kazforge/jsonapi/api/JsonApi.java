package com.kazforge.jsonapi.api;

/**
 * Entry point for JSON:API operations in client and server applications.
 *
 * <p>Configure the Jackson 3 runtime once, then use these operations to work with documents and
 * DTOs. The application handles transport, persistence, authorization, and controller policy.
 */
public interface JsonApi {

  /** The JSON:API media type without parameters. */
  String MEDIA_TYPE = "application/vnd.api+json";

  /** Ordinary resource reads, writes, and create/update authoring. */
  JsonApiResources resources();

  /** Relationship-linkage document reads and writes. */
  JsonApiRelationships relationships();

  /** Raw/general document operations with explicit semantic context. */
  JsonApiDocuments documents();

  /** Presence-aware PATCH binding: typed DTOs and low-level commands. */
  JsonApiPatches patches();
}
