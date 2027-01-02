package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a property as the resource's entire JSON:API {@code meta} object. Declare at most one per
 * resource. Use a type that Jackson can map to a JSON object, such as a record, POJO, {@code Map},
 * or {@code Object}. The member in the JSON:API document is always {@code meta}.
 *
 * <p>Declare relationship-level metadata with {@link JsonApiRelationshipMeta}. Use the {@code
 * RelationshipLinkage<T, M>} value for metadata on each linkage identifier. Document-level metadata
 * belongs to the document envelope.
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
public @interface JsonApiMeta {}
