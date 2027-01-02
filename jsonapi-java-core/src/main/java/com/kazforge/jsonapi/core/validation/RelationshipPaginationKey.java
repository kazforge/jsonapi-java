package com.kazforge.jsonapi.core.validation;

/** Identifies a relationship for pagination hints by its resource type and field name. */
public record RelationshipPaginationKey(String resourceType, String relationshipName) {

  public RelationshipPaginationKey {
    resourceType =
        LocalValidation.requireNonNull(
            resourceType,
            "/relationshipPaginationHints",
            "Pagination key resource type must not be null");
    relationshipName =
        LocalValidation.requireNonNull(
            relationshipName,
            "/relationshipPaginationHints",
            "Pagination key relationship name must not be null");
  }

  public static RelationshipPaginationKey of(String resourceType, String relationshipName) {
    return new RelationshipPaginationKey(resourceType, relationshipName);
  }
}
