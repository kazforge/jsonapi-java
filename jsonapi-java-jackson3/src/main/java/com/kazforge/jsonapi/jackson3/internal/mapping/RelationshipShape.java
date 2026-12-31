package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/** Declared write shape. Ordinary targets are validated only for actual domain values. */
sealed interface RelationshipShape {

  boolean toMany();

  record Ordinary(boolean toMany, @Nullable JavaType declaredTarget) implements RelationshipShape {}

  record Reference(boolean toMany, JavaType declaredReference) implements RelationshipShape {}

  record Wrapped(boolean toMany, JavaType meta, RelationshipShape targetShape)
      implements RelationshipShape {}
}
