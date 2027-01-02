package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a property as the linkage ({@code data}) of a JSON:API relationship. The adapter determines
 * whether the relationship is to-one or to-many from the mapped property type. Inclusion, fetching,
 * and cascading are configured separately from this declaration.
 *
 * @see JsonApiRelationshipMeta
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
public @interface JsonApiRelationship {}
