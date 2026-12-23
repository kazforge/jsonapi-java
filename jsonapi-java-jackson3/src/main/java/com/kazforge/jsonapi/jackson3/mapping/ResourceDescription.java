package com.kazforge.jsonapi.jackson3.mapping;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Immutable view of one configured mapping before validation, field selection, decoration or
 * inclusion. The resource type and member names are JSON:API wire names. IDs use wire strings. Java
 * type hints, including the optional identifier identity, cannot determine wire kinds, coercion or
 * property-specific serialization.
 */
public record ResourceDescription(
    Use use,
    String resourceType,
    List<Attribute> attributes,
    List<Linkage> relationships,
    @Nullable Identifier identifier) {
  public ResourceDescription {
    attributes = List.copyOf(attributes);
    relationships = List.copyOf(relationships);
  }

  /** Creates a description without resolved identifier metadata. */
  public ResourceDescription(
      Use use, String resourceType, List<Attribute> attributes, List<Linkage> relationships) {
    this(use, resourceType, attributes, relationships, null);
  }

  /** Selects the create reader, typed PATCH binder or resource writer. */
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

  /** Whether the typed PATCH binder permits an explicit null before construction and validation. */
  public enum ExplicitNull {
    REJECTED,
    ACCEPTED,
    UNKNOWN
  }

  /**
   * An attribute with its wire name and logical Java property name. The raw Java hint unwraps the
   * outer PATCH presence wrapper. For PATCH, omission either supplies Java null or is tracked by
   * that wrapper. Other operations leave omission and explicit null unspecified.
   */
  public record Attribute(
      String name,
      String logicalName,
      Class<?> javaHint,
      Omission omission,
      ExplicitNull explicitNull) {}

  /**
   * The mapped persistent identifier property, with its logical Java name and Java type hint. The
   * wire identifier remains a JSON string regardless of this type.
   */
  public record Identifier(String logicalName, Class<?> javaHint) {}

  /**
   * Bare typed linkage has a wire relationship name and a target resource type. Empty linkage is
   * null for one and [] for many. PATCH tracks omission. The optional write target is a class hint
   * for a related resource and does not imply inclusion. The optional target hint is the resolved
   * related resource mapping class for typed linkage; runtime descriptions always supply it, and
   * only the four-argument constructor leaves it null.
   */
  public record Linkage(
      String name,
      String targetType,
      boolean toMany,
      @Nullable Class<?> writeTarget,
      @Nullable Class<?> targetHint) {
    /** Creates linkage without target mapping metadata. */
    public Linkage(String name, String targetType, boolean toMany, @Nullable Class<?> writeTarget) {
      this(name, targetType, toMany, writeTarget, null);
    }
  }
}
