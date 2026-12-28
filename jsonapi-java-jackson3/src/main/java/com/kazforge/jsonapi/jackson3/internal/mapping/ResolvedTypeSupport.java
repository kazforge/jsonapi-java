package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.introspect.AnnotatedParameter;

/**
 * Write-side checks for generic member declarations whose bindings are required by serialization.
 */
final class ResolvedTypeSupport {

  private ResolvedTypeSupport() {}

  static @Nullable MappingProperty findUnresolvedProperty(
      ResourceMapping mapping, JavaType declaredType) {
    for (MappingProperty property : allProperties(mapping)) {
      if (hasUnresolvedMemberType(declaredType, property)) {
        return property;
      }
    }
    return null;
  }

  static MappingLocation location(SemanticPropertyCarrier property) {
    return switch (property.role()) {
      case ID -> MappingLocation.of("id");
      case LOCAL_ID -> MappingLocation.of("lid");
      case ATTRIBUTE -> MappingLocation.of("attributes", property.jsonapiName());
      case RELATIONSHIP -> MappingLocation.of("relationships", property.jsonapiName(), "data");
      case RESOURCE_META -> MappingLocation.of("meta");
      case RELATIONSHIP_META -> MappingLocation.of("relationships", property.jsonapiName(), "meta");
    };
  }

  static String message(MappingProperty property, JavaType declaredType) {
    return "Mapped property '"
        + property.logicalName()
        + "' on "
        + declaredType.getRawClass().getName()
        + " has unresolved generic type information; supply a fully parameterized JavaType";
  }

  /**
   * Rejects wildcard and unbound reference declarations even when Jackson resolves their bounds.
   */
  static void requireResolvedReference(
      JavaType owner, MappingPropertyView property, @Nullable AnnotatedMember member) {
    if (member == null || MappingTypeSupport.referenceOccurrenceType(property.type()) == null) {
      return;
    }
    if (unresolved(owner, member)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNRESOLVED_GENERIC_TYPE,
          owner.getRawClass(),
          RelationshipMetaSupport.relationshipLocation(property),
          "Declare a fully parameterized resource reference");
    }
  }

  static boolean unresolved(JavaType owner, AnnotatedMember member) {
    Type signature = genericMemberType(member);
    JavaType declaringType = owner.findSuperType(member.getDeclaringClass());
    return signature != null
        && (containsWildcard(signature)
            || (declaringType != null && containsUnresolved(signature, declaringType)));
  }

  static Iterable<MappingProperty> allProperties(ResourceMapping mapping) {
    java.util.List<MappingProperty> properties = new java.util.ArrayList<>();
    if (mapping.identifierProperty() != null) {
      properties.add(mapping.identifierProperty());
    }
    if (mapping.localIdProperty() != null) {
      properties.add(mapping.localIdProperty());
    }
    properties.addAll(mapping.attributes());
    properties.addAll(mapping.relationships());
    if (mapping.resourceMeta() != null) {
      properties.add(mapping.resourceMeta());
    }
    properties.addAll(mapping.relationshipMetaProperties());
    return properties;
  }

  private static boolean hasUnresolvedMemberType(JavaType declaredType, MappingProperty property) {
    AnnotatedMember accessor = property.accessor();
    Type memberType = genericMemberType(accessor);
    JavaType declaringType = declaredType.findSuperType(accessor.getDeclaringClass());
    return (memberType != null
            && declaringType != null
            && containsUnresolved(memberType, declaringType))
        || (memberType != null
            && property.role() == PropertyRole.RELATIONSHIP
            && hasUnresolvedRelationshipTarget(property.accessor().getType(), memberType));
  }

  static @Nullable Type genericMemberType(AnnotatedMember annotated) {
    Member member = annotated.getMember();
    if (annotated instanceof AnnotatedParameter parameter && member instanceof Executable owner) {
      return owner.getGenericParameterTypes()[parameter.getIndex()];
    }
    if (member instanceof Field field) {
      return field.getGenericType();
    }
    if (member instanceof Method method) {
      return method.getParameterCount() == 1
          ? method.getGenericParameterTypes()[0]
          : method.getGenericReturnType();
    }
    return null;
  }

  private static boolean containsUnresolved(Type type, JavaType declaringType) {
    return switch (type) {
      case TypeVariable<?> variable -> !isBound(variable, declaringType);
      case ParameterizedType parameterized ->
          containsUnresolvedParameterizedType(parameterized, declaringType);
      case GenericArrayType array ->
          containsUnresolved(array.getGenericComponentType(), declaringType);
      case WildcardType wildcard -> containsUnresolvedWildcard(wildcard, declaringType);
      default -> false;
    };
  }

  private static boolean containsUnresolvedParameterizedType(
      ParameterizedType parameterized, JavaType declaringType) {
    if (parameterized.getOwnerType() != null
        && containsUnresolved(parameterized.getOwnerType(), declaringType)) {
      return true;
    }
    for (Type argument : parameterized.getActualTypeArguments()) {
      if (containsUnresolved(argument, declaringType)) {
        return true;
      }
    }
    return false;
  }

  private static boolean containsUnresolvedWildcard(WildcardType wildcard, JavaType declaringType) {
    for (Type upperBound : wildcard.getUpperBounds()) {
      if (containsUnresolved(upperBound, declaringType)) {
        return true;
      }
    }
    for (Type lowerBound : wildcard.getLowerBounds()) {
      if (containsUnresolved(lowerBound, declaringType)) {
        return true;
      }
    }
    return false;
  }

  private static boolean isBound(TypeVariable<?> variable, JavaType declaringType) {
    TypeVariable<?>[] variables = declaringType.getRawClass().getTypeParameters();
    for (int i = 0; i < variables.length; i++) {
      if (variables[i].equals(variable)) {
        return declaringType.getBindings().getBoundTypeOrNull(i) != null;
      }
    }
    return false;
  }

  private static boolean hasUnresolvedRelationshipTarget(JavaType propertyType, Type memberType) {
    JavaType unwrapped = MappingTypeSupport.unwrapOptionalType(propertyType);
    JavaType linkageType = MappingTypeSupport.linkageJavaType(unwrapped);
    if (linkageType != null && isRawGeneric(linkageType)) {
      return true;
    }
    if (isRawGeneric(unwrapped)) {
      return true;
    }
    return containsWildcard(memberType);
  }

  static boolean isRawGeneric(JavaType type) {
    return type.getRawClass().getTypeParameters().length > 0 && type.getBindings().isEmpty();
  }

  private static boolean containsWildcard(Type type) {
    return switch (type) {
      case WildcardType ignored -> true;
      case ParameterizedType parameterized -> {
        boolean owner =
            parameterized.getOwnerType() != null && containsWildcard(parameterized.getOwnerType());
        boolean argument = false;
        for (Type actualTypeArgument : parameterized.getActualTypeArguments()) {
          if (containsWildcard(actualTypeArgument)) {
            argument = true;
            break;
          }
        }
        yield owner || argument;
      }
      case GenericArrayType array -> containsWildcard(array.getGenericComponentType());
      default -> false;
    };
  }
}
