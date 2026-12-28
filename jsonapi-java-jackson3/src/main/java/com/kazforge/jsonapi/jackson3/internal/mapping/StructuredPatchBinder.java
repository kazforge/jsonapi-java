package com.kazforge.jsonapi.jackson3.internal.mapping;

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
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Backend-neutral recursive structured-value PATCH engine shared by the low-level {@code
 * PatchCommand} path and the direct typed PATCH DTO path.
 *
 * <p>It owns member resolution policy over adapter-supplied native facts, shape and boundary
 * classification, low-level nested conversion orchestration, typed marker-tree construction, null
 * policy, wire-pointer accumulation, and lazy nested declaration validation. It has no resource
 * mapping, Jackson, or annotation dependency: the adapter supplies a {@link StructuredShapeBackend}
 * with the resolved shape, the native type queries, and atomic conversion, so structured JSON:API
 * {@code meta} mapping can reuse the same machinery at its own location with a stricter outer-state
 * policy.
 *
 * <p>The typed entry point recurses only through deliberately presence-aware nested PATCH shapes
 * (direct wrapper members for attributes, exclusively wrappers for meta). The low-level entry
 * points derive supplied-only nested changes from ordinary structured domain value types under the
 * traversable-bean + object-wire boundary, with {@link java.util.Optional} as a transparent
 * qualification wrapper and a single {@code PatchPresence} wrapper unwrap. Presence-aware PATCH
 * shapes are a typed-path concept: on the low-level path a {@code PatchPresence<T>} member whose
 * inner type is a presence-aware shape fails loudly with {@link
 * MappingDiagnostic#INVALID_PATCH_PROPERTY_TYPE} at the accumulated pointer.
 *
 * <p>This type is unsupported implementation detail for backend cooperation, not consumer SPI, and
 * must not appear in supported backend public signatures.
 *
 * @param <T> opaque backend-native type token
 */
final class StructuredPatchBinder<T> implements TypedMemberValueBinder<T> {

  /** Low-level traversal decision for one member. */
  public enum LowLevelKind {
    /** The declared type traverses into a {@link StructuredPatch} for this object wire value. */
    RECURSE,
    /** The member stays an atomic converted value. */
    ATOMIC
  }

  private final StructuredShapeBackend<T> backend;

  public StructuredPatchBinder(StructuredShapeBackend<T> backend) {
    this.backend = Objects.requireNonNull(backend, "backend");
  }

  // ============================== TYPED MODE ==============================

  @Override
  public @Nullable Object typedMemberValue(
      @Nullable Object wire, T type, MappingLocation pointer, Class<?> rawType, Scope scope) {
    T effective = unwrapOptional(unwrapPatchPresence(type));
    if (wire == null) {
      if (!acceptsNull(type, effective)) {
        throw unsupported(rawType, pointer, "Explicit null is unsupported for this PATCH member");
      }
      return null;
    }
    StructuredShape<T> shape = shapeOf(effective);
    if (shape == null || !shape.hasPresenceAttempt()) {
      if (backend.invalidReplacement(type, effective, scope)) {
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
      StructuredShape<?> shape, Scope scope, MappingLocation pointer, Class<?> rawType) {
    if (shape.presenceAware()) return scope;
    if (scope == Scope.META || !shape.mixedAttribute()) {
      throw invalidPatchPropertyType(rawType, pointer, "Invalid nested PATCH wrapper declaration");
    }
    return Scope.CHECK_REPLACEMENTS;
  }

  private Map<String, @Nullable Object> bindTypedShape(
      Map<?, ?> wire,
      StructuredShape<T> shape,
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
    for (StructuredShape.Member<T> member : shape.members()) {
      String name = member.wireName();
      boolean present = wire.containsKey(name);
      if (member.excludedByView()) {
        if (present) {
          throw new JsonApiMappingException(
              MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY,
              rawType,
              pointer.append(name),
              "Supplied nested PATCH member '" + name + "' is excluded by the active view");
        }
        continue;
      }
      Object value =
          present
              ? typedMemberValue(
                  wire.get(name), member.declaredType(), pointer.append(name), rawType, scope)
              : null;
      values.put(
          name,
          member.patchPresence() ? backend.marker(member.declaredType(), present, value) : value);
    }
    return values;
  }

  /** Check ordinary references and wrapper declarations on entry to a recursive level. */
  private void validateTypedShape(
      StructuredShape<T> shape, MappingLocation pointer, Class<?> rawType) {
    for (StructuredShape.Member<T> member : shape.members()) {
      if (!member.patchPresence() && !backend.ordinaryReference(member.declaredType())) {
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

  // ============================== LOW-LEVEL MODE ==============================

  /**
   * Decides whether one supplied member value recurses into a {@link StructuredPatch} on the
   * low-level path. Throws {@link MappingDiagnostic#INVALID_PATCH_PROPERTY_TYPE} when the declared
   * type unwraps to a presence-aware PATCH shape (a typed-path concept).
   *
   * @param deserializationCustomization whether the member carries property-scoped deserialization
   *     customization that must force atomic conversion
   */
  public LowLevelKind lowLevelKind(
      T declaredType,
      @Nullable Object wire,
      boolean deserializationCustomization,
      MappingLocation pointer,
      Class<?> rawType) {
    if (!(wire instanceof Map<?, ?>)) {
      return LowLevelKind.ATOMIC;
    }
    boolean viaPatchPresence = backend.isPatchPresence(declaredType);
    T beanType = unwrapLowLevel(declaredType);
    if (deserializationCustomization) {
      return LowLevelKind.ATOMIC;
    }
    StructuredShape<T> shape = shapeOf(beanType);
    if (shape == null) {
      return LowLevelKind.ATOMIC;
    }
    if (viaPatchPresence && shape.presenceAware()) {
      throw invalidPatchPropertyType(
          rawType,
          pointer,
          "presence-aware nested PATCH shapes are a typed-path concept: PatchPresence<"
              + backend.typeName(beanType)
              + "> is not supported on the low-level PatchCommand<T> path at '"
              + pointer
              + "'");
    }
    return LowLevelKind.RECURSE;
  }

  /**
   * Recursively binds one supplied object wire value into a {@link StructuredPatch} for the
   * low-level path. The caller must have decided {@link LowLevelKind#RECURSE} for this member.
   * Supplied-only nested members are produced in declaration order; unknown wire members are
   * skipped (lossless change-list contract).
   */
  public Object bindLowLevelStructured(
      @Nullable Object wire, T declaredType, MappingLocation pointer, Class<?> rawType) {
    T beanType = unwrapLowLevel(declaredType);
    StructuredShape<T> shape = Objects.requireNonNull(shapeOf(beanType), "shape");
    Map<?, ?> wireMap = (Map<?, ?>) Objects.requireNonNull(wire, "wire");
    List<StructuredMember> members = new ArrayList<>();
    for (StructuredShape.Member<T> member : shape.members()) {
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
      StructuredShape.Member<T> member,
      T beanType,
      MappingLocation pointer,
      Class<?> rawType) {
    LowLevelKind kind =
        lowLevelKind(
            member.declaredType(), wire, member.deserializationCustomization(), pointer, rawType);
    if (kind == LowLevelKind.RECURSE) {
      StructuredPatch nested =
          (StructuredPatch) bindLowLevelStructured(wire, member.declaredType(), pointer, rawType);
      return new StructuredMember(
          member.wireName(),
          member.internalName(),
          new StructuredMemberState.Structured(nested.members()));
    }
    return new StructuredMember(
        member.wireName(),
        member.internalName(),
        new StructuredMemberState.Atomic(atomicLowLevel(wire, member, beanType, pointer, rawType)));
  }

  private @Nullable Object atomicLowLevel(
      @Nullable Object wire,
      StructuredShape.Member<T> member,
      T beanType,
      MappingLocation pointer,
      Class<?> rawType) {
    T target = unwrapPatchPresence(member.declaredType());
    if (wire == null && backend.isPrimitive(target)) {
      throw unsupported(
          rawType,
          pointer,
          "Explicit null is not supported for a primitive nested member at '" + pointer + "'");
    }
    return backend.convertAtomic(
        beanType, member.declaredType(), target, member.wireName(), wire, pointer, rawType);
  }

  // ============================== SHARED SHAPE ACCESS ==============================

  /**
   * Returns the presence-aware typed shape reached from {@code type} after unwrapping {@code
   * Optional} and a single {@code PatchPresence}, or {@code null} when {@code type} does not lead
   * to one. Adapters use this to walk resolved shapes when translating native construction-failure
   * paths; walking itself stays adapter-owned.
   */
  public @Nullable StructuredShape<T> typedShape(T type) {
    StructuredShape<T> shape = shapeOf(unwrapOptional(unwrapPatchPresence(type)));
    if (shape == null || (!shape.presenceAware() && !shape.mixedAttribute())) {
      return null;
    }
    return shape;
  }

  // ============================== HELPERS ==============================

  private @Nullable StructuredShape<T> shapeOf(T type) {
    return backend.shapeOf(type);
  }

  private T unwrapPatchPresence(T type) {
    return backend.isPatchPresence(type) ? backend.patchPresenceInner(type) : type;
  }

  private T unwrapOptional(T type) {
    T current = type;
    while (backend.isOptional(current)) {
      current = backend.optionalInner(current);
    }
    return current;
  }

  private T unwrapLowLevel(T type) {
    return unwrapOptional(unwrapPatchPresence(type));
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

  private boolean acceptsNull(T declared, T effective) {
    return backend.isPatchPresence(declared) && !backend.isPrimitive(effective);
  }

  boolean acceptsNull(T declared) {
    return acceptsNull(declared, unwrapOptional(unwrapPatchPresence(declared)));
  }
}
