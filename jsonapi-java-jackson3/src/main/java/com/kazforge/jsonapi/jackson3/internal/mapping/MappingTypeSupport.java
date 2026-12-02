package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Adapter-local {@code JavaType} shape operations shared by the write mapping, relationship
 * linkage, PATCH conversion, and inclusion traversal.
 *
 * <p>Writer-independent type tests live here so relationship and conversion support does not call
 * back into {@link DomainResourceWriter} for graph shape.
 */
final class MappingTypeSupport {

  private MappingTypeSupport() {}

  /**
   * Derives the neutral write shape of one mapped relationship property: declared cardinality, the
   * ordinary declared target token, and — for opt-in {@code RelationshipLinkage} properties — the
   * wrapper's identifier-meta token with the target's own recursively derived shape. The ordinary
   * target token is returned unresolved; the shared writer consults it lazily through the backend's
   * target-resolution callback.
   */
  static RelationshipShape<JavaType> relationshipShape(JavaType propertyType) {
    boolean toMany = isToManyType(propertyType);
    JavaType linkageType = linkageJavaType(propertyType);
    if (linkageType == null) {
      JavaType target =
          toMany ? resolveContentType(propertyType) : unwrapOptionalType(propertyType);
      if (target != null && ResourceReferenceType.isReference(target)) {
        return new RelationshipShape.Reference<>(toMany, target);
      }
      return RelationshipShape.ordinary(toMany, target);
    }
    JavaType target = linkageTargetType(linkageType);
    return RelationshipShape.wrapper(
        toMany, linkageMetaType(linkageType), relationshipShape(target));
  }

  static boolean isToManyType(JavaType type) {
    if (type.isArrayType()) {
      return true;
    }
    if (type.isCollectionLikeType()) {
      return true;
    }
    return type.isTypeOrSubTypeOf(Iterable.class);
  }

  static @Nullable JavaType resolveContentType(JavaType type) {
    if (type.isArrayType() || type.isCollectionLikeType()) {
      return type.getContentType();
    }
    if (type.containedTypeCount() > 0) {
      return type.containedType(0);
    }
    return null;
  }

  static boolean isLinkageType(JavaType type) {
    return type.getRawClass() == RelationshipLinkage.class;
  }

  /**
   * Returns the {@link RelationshipLinkage} JavaType of a relationship property, or {@code null}
   * when the property is an ordinary target. Looks through one {@link Optional} and, for to-many
   * properties, through the collection/array content type.
   */
  static @Nullable JavaType linkageJavaType(JavaType propertyType) {
    JavaType unwrapped = unwrapTransportWrappers(propertyType);
    if (isLinkageType(unwrapped)) {
      return unwrapped;
    }
    if (isToManyType(unwrapped)) {
      JavaType content = resolveContentType(unwrapped);
      if (content != null) {
        JavaType contentUnwrapped = unwrapOptionalType(content);
        if (isLinkageType(contentUnwrapped)) {
          return contentUnwrapped;
        }
      }
    }
    return null;
  }

  static JavaType linkageTargetType(JavaType linkageType) {
    return linkageType.containedType(0);
  }

  static JavaType linkageMetaType(JavaType linkageType) {
    return linkageType.containedType(1);
  }

  /** Recognizes one typed reference occurrence in the existing relationship transport shapes. */
  static @Nullable JavaType referenceOccurrenceType(JavaType propertyType) {
    JavaType linkage = linkageJavaType(propertyType);
    JavaType occurrence;
    if (linkage != null) {
      occurrence = linkageTargetType(linkage);
    } else {
      JavaType type = unwrapTransportWrappers(propertyType);
      occurrence = isToManyType(type) ? resolveContentType(type) : type;
    }
    return occurrence != null && ResourceReferenceType.isReference(occurrence) ? occurrence : null;
  }

  static JavaType unwrapTransportWrappers(JavaType type) {
    JavaType current = type;
    if (current.getRawClass() == PatchPresence.class && current.containedTypeCount() == 1) {
      current = current.containedType(0);
    }
    return unwrapOptionalType(current);
  }

  static JavaType unwrapOptionalType(JavaType type) {
    if (type.isTypeOrSubTypeOf(Optional.class) && type.containedTypeCount() == 1) {
      return type.containedType(0);
    }
    return type;
  }
}
