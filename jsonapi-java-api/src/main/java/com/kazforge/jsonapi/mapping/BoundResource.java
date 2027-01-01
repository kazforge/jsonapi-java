package com.kazforge.jsonapi.mapping;

import java.util.List;

/**
 * A primary resource DTO together with immutable, request-local source attribution.
 *
 * <p>Lookup uses metadata recorded during successful binding. It stays valid if the DTO changes and
 * exposes neither raw input nor property values. Use the binding diagnostics for failures that
 * prevent DTO construction.
 *
 * @param <T> the bound DTO type
 */
public interface BoundResource<T> {

  /** Returns the DTO constructed by this binding operation, without copying or rebinding it. */
  T resource();

  /**
   * Looks up a path of Java property names such as {@code List.of("address", "postalCode")}. Pass
   * an empty list for the primary resource at {@code /data}. For ordered values with a known match
   * between input and output, pass canonical non-negative decimal indices such as {@code "0"}. A
   * numeric segment on an object is a property name. Relationship paths address linkage.
   *
   * <p>Supported presence and {@code Optional} wrappers add no path segment. When adapting a
   * validation path, use the validator's node and type information to skip wrapper nodes so that
   * real properties named {@code value} stay in the path. Pass names as separate segments, without
   * dotted-path or JSON Pointer syntax.
   *
   * <p>Lookup returns {@link BindingSource.Presence#OMITTED} for a known bindable member absent
   * from a supplied object. It returns {@link BindingSource.Presence#UNRESOLVED} for unknown or
   * ambiguous mappings, descendants of null or omitted parents, opaque conversions, unsupported
   * container correspondence, invalid indices, and unrepresentable pointer segments. Query a
   * shorter path explicitly if you need an ancestor's location.
   *
   * @param logicalPath the raw segments; neither the list nor its elements may be null
   * @return wire presence and an exact document-relative location only for a supplied value
   * @throws NullPointerException when the path or any segment is null
   */
  BindingSource source(List<String> logicalPath);
}
