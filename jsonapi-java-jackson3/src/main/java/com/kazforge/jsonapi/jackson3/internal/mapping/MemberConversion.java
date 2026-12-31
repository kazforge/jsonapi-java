package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.Nullable;

/** A serializer can omit a member or emit a value, including explicit JSON null. */
record MemberConversion(boolean emitted, @Nullable Object value) {

  static MemberConversion emitted(@Nullable Object value) {
    return new MemberConversion(true, value);
  }

  static MemberConversion omitted() {
    return new MemberConversion(false, null);
  }
}
