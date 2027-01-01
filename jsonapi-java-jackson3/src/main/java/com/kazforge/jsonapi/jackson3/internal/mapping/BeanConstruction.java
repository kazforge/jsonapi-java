package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.ValueInstantiationException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Constructs flat and typed PATCH DTOs in a single conversion using the configured Jackson creators
 * and property deserializers.
 */
final class BeanConstruction {

  /**
   * Maps a Jackson failure path to a resource-relative wire pointer, or {@code null} when the path
   * cannot be mapped.
   */
  @FunctionalInterface
  interface FailurePathTranslator {
    @Nullable MappingLocation translate(Throwable failure, Class<?> rawType);
  }

  private BeanConstruction() {}

  static Object convertBean(
      JsonMapper mapper,
      Map<String, @Nullable Object> properties,
      JavaType targetType,
      Class<?> rawType,
      @Nullable FailurePathTranslator translator,
      Set<String> creatorPropertyNames) {
    try {
      return mapper.convertValue(properties, targetType);
    } catch (RuntimeException e) {
      Throwable failure = jacksonFailure(e);
      boolean creatorInputFailure =
          isCreatorInputFailure(failure, properties, creatorPropertyNames);
      MappingDiagnostic diagnostic =
          creatorInputFailure
              ? MappingDiagnostic.MISSING_CREATOR_INPUT
              : MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE;
      MappingLocation location = translator != null ? translator.translate(failure, rawType) : null;
      throw new JsonApiMappingException(
          diagnostic,
          rawType,
          location,
          "Failed to construct " + rawType.getName() + " from resource values",
          failure);
    }
  }

  /**
   * Jackson uses {@link MismatchedInputException} for both missing and invalid input. A creator
   * input is missing when the first path segment names a creator property absent from the input
   * map. {@link ValueInstantiationException} also counts as a creator failure, including when a
   * creator throws.
   */
  private static boolean isCreatorInputFailure(
      Throwable failure, Map<String, @Nullable Object> supplied, Set<String> creatorPropertyNames) {
    if (failure instanceof ValueInstantiationException) {
      return true;
    }
    if (failure instanceof MismatchedInputException) {
      List<String> names = pathNames(failure);
      if (!names.isEmpty()) {
        return !supplied.containsKey(names.getFirst())
            && creatorPropertyNames.contains(names.getFirst());
      }
      return false;
    }
    return false;
  }

  private static Throwable jacksonFailure(Throwable failure) {
    Throwable current = failure;
    while (current != null) {
      if (current instanceof JacksonException) {
        return current;
      }
      current = current.getCause();
    }
    return failure;
  }

  /** The non-null property names of the Jackson failure path, outermost first. */
  static List<String> pathNames(Throwable failure) {
    if (failure instanceof JacksonException jackson) {
      List<JacksonException.Reference> path = jackson.getPath();
      if (path != null) {
        List<String> names = new ArrayList<>();
        for (JacksonException.Reference reference : path) {
          String name = reference.getPropertyName();
          if (name != null && !name.isEmpty()) {
            names.add(name);
          }
        }
        return names;
      }
    }
    return List.of();
  }

  /** Returns whether the outermost Jackson path member identifies the supplied mapping property. */
  static boolean pathStartsWithProperty(Throwable failure, MappingPropertyView property) {
    List<String> names = pathNames(failure);
    if (names.isEmpty()) {
      return false;
    }
    String first = names.getFirst();
    return first.equals(property.externalName())
        || first.equals(property.logicalName())
        || first.equals(property.definition().getFullName().getSimpleName());
  }

  /**
   * Returns whether a mapped bean-construction failure belongs to the supplied property. The
   * decision reads the raw Jackson failure path from the cause chain; the translated location on
   * the exception itself is only used as an exact-match signal so failures whose path was fully
   * translated to the property's own wire location still classify correctly.
   */
  static boolean isConstructionFailureForProperty(
      JsonApiMappingException failure,
      MappingPropertyView property,
      @Nullable MappingLocation propertyLocation) {
    Throwable constructionFailure = failure.getCause() == null ? failure : failure.getCause();
    if (!pathNames(constructionFailure).isEmpty()) {
      return pathStartsWithProperty(constructionFailure, property);
    }
    MappingLocation failureLocation = failure.location();
    return propertyLocation != null
        && failureLocation != null
        && propertyLocation.pointer().equals(failureLocation.pointer());
  }
}
