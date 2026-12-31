package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.json.JsonMapper;

/** Checks that Jackson conversion and DTO constructors preserved the supplied PATCH state. */
final class PatchPresenceVerifier {
  private final JsonMapper mapper;
  private final StructuredPatchShapes shapes;

  PatchPresenceVerifier(JsonMapper mapper, StructuredPatchShapes shapes) {
    this.mapper = mapper;
    this.shapes = shapes;
  }

  /**
   * Verifies that construction preserved the prepared presence of one top-level member by reading
   * it back through its serialization-side accessor. A member without a readable accessor is an
   * input-only declaration: it cannot be read back and is not verified.
   */
  void verifyMember(
      Object dto, ReadMappingProperty property, @Nullable Object input, Class<?> rawType) {
    if (property.role() == PropertyRole.RELATIONSHIP && !PresenceWrapper.marked(property.type())) {
      return;
    }
    if (property.role() != PropertyRole.ATTRIBUTE
        && !PresenceWrapper.marked(property.type())
        && input instanceof PresenceMarker marker
        && marker.value() == null) {
      var shape = shapes.typedShape(property.type());
      if (shape == null || !shape.presenceAware()) {
        return;
      }
    }
    var check =
        presenceCheck(
            property.type(),
            input,
            property.serializationMember(),
            ResolvedTypeSupport.location(property));
    if (check != null) {
      check.verify(dto, rawType, mapper.serializationConfig().canOverrideAccessModifiers());
    }
  }

  // Verify only paths to ordinary members and application wrappers. Fully built-in wrapped
  // subtrees require no additional accessor calls.
  private @Nullable PresenceCheck presenceCheck(
      JavaType type,
      @Nullable Object input,
      @Nullable AnnotatedMember accessor,
      MappingLocation location) {
    // An input-only member has no readable accessor; its constructed value cannot be inspected.
    if (accessor == null) {
      return null;
    }
    PresenceMarker wrapper = input instanceof PresenceMarker marker ? marker : null;
    Object expected = wrapper == null ? input : wrapper.value();
    var children =
        expected instanceof Map<?, ?> values
            ? childChecks(type, values, location)
            : List.<PresenceCheck>of();
    PresenceWrapper layout = WrapperCustomization.layout(mapper, type);
    if (layout == null
        && wrapper != null
        && children.isEmpty()
        && (expected != null || !requiresCheck(type, new HashSet<>()))) {
      return null;
    }
    return new PresenceCheck(accessor, location, wrapper, layout, expected != null, children);
  }

  // An omitted or null wrapper has no prepared children. Inspect only recursive PATCH shapes
  // so a constructor cannot invent an ordinary update behind that wrapper.
  private boolean requiresCheck(JavaType type, Set<JavaType> visited) {
    if (!visited.add(type)) {
      return false;
    }
    if (PresenceWrapper.marked(type)) {
      return true;
    }
    var shape = shapes.typedShape(type);
    return shape != null
        && (shape.mixedAttribute()
            || shape.members().stream()
                .anyMatch(child -> requiresCheck(child.declaredType(), visited)));
  }

  private List<PresenceCheck> childChecks(
      JavaType type, Map<?, ?> values, MappingLocation location) {
    var shape = shapes.typedShape(type);
    if (shape == null) {
      return List.of();
    }
    List<PresenceCheck> checks = new ArrayList<>();
    for (var child : shape.members()) {
      var check =
          presenceCheck(
              child.declaredType(),
              values.get(child.wireName()),
              child.accessor(),
              location.append(child.wireName()));
      if (check != null) {
        checks.add(check);
      }
    }
    return checks;
  }

  private record PresenceCheck(
      AnnotatedMember accessor,
      MappingLocation location,
      @Nullable PresenceMarker wrapper,
      @Nullable PresenceWrapper layout,
      boolean supplied,
      List<PresenceCheck> children) {
    void verify(Object bean, Class<?> rawType, boolean overrideAccess) {
      Object actual = read(bean, rawType, overrideAccess);
      if (layout == null && !supplied && actual != null) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
            rawType,
            location,
            "Construction created a PATCH value for an omitted or null member");
      }
      if (layout == null && supplied && actual == null) {
        throw new JsonApiMappingException(
            MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE,
            rawType,
            location,
            "A supplied PATCH member cannot become omission");
      }
      if (actual != null) {
        for (var child : children) {
          child.verify(actual, rawType, overrideAccess);
        }
      }
    }

    private @Nullable Object read(Object bean, Class<?> rawType, boolean overrideAccess) {
      Object actual;
      try {
        if (overrideAccess) {
          accessor.fixAccess(false);
        }
        actual = accessor.getValue(bean);
        if (layout != null) {
          var state = layout.read(Objects.requireNonNull(actual));
          if (!Objects.requireNonNull(wrapper).matchesBoundState(state)) {
            throw new IllegalArgumentException("Construction changed PATCH wrapper state");
          }
          return unwrap(state.value());
        }
      } catch (RuntimeException failure) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
            rawType,
            location,
            "Cannot read the bound PATCH member",
            failure);
      }
      if (wrapper == null) {
        return actual;
      }
      if (!wrapper.present() && actual instanceof PatchPresence.Omitted<?>) {
        return null;
      }
      if (!wrapper.present() || !(actual instanceof PatchPresence.Present<?>(var value))) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
            rawType,
            location,
            "Construction changed PATCH wrapper presence");
      }
      return unwrap(value);
    }

    private static @Nullable Object unwrap(@Nullable Object inner) {
      while (inner instanceof Optional<?> optional) {
        inner = optional.orElse(null);
      }
      return inner;
    }
  }
}
