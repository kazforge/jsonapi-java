package com.kazforge.jsonapi.core.validation;

/**
 * The endpoint role that tells validation how to interpret top-level {@code data}.
 *
 * <p>Explicit JSON null can mean either a missing resource or empty to-one linkage. Select the role
 * from the endpoint and express cardinality through the data variant. If using the Jackson codec,
 * select its decoding kind ({@code PrimaryDataKind}) separately.
 */
public enum PrimaryDataContext {
  /** A resource endpoint, including a URL that fetches related resources as resource objects. */
  RESOURCE,
  /**
   * Primary data represents resource linkage returned by or sent to a relationship endpoint:
   * explicit null, a single identifier, or an identifier collection.
   */
  RELATIONSHIP
}
