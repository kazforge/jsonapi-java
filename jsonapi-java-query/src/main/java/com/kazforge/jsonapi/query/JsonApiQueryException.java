package com.kazforge.jsonapi.query;

import java.io.Serial;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Reports an invalid query parameter or a selection rejected by an allow-list. */
public final class JsonApiQueryException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  private final QueryDiagnostic diagnostic;
  private final @Nullable String parameterName;

  public JsonApiQueryException(
      QueryDiagnostic diagnostic, @Nullable String parameterName, String message) {
    this(diagnostic, parameterName, message, null);
  }

  public JsonApiQueryException(
      QueryDiagnostic diagnostic,
      @Nullable String parameterName,
      String message,
      @Nullable Throwable cause) {
    super(message, cause);
    this.diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
    this.parameterName = parameterName;
  }

  /** Returns the stable machine-readable query diagnostic. */
  public QueryDiagnostic diagnostic() {
    return diagnostic;
  }

  /**
   * Returns the decoded name of the parameter that failed, or {@code null} if no name is available.
   * A malformed percent escape in a raw name gives {@code null}. A malformed escape in a raw value
   * gives the decoded name, even if it is empty.
   */
  public @Nullable String parameterName() {
    return parameterName;
  }
}
