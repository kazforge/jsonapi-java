package com.kazforge.jsonapi.jackson3.internal.codec;

import com.kazforge.jsonapi.core.model.Meta;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;

/** Decodes meta objects consistently at document level and inside resources, links, and errors. */
final class WireMetaReader {

  private WireMetaReader() {}

  static Meta readMeta(JsonParser parser, JsonPointerAccumulator pointer) {
    Map<String, @Nullable Object> members = WireTokens.newNullableMap();
    WireObjectMembers.forEachMember(
        parser,
        pointer,
        name -> WireTokens.putOpen(members, name, WireOpenValues.readOpenValue(parser, pointer)));
    return ValidationPointers.construct(
        pointer.path(), "/meta", () -> Meta.of(ValidationPointers.forCore(members)));
  }
}
