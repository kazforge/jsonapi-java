package com.kazforge.jsonapi.core.model;

import com.kazforge.jsonapi.core.validation.LocalValidation;
import java.util.List;

/**
 * The value of a present relationship {@code data} member.
 *
 * <ul>
 *   <li>{@link NullLinkage} represents {@code "data": null} (empty to-one).
 *   <li>{@link SingleLinkage} represents one resource identifier.
 *   <li>{@link IdentifierCollectionLinkage} represents an array of identifiers. An empty array
 *       ({@code "data": []}) is empty to-many.
 * </ul>
 *
 * <p>A Java {@code null} in {@link Relationship#data()} omits the member altogether. For the rules
 * that require a present member, see {@link com.kazforge.jsonapi.core.validation.DocumentUsage}.
 */
public sealed interface RelationshipData
    permits RelationshipData.NullLinkage,
        RelationshipData.SingleLinkage,
        RelationshipData.IdentifierCollectionLinkage {

  /** Explicit JSON {@code null}, representing empty to-one linkage. */
  record NullLinkage() implements RelationshipData {
    public static final NullLinkage INSTANCE = new NullLinkage();
  }

  /** To-one linkage containing one required resource identifier. */
  record SingleLinkage(ResourceIdentifier identifier) implements RelationshipData {
    public SingleLinkage {
      LocalValidation.requireNonNull(
          identifier, "/relationships/data", "Linkage identifier must not be null");
    }
  }

  /**
   * To-many linkage. Takes an immutable snapshot of the required list, whose elements must all be
   * non-null.
   */
  record IdentifierCollectionLinkage(List<ResourceIdentifier> identifiers)
      implements RelationshipData {
    public IdentifierCollectionLinkage {
      identifiers = LocalValidation.copyRequiredList(identifiers, "/relationships/data");
    }

    /** Returns present-empty to-many linkage. */
    public static IdentifierCollectionLinkage empty() {
      return new IdentifierCollectionLinkage(List.of());
    }
  }
}
