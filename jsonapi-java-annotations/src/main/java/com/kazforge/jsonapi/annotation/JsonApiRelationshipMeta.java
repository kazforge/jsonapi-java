package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a property as the entire JSON:API {@code meta} object of a relationship on the same mapped
 * type. Declare at most one meta property per relationship. Use the same value types as for {@link
 * JsonApiMeta}.
 *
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
public @interface JsonApiRelationshipMeta {

  /**
   * Identifies the target {@link JsonApiRelationship} by its internal Jackson property name. For
   * example, use {@code comments} for a record component named {@code comments}, even if Jackson
   * renames it to {@code article-comments}. The adapter uses the external name to place the meta
   * under that relationship in the document.
   *
   * @return the non-empty internal name of a mapped relationship on the same type
   */
  String relationship();
}
