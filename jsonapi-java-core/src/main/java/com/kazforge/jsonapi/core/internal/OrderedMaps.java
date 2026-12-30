package com.kazforge.jsonapi.core.internal;

import com.kazforge.jsonapi.core.validation.JsonApiValidationException;
import com.kazforge.jsonapi.core.validation.LocalValidation;
import com.kazforge.jsonapi.core.validation.ValidationRuleCode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Member ordering and name validation for JSON objects. */
public final class OrderedMaps {

  private OrderedMaps() {}

  public static Map<String, @Nullable Object> flatten(
      Map<String, ?> members, Map<String, @Nullable Object> additionalMembers) {
    if (members.isEmpty() && additionalMembers.isEmpty()) {
      return Map.of();
    }
    Map<String, @Nullable Object> flat = new LinkedHashMap<>(members);
    flat.putAll(additionalMembers);
    return Collections.unmodifiableMap(flat);
  }

  public static <K> void requireNoCollisions(
      Map<K, ?> primary, Map<K, ?> secondary, String containerName, String path) {
    for (K key : secondary.keySet()) {
      if (primary.containsKey(key)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.MEMBER_NAME_COLLISION,
            JsonPointers.child(path, String.valueOf(key)),
            "Member name collision in " + containerName + ": " + key);
      }
    }
  }

  public static void rejectReservedNames(
      @Nullable Map<String, ?> members,
      Set<String> reserved,
      String pathPrefix,
      String messagePrefix) {
    if (members == null || members.isEmpty()) {
      return;
    }
    for (String name : members.keySet()) {
      if (reserved.contains(name)) {
        LocalValidation.fail(
            ValidationRuleCode.RESERVED_FIELD_NAME,
            JsonPointers.child(pathPrefix, name),
            messagePrefix + name);
      }
    }
  }
}
