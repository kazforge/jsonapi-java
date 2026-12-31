package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import tools.jackson.databind.JavaType;

/** Resolved cardinality and conversion for a relationship on a read or PATCH target. */
sealed interface ReadRelationshipShape {

  boolean toMany();

  record Direct(boolean toMany) implements ReadRelationshipShape {}

  record Reference(
      boolean toMany, String targetType, Class<?> targetClass, ReferenceBinding binding)
      implements ReadRelationshipShape {}

  @FunctionalInterface
  interface ReferenceBinding {
    Object bind(ResourceIdentifier identifier, int index, boolean wrapped);
  }

  /** Ordinary to-many mappers receive the collection type. Wrapped targets map one ID at a time. */
  record Mapped(boolean toMany, JavaType target, RelationshipLinkageMapper mapper)
      implements ReadRelationshipShape {}

  /** Each occurrence pairs a single target with its own identifier meta. */
  record Wrapped(boolean toMany, JavaType meta, ReadRelationshipShape targetShape)
      implements ReadRelationshipShape {}
}
