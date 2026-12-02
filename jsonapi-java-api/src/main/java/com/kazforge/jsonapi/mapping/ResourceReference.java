package com.kazforge.jsonapi.mapping;

import java.util.Objects;

/**
 * An opt-in relationship target represented by its persistent ID or by an available resource.
 *
 * <p>In a mapped relationship, {@code T} declares the resource type and {@code I} matches its
 * mapped ID type (boxed for a primitive). Both variants write persistent-ID linkage. Only a {@link
 * Materialized} reference can satisfy an explicit include; the reference never loads a resource.
 * Input mapping produces {@link ById} values from linkage and does not hydrate them from included
 * resources. Use {@link RelationshipLinkage} to carry identifier meta separately.
 *
 * @param <T> the mapped resource type
 * @param <I> the mapped persistent ID type
 */
// The variants expose the type arguments without requiring a common payload accessor.
@SuppressWarnings({"java:S2326", "unused"})
public sealed interface ResourceReference<T, I> {

  /** An identity-only reference with a non-null persistent ID. */
  record ById<T, I>(I id) implements ResourceReference<T, I> {
    public ById {
      Objects.requireNonNull(id, "id");
    }
  }

  /** An available resource whose identity is supplied by its mapping. */
  record Materialized<T, I>(T resource) implements ResourceReference<T, I> {
    public Materialized {
      Objects.requireNonNull(resource, "resource");
    }
  }

  /** Creates an identity-only relationship reference. */
  static <T, I> ResourceReference<T, I> ofId(I id) {
    return new ById<>(id);
  }

  /** Creates a relationship reference to an available resource. */
  static <T, I> ResourceReference<T, I> ofResource(T resource) {
    return new Materialized<>(resource);
  }
}
