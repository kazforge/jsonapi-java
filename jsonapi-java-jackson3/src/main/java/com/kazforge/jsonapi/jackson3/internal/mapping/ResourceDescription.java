package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Experimental snapshot for a resource (create may have no mapped ID). Only typed reference linkage
 * is supported. The ID is a wire string. Java classes are raw hints only. Attribute JSON kinds are
 * unknown because property codecs, coercion and suppression may change the result. Null handling
 * describes the PATCH mapping gate, before construction and validation.
 */
public record ResourceDescription(
    Use use, String resourceType, List<Attribute> attributes, List<Linkage> relationships) {
  public ResourceDescription {
    attributes = List.copyOf(attributes);
    relationships = List.copyOf(relationships);
  }

  public enum Use {
    CREATE_READ,
    TYPED_PATCH,
    RESOURCE_WRITE
  }

  /**
   * Only typed PATCH defines how omission is represented. Create and output depend on the DTO and
   * mapper.
   */
  public enum Omission {
    JAVA_NULL,
    TRACKED,
    UNSPECIFIED
  }

  public enum ExplicitNull {
    REJECTED,
    ACCEPTED,
    UNKNOWN
  }

  public record Attribute(
      String name,
      String logicalName,
      Class<?> javaHint,
      Omission omission,
      ExplicitNull explicitNull) {}

  /**
   * Bare typed linkage carries a persistent string ID. Empty linkage is null for one and [] for
   * many. PATCH tracks omission. The optional write target is a class hint for a related resource
   * and does not imply inclusion.
   */
  public record Linkage(
      String name, String targetType, boolean toMany, @Nullable Class<?> writeTarget) {}
}
