package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.introspect.AnnotatedMember;

/** Bindable members in Jackson declaration order, shared by both PATCH paths. */
record StructuredShape(List<Member> members) {

  StructuredShape {
    members = List.copyOf(members);
  }

  /** Returns the member whose wire name is {@code name}, or {@code null} when none matches. */
  @Nullable Member memberByWire(String name) {
    for (Member member : members) {
      if (member.wireName().equals(name)) {
        return member;
      }
    }
    return null;
  }

  /**
   * True when every visible member declares a presence wrapper (at least one presence attempt, none
   * other), so the shape is a deliberately presence-aware nested PATCH shape.
   */
  boolean presenceAware() {
    return !members.isEmpty() && members.stream().allMatch(Member::patchPresence);
  }

  /** Only attributes may mix wrappers and ordinary references. Malformed attempts never qualify. */
  boolean mixedAttribute() {
    return hasPresenceAttempt()
        && !presenceAware()
        && members.stream().noneMatch(m -> m.presenceAttempt() && !m.patchPresence());
  }

  boolean hasPresenceAttempt() {
    return members.stream().anyMatch(Member::presenceAttempt);
  }

  record Member(
      String internalName,
      String wireName,
      JavaType declaredType,
      boolean patchPresence,
      boolean presenceAttempt,
      boolean wrapperCustomization,
      boolean deserializationCustomization,
      boolean excludedByView,
      @Nullable AnnotatedMember accessor) {

    Member {
      Objects.requireNonNull(internalName, "internalName");
      Objects.requireNonNull(wireName, "wireName");
      Objects.requireNonNull(declaredType, "declaredType");
    }
  }
}
