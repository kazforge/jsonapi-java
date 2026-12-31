package com.kazforge.jsonapi.jackson3.internal.mapping;

import static com.kazforge.jsonapi.jackson3.internal.mapping.StructuredPatchShapes.effectiveType;
import static com.kazforge.jsonapi.jackson3.internal.mapping.WrapperCustomization.isPatchPresence;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.patch.StructuredMember;
import com.kazforge.jsonapi.patch.StructuredMemberState;
import com.kazforge.jsonapi.patch.StructuredPatch;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Builds typed PATCH marker trees and supplied-only command changes from resolved Jackson shapes.
 * Typed binding validates nested declarations on entry. Commands recurse through ordinary beans
 * only for object input without property-level deserialization customization.
 */
final class StructuredPatchBinder {
  enum Scope {
    META,
    // Preserve atomic Jackson conversion for the original wrapper-only attribute path.
    WRAPPED_ATTRIBUTES,
    CHECK_REPLACEMENTS
  }

  private final StructuredPatchShapes shapes;
  private final PatchMemberConverter converter;

  StructuredPatchBinder(StructuredPatchShapes shapes, PatchMemberConverter converter) {
    this.shapes = shapes;
    this.converter = converter;
  }

  @Nullable Object typedMemberValue(
      @Nullable Object wire,
      JavaType type,
      MappingLocation pointer,
      Class<?> rawType,
      Scope scope) {
    if (wire == null) {
      if (!acceptsNull(type)) {
        throw unsupported(rawType, pointer, "Explicit null is unsupported for this PATCH member");
      }
      return null;
    }
    JavaType effective = effectiveType(type);
    StructuredShape shape = shapes.shapeOf(effective);
    if (shape == null || !shape.hasPresenceAttempt()) {
      if ((scope == Scope.CHECK_REPLACEMENTS || PresenceWrapper.marked(type))
          && shapes.containsPresence(effective)) {
        throw invalidPatchPropertyType(
            rawType, pointer, "A PATCH wrapper cannot be bound inside a whole replacement");
      }
      return wire;
    }
    Scope nested = nestedScope(shape, scope, pointer, rawType);
    if (wire instanceof Map<?, ?> map) {
      return bindTypedShape(map, shape, pointer, rawType, nested);
    }
    if (nested == Scope.CHECK_REPLACEMENTS) {
      throw unsupported(rawType, pointer, "Expected a structured PATCH object");
    }
    return wire;
  }

  private static Scope nestedScope(
      StructuredShape shape, Scope scope, MappingLocation pointer, Class<?> rawType) {
    if (shape.presenceAware()) {
      return scope;
    }
    if (scope == Scope.META || !shape.mixedAttribute()) {
      throw invalidPatchPropertyType(rawType, pointer, "Invalid nested PATCH wrapper declaration");
    }
    return Scope.CHECK_REPLACEMENTS;
  }

  private Map<String, @Nullable Object> bindTypedShape(
      Map<?, ?> wire,
      StructuredShape shape,
      MappingLocation pointer,
      Class<?> rawType,
      Scope scope) {
    validateTypedShape(shape, pointer, rawType);
    for (Object key : wire.keySet()) {
      String name = key instanceof String string ? string : String.valueOf(key);
      if (shape.memberByWire(name) == null) {
        throw unknownPatchMember(rawType, pointer.append(name), name);
      }
    }
    Map<String, @Nullable Object> values = LinkedHashMap.newLinkedHashMap(shape.members().size());
    for (StructuredShape.Member member : shape.members()) {
      String name = member.wireName();
      boolean present = wire.containsKey(name);
      if (present && member.excludedByView()) {
        throw new JsonApiMappingException(
            MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY,
            rawType,
            pointer.append(name),
            "Supplied nested PATCH member '" + name + "' is excluded by the active view");
      }
      Object value =
          present
              ? typedMemberValue(
                  wire.get(name), member.declaredType(), pointer.append(name), rawType, scope)
              : null;
      values.put(
          name,
          member.patchPresence()
              ? new PresenceMarker(member.declaredType(), present, value)
              : value);
    }
    return values;
  }

  /** Check ordinary references and wrapper declarations on entry to a recursive level. */
  private static void validateTypedShape(
      StructuredShape shape, MappingLocation pointer, Class<?> rawType) {
    for (StructuredShape.Member member : shape.members()) {
      if (!member.patchPresence() && !ordinaryReference(member.declaredType())) {
        throw invalidPatchPropertyType(
            rawType,
            pointer.append(member.wireName()),
            "Expected a nullable reference or a PATCH presence wrapper");
      }
      if (member.wrapperCustomization()) {
        throw invalidPatchPropertyType(
            rawType,
            pointer.append(member.wireName()),
            "nested PATCH member '"
                + member.wireName()
                + "' requires a valid declaration without wrapper-level customization");
      }
    }
  }

  static boolean acceptsNull(JavaType declared) {
    return isPatchPresence(declared) && !effectiveType(declared).isPrimitive();
  }

  static boolean ordinaryReference(JavaType type) {
    Class<?> raw = type.getRawClass();
    return !type.isPrimitive()
        && !type.isReferenceType()
        && !WrapperCustomization.isPresenceAttempt(type)
        && raw != Optional.class
        && raw != java.util.OptionalInt.class
        && raw != java.util.OptionalLong.class
        && raw != java.util.OptionalDouble.class;
  }

  @Nullable StructuredPatch bindCommandValue(
      @Nullable Object wire,
      ReadMappingProperty property,
      MappingLocation pointer,
      Class<?> rawType) {
    boolean customized =
        shapes.hasDeserializationCustomization(
            property.type(), property.serializationMember(), property.definition().getMutator());
    return bindCommandValue(wire, property.type(), customized, pointer, rawType);
  }

  /** Returns null for atomic values. A supplied empty object still yields a structured change. */
  @Nullable StructuredPatch bindCommandValue(
      @Nullable Object wire,
      JavaType declaredType,
      boolean customized,
      MappingLocation pointer,
      Class<?> rawType) {
    if (customized || !(wire instanceof Map<?, ?> wireMap)) {
      return null;
    }
    JavaType beanType = effectiveType(declaredType);
    StructuredShape shape = shapes.shapeOf(beanType);
    if (shape == null) {
      return null;
    }
    if (isPatchPresence(declaredType) && shape.presenceAware()) {
      throw invalidPatchPropertyType(
          rawType,
          pointer,
          "presence-aware nested PATCH shapes are a typed-path concept: PatchPresence<"
              + beanType.toCanonical()
              + "> is not supported on the low-level PatchCommand<T> path at '"
              + pointer
              + "'");
    }
    List<StructuredMember> members = new ArrayList<>();
    for (StructuredShape.Member member : shape.members()) {
      String wireName = member.wireName();
      if (wireMap.containsKey(wireName)) {
        members.add(
            bindLowLevelMember(
                wireMap.get(wireName), member, beanType, pointer.append(wireName), rawType));
      }
    }
    return new StructuredPatch(members);
  }

  private StructuredMember bindLowLevelMember(
      @Nullable Object wire,
      StructuredShape.Member member,
      JavaType beanType,
      MappingLocation pointer,
      Class<?> rawType) {
    StructuredPatch nested =
        bindCommandValue(
            wire, member.declaredType(), member.deserializationCustomization(), pointer, rawType);
    StructuredMemberState state =
        nested == null
            ? new StructuredMemberState.Atomic(
                converter.convertNested(beanType, member, wire, pointer, rawType))
            : new StructuredMemberState.Structured(nested.members());
    return new StructuredMember(member.wireName(), member.internalName(), state);
  }

  private static JsonApiMappingException unknownPatchMember(
      Class<?> rawType, MappingLocation path, String name) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNKNOWN_PATCH_MEMBER,
        rawType,
        path,
        "Unknown supplied nested member '" + name + "' at '" + path + "'");
  }

  private static JsonApiMappingException invalidPatchPropertyType(
      Class<?> rawType, MappingLocation path, String detail) {
    return new JsonApiMappingException(
        MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE,
        rawType,
        path,
        "Invalid nested PATCH property type at '" + path + "': " + detail);
  }

  private static JsonApiMappingException unsupported(
      Class<?> rawType, MappingLocation path, String message) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE, rawType, path, message);
  }
}
