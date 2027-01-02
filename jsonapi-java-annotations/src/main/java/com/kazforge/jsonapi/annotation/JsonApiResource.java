package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the JSON:API resource type for a Java type.
 *
 * @see com.kazforge.jsonapi.annotation
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface JsonApiResource {

  /**
   * Gives the value written to or matched against the JSON:API {@code type} member, independently
   * of Jackson naming. The adapter validates it when building the mapping.
   *
   * @return a non-empty type string that follows JSON:API member-name rules
   */
  String type();
}
