package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.Nullable;

/**
 * Presence state placed into a synthetic property map by an adapter's typed PATCH binder.
 *
 * <p>The {@code present} boolean is primitive, so caller inclusion settings cannot drop it. The
 * JSON-compatible inner value rides in {@code value}; each adapter's contextual {@code
 * PatchPresence} deserializer performs the major-specific conversion.
 */
record PresenceMarker(boolean present, @Nullable Object value, @Nullable Conversion conversion) {
  PresenceMarker(boolean present, @Nullable Object value) {
    this(present, value, null);
  }

  // Operation-local proof of the payload state after Jackson conversion, before application
  // constructors run. Never retain the converted payload or attach state to the caller's DTO.
  static final class Conversion {
    private @Nullable Boolean nonNull;

    void converted(@Nullable Object payload) {
      nonNull = payload != null;
    }

    boolean matches(@Nullable Object payload) {
      return Boolean.valueOf(payload != null).equals(nonNull);
    }
  }

  interface Factory<T> {
    default PresenceMarker marker(T type, boolean present, @Nullable Object value) {
      return new PresenceMarker(present, value);
    }
  }
}
