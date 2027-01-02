package com.kazforge.jsonapi.core.validation;

/**
 * Operation selected by the caller for document validation. Core does not infer it from HTTP.
 *
 * <p>On a {@linkplain PrimaryDataContext#RESOURCE resource endpoint}, both create and update
 * require a single primary resource object. Every relationship supplied on that resource must have
 * a {@code data} member. The create and update rules below apply to resource endpoints.
 * Relationship endpoints use the linkage forms described by {@link
 * PrimaryDataContext#RELATIONSHIP}.
 */
public enum DocumentUsage {
  /**
   * Creates a resource. Only the primary resource may omit {@code id}; its {@code lid} is
   * independent. A linkage identifier without {@code id} is allowed only in that resource's own
   * relationships and only if its {@code type} and {@code lid} match the primary resource. Other
   * identifiers and included resources require {@code id}.
   */
  CREATE_REQUEST,
  /**
   * Updates a resource. The primary resource requires {@code id}. When supplied, the {@link
   * EndpointIdentity} must match its {@code type} and {@code id}.
   */
  UPDATE_REQUEST,
  /** Response or any other document use. */
  RESPONSE_OR_OTHER
}
