package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.mapping.ResourceReference;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.util.ClassUtil;

/** The native resource and persistent-ID types declared by one reference occurrence. */
record ResourceReferenceType(JavaType resource, JavaType id) {

  static boolean isReference(JavaType type) {
    return type.isTypeOrSubTypeOf(ResourceReference.class);
  }

  static ResourceReferenceType resolve(JavaType type, MappingLocation location) {
    JavaType reference = type.findSuperType(ResourceReference.class);
    JavaType resource = reference == null ? null : reference.containedType(0);
    JavaType id = reference == null ? null : reference.containedType(1);
    if (type.containedTypeCount() != 2
        || resource == null
        || id == null
        || unresolved(resource)
        || unresolved(id)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNRESOLVED_GENERIC_TYPE,
          type.getRawClass(),
          location,
          "Declare a fully parameterized resource reference");
    }
    return new ResourceReferenceType(resource, id);
  }

  private static boolean unresolved(JavaType type) {
    if (type.getRawClass().getTypeParameters().length > type.containedTypeCount()) {
      return true;
    }
    if (type.isArrayType()) {
      return unresolved(type.getContentType());
    }
    for (int i = 0; i < type.containedTypeCount(); i++) {
      if (unresolved(type.containedType(i))) {
        return true;
      }
    }
    return false;
  }

  void requireMappedId(
      @Nullable JavaType mappedId, MappingDefinitionCache cache, MappingLocation location) {
    JavaType boxed =
        mappedId != null && mappedId.isPrimitive()
            ? cache.constructType(ClassUtil.wrapperType(mappedId.getRawClass()))
            : mappedId;
    if (!id.equals(boxed)) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET,
          resource.getRawClass(),
          location,
          "Reference ID type " + id.toCanonical() + " must match the mapped persistent ID type");
    }
  }
}
