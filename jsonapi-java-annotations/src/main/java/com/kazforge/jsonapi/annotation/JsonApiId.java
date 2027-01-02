package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a property as the JSON:API resource identifier ({@code id}).
 *
 * <p>A Jackson-visible property whose external name is {@code id} takes this role implicitly when
 * it has no explicit role annotation. Use {@code @JsonApiId} when the external name is different.
 * The member in the JSON:API document is always {@code id}.
 *
 * @see JsonApiLocalId
 * @see com.kazforge.jsonapi.annotation
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({
  ElementType.FIELD,
  ElementType.METHOD,
  ElementType.PARAMETER,
  ElementType.RECORD_COMPONENT
})
public @interface JsonApiId {}
