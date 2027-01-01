package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ErrorObject;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.mapping.DomainData;
import com.kazforge.jsonapi.mapping.IncludedResources;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Members of a bound document, with the same rules for absent and null values as {@link
 * com.kazforge.jsonapi.core.model.JsonApiDocument}. The errors list and additional members map are
 * copied and cannot be modified through the record.
 */
@NullMarked
public record TypedEnvelopeComponents(
    @Nullable DomainData data,
    @Nullable List<ErrorObject> errors,
    @Nullable Meta meta,
    @Nullable JsonApiObject jsonapi,
    @Nullable Links links,
    @Nullable IncludedResources included,
    Map<String, @Nullable Object> additionalMembers) {

  public TypedEnvelopeComponents {
    errors = errors == null ? null : List.copyOf(errors);
    additionalMembers = copyAdditionalMembers(additionalMembers);
  }

  private static Map<String, @Nullable Object> copyAdditionalMembers(
      Map<String, @Nullable Object> members) {
    return Collections.unmodifiableMap(
        new LinkedHashMap<String, @Nullable Object>(Objects.requireNonNull(members, "members")));
  }
}
