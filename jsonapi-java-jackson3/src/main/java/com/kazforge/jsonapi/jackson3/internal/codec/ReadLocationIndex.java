package com.kazforge.jsonapi.jackson3.internal.codec;

import com.kazforge.jsonapi.diagnostic.SourceLocation;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Keeps the first source location for each wire path. Validation can report the nearest recorded
 * ancestor when an exact path has no token, for example when a member is missing.
 */
public final class ReadLocationIndex {

  private final Map<String, SourceLocation> locations = new LinkedHashMap<>();

  public ReadLocationIndex() {
    // LinkedHashMap field initializer is sufficient; no further setup.
  }

  public void remember(String path, SourceLocation location) {
    Objects.requireNonNull(path, "path");
    Objects.requireNonNull(location, "location");
    locations.putIfAbsent(path, location);
  }

  /**
   * Returns the location for {@code jsonPointer}, or the nearest recorded ancestor, or {@link
   * SourceLocation#UNKNOWN}.
   */
  public SourceLocation resolve(String jsonPointer) {
    Objects.requireNonNull(jsonPointer, "jsonPointer");
    String path = jsonPointer;
    while (true) {
      SourceLocation location = locations.get(path);
      if (location != null) {
        return location;
      }
      if (path.isEmpty()) {
        return SourceLocation.UNKNOWN;
      }
      int slash = path.lastIndexOf('/');
      path = slash <= 0 ? "" : path.substring(0, slash);
    }
  }
}
