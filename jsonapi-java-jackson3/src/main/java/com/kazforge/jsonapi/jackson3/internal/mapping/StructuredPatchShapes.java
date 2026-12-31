package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.introspect.AnnotatedClass;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.introspect.ClassIntrospector;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resolves structured PATCH shapes from the configured Jackson bean deserializer. The same metadata
 * drives recursive binding, source attribution and construction diagnostics. Discover only the
 * current level here so nested declarations can be validated when supplied.
 */
final class StructuredPatchShapes {
  private static final StructuredShape NO_SHAPE = new StructuredShape(List.of());

  private final JsonMapper mapper;
  private final Map<CacheKey, StructuredShape> shapeCache = new ConcurrentHashMap<>();

  StructuredPatchShapes(JsonMapper mapper) {
    this.mapper = mapper;
  }

  /** Unwrap one presence wrapper and every parameterized Optional for traversal only. */
  static JavaType effectiveType(JavaType declared) {
    JavaType type =
        WrapperCustomization.isPatchPresence(declared) ? declared.containedType(0) : declared;
    while (type.hasRawClass(Optional.class) && type.containedTypeCount() == 1) {
      type = type.containedType(0);
    }
    return type;
  }

  @Nullable StructuredShape typedShape(JavaType declared) {
    StructuredShape shape = shapeOf(effectiveType(declared));
    return shape != null && (shape.presenceAware() || shape.mixedAttribute()) ? shape : null;
  }

  /**
   * Translates a failed bean-construction Jackson path into a resource-relative mapping location.
   * The path's first name selects the member's start through {@code startsByLogicalName} (Jackson
   * logical name to wire prefix); deeper names are walked through resolved presence-aware shape
   * metadata, each matching member contributing its escaped wire-name segment. Walking stops at the
   * first name that is not a shape member, so Jackson-internal names below an atomic member are
   * never leaked into the location. The internal presence-marker {@code value} member between two
   * presence-aware shape levels is skipped. Returns {@code null} when the path is empty or its
   * first name matches no mapped member — an absent location per the mapping-location contract,
   * never a Jackson logical property name.
   */
  @Nullable MappingLocation translateConstructionPath(
      List<String> names, Map<String, MappingConstructionStart> startsByLogicalName) {
    if (names.isEmpty()) {
      return null;
    }
    MappingConstructionStart start = startsByLogicalName.get(names.getFirst());
    if (start == null) {
      return null;
    }
    MappingLocation pointer = start.location();
    JavaType current = start.declaredType();
    for (int i = 1; i < names.size(); i++) {
      StructuredShape shape = typedShape(current);
      if (shape == null) {
        return pointer;
      }
      String name = names.get(i);
      StructuredShape.Member member = shape.memberByWire(name);
      if (member != null) {
        pointer = pointer.append(member.wireName());
        current = member.declaredType();
      } else if (!"value".equals(name)) {
        return pointer;
      }
    }
    return pointer;
  }

  @Nullable StructuredShape shapeOf(JavaType type) {
    DeserializationConfig config = mapper.deserializationConfig();
    CacheKey key = new CacheKey(type, MappingDefinitionCache.configHash(config));
    StructuredShape shape = shapeCache.computeIfAbsent(key, ignored -> computeShape(type, config));
    return shape == NO_SHAPE ? null : shape;
  }

  private StructuredShape computeShape(JavaType type, DeserializationConfig config) {
    DeserializationContext context = mapper._deserializationContext();
    ValueDeserializer<?> deserializer = context.findRootValueDeserializer(type);
    if (!(deserializer instanceof BeanDeserializerBase bean)) {
      return NO_SHAPE;
    }
    ClassIntrospector introspector = config.classIntrospectorInstance();
    AnnotatedClass annotatedClass = introspector.introspectClassAnnotations(type);
    BeanDescription beanDescription =
        introspector.introspectForDeserialization(type, annotatedClass);
    List<StructuredShape.Member> members = new ArrayList<>();
    Class<?> activeView = config.getActiveView();
    for (BeanPropertyDefinition definition : beanDescription.findProperties()) {
      if (definition.getMutator() == null && !definition.hasConstructorParameter()) {
        continue;
      }
      JavaType memberType = definition.getPrimaryType();
      AnnotatedMember serializationMember = definition.getAccessor();
      AnnotatedMember deserializationMember = definition.getMutator();
      var effectiveProperty = bean.findProperty(PropertyName.construct(definition.getName()));
      boolean excludedByView =
          activeView != null
              && effectiveProperty != null
              && !effectiveProperty.visibleInView(activeView);
      members.add(
          new StructuredShape.Member(
              definition.getInternalName(),
              definition.getName(),
              memberType,
              // Marked but malformed wrappers fail at their own wire name during preflight.
              PresenceWrapper.marked(memberType)
                  || WrapperCustomization.isPatchPresence(memberType),
              WrapperCustomization.isPresenceAttempt(memberType),
              WrapperCustomization.invalidWrapper(mapper, type, memberType, deserializationMember)
                  || WrapperCustomization.has(
                      mapper, memberType, serializationMember, deserializationMember),
              hasDeserializationCustomization(
                  memberType, serializationMember, deserializationMember),
              excludedByView,
              serializationMember));
    }
    return new StructuredShape(members);
  }

  boolean containsPresence(JavaType type) {
    return containsPresence(type, new HashSet<>());
  }

  // Inspect declarations only. Never turn an atomic replacement into a nested PATCH.
  private boolean containsPresence(JavaType type, Set<JavaType> visited) {
    if (!visited.add(type)) {
      return false;
    }
    if (WrapperCustomization.isPresenceAttempt(type)) {
      return true;
    }
    if (type.isContainerType() || type.isReferenceType()) {
      return (type.getKeyType() != null && containsPresence(type.getKeyType(), visited))
          || (type.getContentType() != null && containsPresence(type.getContentType(), visited));
    }
    StructuredShape shape = shapeOf(type);
    return shape != null
        && (shape.hasPresenceAttempt()
            || shape.members().stream()
                .anyMatch(member -> containsPresence(member.declaredType(), visited)));
  }

  /**
   * True when the property carries property-scoped deserialization customization on its
   * serialization-side or deserialization-side member. Jackson may surface a deserialization
   * annotation through the accessor (getter / field), the mutator (creator parameter / setter /
   * field), or both, so both are inspected to honor setter-, creator-, field-, and getter-placed
   * customization as normal Jackson binding would. {@code declaredType} is the member's resolved
   * property {@link JavaType}, used as the base for type-refinement checks (never {@code
   * AnnotatedMember#getType()}, which is {@code void} for setters).
   */
  boolean hasDeserializationCustomization(
      JavaType declaredType,
      @Nullable AnnotatedMember serializationMember,
      @Nullable AnnotatedMember deserializationMember) {
    return WrapperCustomization.hasDeserialization(mapper, declaredType, serializationMember)
        || WrapperCustomization.hasDeserialization(mapper, declaredType, deserializationMember);
  }

  private record CacheKey(JavaType type, int configHash) {}
}
