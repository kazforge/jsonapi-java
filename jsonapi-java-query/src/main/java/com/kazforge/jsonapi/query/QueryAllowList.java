package com.kazforge.jsonapi.query;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Immutable allow-list for named selections checked by {@link JsonApiQueryParser}.
 *
 * <p>Entries match literally. List the full include path, each field under its JSON:API resource
 * type, and each sort field without its leading direction marker. For example, {@code comments}
 * allows that path alone. To allow {@code comments.author}, list it explicitly.
 *
 * <p>An empty set rejects all named selections in that category. Empty include and fieldset values
 * contain no names to check. Page, filter, and unprocessed parameters are outside these checks.
 */
public record QueryAllowList(
    Set<String> includePaths,
    Set<String> sortFields,
    Map<String, Set<String>> fieldsByResourceType) {

  public QueryAllowList {
    includePaths = copySet(includePaths, "includePaths");
    sortFields = copySet(sortFields, "sortFields");
    fieldsByResourceType = copyFieldsByResourceType(fieldsByResourceType);
  }

  /** Creates an allow-list with fields grouped before sort fields. */
  public QueryAllowList(
      Set<String> includePaths,
      Map<String, ? extends Set<String>> fieldsByResourceType,
      Set<String> sortFields) {
    this(includePaths, sortFields, copyFieldsByResourceType(fieldsByResourceType));
  }

  /** Creates an exact allow-list using include paths, sort fields, and fields by resource type. */
  public static QueryAllowList of(
      Set<String> includePaths,
      Set<String> sortFields,
      Map<String, ? extends Set<String>> fieldsByResourceType) {
    return new QueryAllowList(
        includePaths, sortFields, copyFieldsByResourceType(fieldsByResourceType));
  }

  /** Creates an allow-list with fields grouped before sort fields. */
  public static QueryAllowList of(
      Set<String> includePaths,
      Map<String, ? extends Set<String>> fieldsByResourceType,
      Set<String> sortFields) {
    return new QueryAllowList(
        includePaths, sortFields, copyFieldsByResourceType(fieldsByResourceType));
  }

  /** Returns an allow-list that rejects every named selection. */
  public static QueryAllowList empty() {
    return new QueryAllowList(Set.of(), Set.of(), Map.of());
  }

  /** Alias emphasizing that these are allowed include paths. */
  public Set<String> allowedIncludePaths() {
    return includePaths;
  }

  /** Alias emphasizing that these are allowed sort fields. */
  public Set<String> allowedSortFields() {
    return sortFields;
  }

  /** Alias for the resource-type keyed field allow-list. */
  public Map<String, Set<String>> fieldNamesByResourceType() {
    return fieldsByResourceType;
  }

  boolean allowsIncludePath(String path) {
    return includePaths.contains(path);
  }

  boolean allowsSortField(String field) {
    return sortFields.contains(field);
  }

  boolean allowsField(String resourceType, String field) {
    Set<String> fields = fieldsByResourceType.get(resourceType);
    return fields != null && fields.contains(field);
  }

  private static Set<String> copySet(Set<String> values, String name) {
    Objects.requireNonNull(values, name);
    LinkedHashSet<String> copy =
        values.stream()
            .map(value -> Objects.requireNonNull(value, name + " member"))
            .collect(Collectors.toCollection(LinkedHashSet::new));
    return Collections.unmodifiableSet(copy);
  }

  private static Map<String, Set<String>> copyFieldsByResourceType(
      Map<String, ? extends Set<String>> values) {
    Objects.requireNonNull(values, "fieldsByResourceType");
    Map<String, Set<String>> copy = new LinkedHashMap<>();
    for (Map.Entry<String, ? extends Set<String>> entry : values.entrySet()) {
      String resourceType = Objects.requireNonNull(entry.getKey(), "field resource type");
      copy.put(resourceType, copySet(entry.getValue(), "fields for resource type " + resourceType));
    }
    return Collections.unmodifiableMap(copy);
  }
}
