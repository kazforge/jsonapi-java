package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a property as the JSON:API local identifier ({@code lid}), for identifying a resource
 * within a document. Declare this role explicitly, even if the Jackson property name is {@code
 * lid}. The member in the JSON:API document is always {@code lid}.
 *
 * <p>A type may declare at most one property for each identity role, on separate properties. {@link
 * JsonApiId id} and {@code lid} are mapped independently, with the same identifier conversion
 * rules. Neither substitutes for the other. The adapter resolves these roles from the declarations
 * and Jackson property names, without inspecting values or persistence state.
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
public @interface JsonApiLocalId {}
