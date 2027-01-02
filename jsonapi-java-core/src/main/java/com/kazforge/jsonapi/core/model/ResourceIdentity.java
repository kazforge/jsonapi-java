package com.kazforge.jsonapi.core.model;

import com.kazforge.jsonapi.core.validation.LocalValidation;

/**
 * A resource key consisting of the identifier kind, resource type and exact identifier value.
 * Keeping these separate avoids collisions when a type or value contains a delimiter.
 *
 * <p>For document-wide {@code id}/{@code lid} alias rules, see {@link
 * com.kazforge.jsonapi.core.aggregate.JsonApiDocumentValidator}.
 */
public record ResourceIdentity(Kind kind, String type, String value) {

  /** The JSON:API identity member represented by {@link #value()}. */
  public enum Kind {
    ID,
    LID
  }

  public ResourceIdentity {
    LocalValidation.requireNonNull(kind, "/resourceIdentity/kind", "kind must not be null");
    LocalValidation.requireNonNull(type, "/resourceIdentity/type", "type must not be null");
    LocalValidation.requireNonNull(value, "/resourceIdentity/value", "value must not be null");
  }

  /** Creates an identity keyed by the resource {@code id}. */
  public static ResourceIdentity ofId(String type, String id) {
    return new ResourceIdentity(Kind.ID, type, id);
  }

  /** Creates an identity keyed by the resource {@code lid}. */
  public static ResourceIdentity ofLid(String type, String lid) {
    return new ResourceIdentity(Kind.LID, type, lid);
  }

  /** Whether this key uses the resource {@code id}. */
  public boolean isId() {
    return kind == Kind.ID;
  }

  /** Whether this key uses the resource {@code lid}. */
  public boolean isLid() {
    return kind == Kind.LID;
  }
}
