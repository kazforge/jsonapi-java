package com.kazforge.jsonapi.mapping;

import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Wire presence and location for one logical DTO path after successful binding.
 *
 * <p>Only supplied values have a location. It is an exact document-relative JSON Pointer, such as
 * {@code /data/attributes/address/postal_code}. Known omission and unresolved paths have no
 * location.
 *
 * <p>Presence describes what the request supplied. For example, a wire null can become {@code
 * Optional.empty()} in Java. When PATCH replaces an entire object, an omitted member of that object
 * may still be replaced.
 *
 * @param presence the wire state or whether attribution was unresolved
 * @param location the exact location for a supplied value, or null
 */
public record BindingSource(Presence presence, @Nullable MappingLocation location) {

  public BindingSource {
    Objects.requireNonNull(presence, "presence");
    boolean present = presence == Presence.PRESENT_NULL || presence == Presence.PRESENT_VALUE;
    if (present == (location == null)) {
      throw new IllegalArgumentException("Only present binding sources require a location");
    }
  }

  /** Wire presence, independently of defaults, null handling, or other configured conversion. */
  public enum Presence {
    /** A known bindable member is absent from its supplied containing object. */
    OMITTED,
    /** The request supplied an explicit JSON null, including null relationship linkage. */
    PRESENT_NULL,
    /** The request supplied a non-null value, including an empty object or array. */
    PRESENT_VALUE,
    /** The mapping or correspondence cannot establish this path exactly. */
    UNRESOLVED
  }
}
