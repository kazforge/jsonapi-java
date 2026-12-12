package com.kazforge.jsonapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares an application-owned presence wrapper for typed PATCH binding.
 *
 * <p>Declare one type parameter and exactly two readable properties, in either order. Mark a
 * primitive boolean with {@link Flag} and the type parameter itself with {@link Value}. Use the
 * parameterized wrapper directly on a patchable member. Creators and accessors must preserve both
 * arguments, including null.
 *
 * <p>For a record, annotate the components. The adapter calls the canonical constructor.
 *
 * <pre>{@code
 * @JsonApiPatchPresence
 * record Field<T>(@JsonApiPatchPresence.Flag boolean supplied,
 *                 @JsonApiPatchPresence.Value T content) {}
 * }</pre>
 *
 * <p>For an immutable class, annotate Jackson-visible getters or final fields. Declare one explicit
 * property-based Jackson creator whose two parameters match those properties. Use a constructor or
 * a static factory such as {@code static <U> Field<U> of(boolean set, U value)}. The factory type
 * variable must correspond to the wrapper parameter. Instance fields must be final. Setters,
 * builders and delegating creators are unsupported.
 *
 * <p>Omission supplies false and null. Explicit null and supplied values both set the flag. The
 * adapter converts the inner value using the configured mapper. Wrapper property names never appear
 * in the PATCH document.
 *
 * <p>For Jakarta Validation constraints on the type argument, the application must register a
 * {@code ValueExtractor} that emits supplied values, including explicit null, and skips omissions.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface JsonApiPatchPresence {
  /** Marks the primitive boolean that distinguishes omission from a supplied member. */
  @Documented
  @Retention(RetentionPolicy.RUNTIME)
  @Target({ElementType.RECORD_COMPONENT, ElementType.FIELD, ElementType.METHOD})
  @interface Flag {}

  /** Marks the nullable value of the wrapper's single type parameter. */
  @Documented
  @Retention(RetentionPolicy.RUNTIME)
  @Target({ElementType.RECORD_COMPONENT, ElementType.FIELD, ElementType.METHOD})
  @interface Value {}
}
