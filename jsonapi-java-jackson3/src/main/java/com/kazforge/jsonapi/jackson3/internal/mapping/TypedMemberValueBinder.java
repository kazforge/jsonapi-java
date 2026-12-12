package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.MappingLocation;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Binds supplied typed PATCH values for attributes and whole meta.
 *
 * <p>Implemented by each adapter over its shared recursive structured-value engine, so the shared
 * typed PATCH orchestrator can assemble nested marker trees without depending on any Jackson
 * package.
 *
 * <p>This type is unsupported implementation detail for backend cooperation, not consumer SPI, and
 * must not appear in supported backend public signatures.
 *
 * @param <T> opaque backend-native type token
 */
@NullMarked
@FunctionalInterface
interface TypedMemberValueBinder<T> {

  enum Scope {
    META,
    // A previously supported wrapper-only path retains its atomic Jackson conversion.
    WRAPPED_ATTRIBUTES,
    CHECK_REPLACEMENTS
  }

  @Nullable Object typedMemberValue(
      @Nullable Object wire, T type, MappingLocation pointer, Class<?> rawType, Scope scope);

  /** Whole meta retains its all-wrapper recursion contract. */
  default @Nullable Object typedMemberValue(
      @Nullable Object wire, T type, MappingLocation pointer, Class<?> rawType) {
    return typedMemberValue(wire, type, pointer, rawType, Scope.META);
  }
}
