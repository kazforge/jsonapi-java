package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/** Prepared input for the contextual PATCH deserializer during DTO construction. */
record PresenceMarker(boolean present, @Nullable Object value, @Nullable Conversion conversion) {
  PresenceMarker(boolean present, @Nullable Object value) {
    this(present, value, null);
  }

  PresenceMarker(JavaType type, boolean present, @Nullable Object value) {
    this(present, value, PresenceWrapper.marked(type) ? new Conversion() : null);
  }

  /** A read-only omission has no conversion. Prepared application wrappers must prove theirs. */
  boolean matchesBoundState(PresenceMarker state) {
    return conversion == null
        ? !present && equals(state)
        : state.present() == present && conversion.matches(state.value());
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
}
