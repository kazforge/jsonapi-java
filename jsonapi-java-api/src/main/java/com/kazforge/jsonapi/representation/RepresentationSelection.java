package com.kazforge.jsonapi.representation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Immutable include paths and sparse fieldsets for one write.
 *
 * <p>When the request omits {@code include}, the output omits {@code included}. An explicit include
 * request emits {@code "included": []} if the path list is empty or the paths resolve to no
 * resources.
 *
 * <p>Omitting a resource type from the fieldsets leaves its attributes and relationships
 * unrestricted by the selection. An empty fieldset for that type selects none. Use the external
 * JSON:API names for include segments and fields. The Jackson 3 adapter resolves these names using
 * the configured mapper.
 *
 * <p>The runtime's {@link RepresentationPolicy} governs whether it accepts the selection.
 */
public final class RepresentationSelection {

  private static final RepresentationSelection NONE =
      new RepresentationSelection(List.of(), Map.of(), false);

  private final List<IncludePath> includePaths;
  private final Map<String, List<String>> fieldsets;
  private final boolean includeRequested;

  private RepresentationSelection(
      List<IncludePath> includePaths,
      Map<String, List<String>> fieldsets,
      boolean includeRequested) {
    this.includePaths = List.copyOf(includePaths);
    this.fieldsets = copyFieldsets(fieldsets);
    this.includeRequested = includeRequested;
  }

  /** Returns the selection that requests neither inclusion nor sparse fieldsets. */
  public static RepresentationSelection none() {
    return NONE;
  }

  /** Creates a builder for one immutable selection. */
  public static Builder builder() {
    return new Builder();
  }

  /** Ordered include paths requested for compound-document traversal. */
  public List<IncludePath> includePaths() {
    return includePaths;
  }

  /** Returns whether the request explicitly supplied an {@code include} parameter. */
  public boolean includeRequested() {
    return includeRequested;
  }

  /** Sparse field names by JSON:API resource type, including explicitly empty fieldsets. */
  public Map<String, List<String>> fieldsets() {
    return fieldsets;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof RepresentationSelection selection
        && includePaths.equals(selection.includePaths)
        && fieldsets.equals(selection.fieldsets)
        && includeRequested == selection.includeRequested;
  }

  @Override
  public int hashCode() {
    return Objects.hash(includePaths, fieldsets, includeRequested);
  }

  private static Map<String, List<String>> copyFieldsets(Map<String, List<String>> fieldsets) {
    Objects.requireNonNull(fieldsets, "fieldsets");
    Map<String, List<String>> copy = new LinkedHashMap<>();
    for (Map.Entry<String, List<String>> entry : fieldsets.entrySet()) {
      String resourceType = Objects.requireNonNull(entry.getKey(), "fieldset resource type");
      List<String> fields = Objects.requireNonNull(entry.getValue(), "fieldset fields");
      LinkedHashSet<String> unique =
          fields.stream()
              .map(fieldName -> Objects.requireNonNull(fieldName, "fieldset field name"))
              .collect(Collectors.toCollection(LinkedHashSet::new));
      copy.put(resourceType, List.copyOf(unique));
    }
    return Collections.unmodifiableMap(copy);
  }

  /** Mutable builder whose {@link #build()} result defensively copies all supplied values. */
  public static final class Builder {
    private final List<IncludePath> includePaths = new java.util.ArrayList<>();
    private final Map<String, LinkedHashSet<String>> fieldsets = new LinkedHashMap<>();
    private boolean includeRequested;

    private Builder() {}

    /** Parses and adds one dotted include path using {@link IncludePath}'s validation. */
    public Builder include(String path) {
      return include(IncludePath.of(path));
    }

    /** Adds one already-validated include path. */
    public Builder include(IncludePath path) {
      includeRequested = true;
      includePaths.add(Objects.requireNonNull(path, "path"));
      return this;
    }

    /** Records an explicit include request without adding an include path. */
    public Builder includeRequested() {
      includeRequested = true;
      return this;
    }

    /** Selects fields for one resource type. Repeated names retain their first-seen order. */
    public Builder fields(String resourceType, String... fieldNames) {
      Objects.requireNonNull(fieldNames, "fieldNames");
      return fields(resourceType, List.of(fieldNames));
    }

    /** Selects fields for one resource type. Repeated names retain their first-seen order. */
    public Builder fields(String resourceType, List<String> fieldNames) {
      String nonNullResourceType = Objects.requireNonNull(resourceType, "resourceType");
      List<String> nonNullFieldNames = Objects.requireNonNull(fieldNames, "fieldNames");
      LinkedHashSet<String> fields =
          fieldsets.computeIfAbsent(nonNullResourceType, ignored -> new LinkedHashSet<>());
      for (String fieldName : nonNullFieldNames) {
        fields.add(Objects.requireNonNull(fieldName, "fieldset field name"));
      }
      return this;
    }

    /** Builds an immutable representation selection. */
    public RepresentationSelection build() {
      if (includePaths.isEmpty() && fieldsets.isEmpty() && !includeRequested) {
        return NONE;
      }
      Map<String, List<String>> copiedFieldsets = new LinkedHashMap<>();
      for (Map.Entry<String, LinkedHashSet<String>> entry : fieldsets.entrySet()) {
        copiedFieldsets.put(entry.getKey(), List.copyOf(entry.getValue()));
      }
      return new RepresentationSelection(includePaths, copiedFieldsets, includeRequested);
    }
  }
}
