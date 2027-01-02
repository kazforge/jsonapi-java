package com.kazforge.jsonapi.query;

import com.kazforge.jsonapi.representation.RepresentationSelection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The requested selection, sort order, and remaining parameters from a JSON:API query.
 *
 * <p>In a parsed result, include paths and sort items retain their order and any duplicates.
 * Fieldsets retain resource type order and keep the first occurrence of each field name. An empty
 * {@code include=} sets {@link RepresentationSelection#includeRequested()} with no paths. An empty
 * {@code fields[TYPE]=} adds an empty field list for that type. Omitted parameters leave the
 * include flag unset or the type absent, respectively.
 *
 * <p>The parser groups {@code page} and {@code filter} with their valid bracketed names, such as
 * {@code page[number]} and {@code filter[status]}. Other unrecognized names go into {@link
 * #unprocessedParameters()}. These maps keep their key order. Their lists keep decoded values in
 * occurrence order, including duplicates. The parser decodes only raw queries. Construction takes
 * immutable snapshots of the supplied collections.
 */
public record JsonApiQuery(
    RepresentationSelection selection,
    List<SortField> sortFields,
    Map<String, List<String>> pageParameters,
    Map<String, List<String>> filterParameters,
    Map<String, List<String>> unprocessedParameters) {
  public JsonApiQuery {
    Objects.requireNonNull(selection, "selection");
    sortFields = List.copyOf(Objects.requireNonNull(sortFields, "sortFields"));
    pageParameters = copyParameters(pageParameters, "pageParameters");
    filterParameters = copyParameters(filterParameters, "filterParameters");
    unprocessedParameters = copyParameters(unprocessedParameters, "unprocessedParameters");
  }

  /** Alias for {@link #selection()}. */
  public RepresentationSelection representationSelection() {
    return selection;
  }

  /** Alias for {@link #sortFields()}. */
  public List<SortField> sort() {
    return sortFields;
  }

  /** Alias for {@link #pageParameters()}. */
  public Map<String, List<String>> page() {
    return pageParameters;
  }

  /** Alias for {@link #filterParameters()}. */
  public Map<String, List<String>> filter() {
    return filterParameters;
  }

  /** Alias for {@link #unprocessedParameters()}. */
  public Map<String, List<String>> unprocessed() {
    return unprocessedParameters;
  }

  private static Map<String, List<String>> copyParameters(
      Map<String, List<String>> parameters, String name) {
    Objects.requireNonNull(parameters, name);
    Map<String, List<String>> copy = new LinkedHashMap<>();
    for (Map.Entry<String, List<String>> entry : parameters.entrySet()) {
      String parameterName = Objects.requireNonNull(entry.getKey(), name + " name");
      List<String> values = Objects.requireNonNull(entry.getValue(), name + " values");
      List<String> valueCopy = List.copyOf(values);
      copy.put(parameterName, valueCopy);
    }
    return Collections.unmodifiableMap(copy);
  }
}
