package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.jackson3.internal.mapping.EffectiveReadShapes.Member;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns Jackson failure paths into JSON:API pointers for flat reads. The first path segment must
 * match the external name of a property that Jackson can bind. {@link EffectiveReadShapes} supplies
 * the nested names. The pointer stops at the last known wire member rather than guessing names
 * inside a custom conversion.
 */
final class FlatConstructionPaths {

  private static final Shape NO_SHAPE = new Shape(List.of());

  private final JsonMapper mapper;
  private final EffectiveReadShapes shapes;
  private final Map<JavaType, Shape> shapeCache = new ConcurrentHashMap<>();

  FlatConstructionPaths(JsonMapper mapper) {
    this.mapper = mapper;
    this.shapes = new EffectiveReadShapes(mapper);
  }

  @Nullable MappingLocation translateConstructionPath(
      List<String> names, ReadResourceMapping mapping, ResourceObject resource) {
    if (names.isEmpty()) {
      return null;
    }
    // Missing creator inputs still have wire locations, except for absent identity roles.
    ReadMappingProperty property =
        mapping
            .properties()
            .filter(candidate -> candidate.externalName().equals(names.getFirst()))
            .filter(ReadMappingProperty::deserializable)
            .filter(candidate -> candidate.role() != PropertyRole.ID || resource.hasId())
            .filter(candidate -> candidate.role() != PropertyRole.LOCAL_ID || resource.hasLid())
            .reduce((earlier, later) -> later)
            .orElse(null);
    if (property == null) {
      return null;
    }
    MappingLocation pointer = ResolvedTypeSupport.location(property);
    JavaType current = property.type();
    boolean walking = isWalkable(property.effectivePropertyOrThrow());
    for (int i = 1; i < names.size() && walking; i++) {
      String name = names.get(i);
      Shape shape = shapeOf(unwrapOptional(current));
      if (shape == null) {
        walking = false;
      } else {
        EffectiveReadShapes.Member member = shape.memberByName(name);
        if (member != null) {
          pointer = pointer.append(member.wireName());
          current = member.type();
          walking = member.walkable();
        } else {
          walking = false;
        }
      }
    }
    return pointer;
  }

  /**
   * A property-specific deserializer can change the shape, so the declared bean type is not a
   * fallback. Parameterized {@code Optional} is unwrapped when resolving nested names.
   */
  private static boolean isWalkable(SettableBeanProperty property) {
    return isOptional(property.getType())
        || property.getValueDeserializer() instanceof BeanDeserializerBase;
  }

  private @Nullable Shape shapeOf(JavaType type) {
    Shape cached = shapeCache.get(type);
    if (cached != null) {
      return cached == NO_SHAPE ? null : cached;
    }
    Shape result =
        shapeCache.computeIfAbsent(
            type,
            ignored -> {
              Shape computed = computeShape(type);
              return computed == null ? NO_SHAPE : computed;
            });
    return result == NO_SHAPE ? null : result;
  }

  private @Nullable Shape computeShape(JavaType type) {
    ValueDeserializer<?> deserializer =
        mapper._deserializationContext().findRootValueDeserializer(type);
    if (!(deserializer instanceof BeanDeserializerBase bean)) {
      return null;
    }
    return new Shape(shapes.members(type, bean));
  }

  private static boolean isOptional(JavaType type) {
    return type.getRawClass() == Optional.class && type.containedTypeCount() == 1;
  }

  private static JavaType unwrapOptional(JavaType type) {
    while (isOptional(type)) {
      type = type.containedType(0);
    }
    return type;
  }

  private record Shape(List<EffectiveReadShapes.Member> members) {

    @Nullable Member memberByName(String name) {
      for (EffectiveReadShapes.Member member : members) {
        if (member.wireName().equals(name)) {
          return member;
        }
      }
      return null;
    }
  }
}
