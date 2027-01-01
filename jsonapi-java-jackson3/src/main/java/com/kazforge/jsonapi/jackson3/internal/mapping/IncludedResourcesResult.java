package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.model.ResourceObject;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The included list is {@code null} when inclusion was not requested and empty for an explicit
 * empty request. Exemptions identify included resources reached through relationships whose linkage
 * was removed by a fieldset.
 */
public record IncludedResourcesResult(
    @Nullable List<ResourceObject> included,
    Set<ResourceIdentity> sparseFieldsetLinkageExemptions) {

  public IncludedResourcesResult {
    Objects.requireNonNull(sparseFieldsetLinkageExemptions, "sparseFieldsetLinkageExemptions");
    sparseFieldsetLinkageExemptions = Set.copyOf(sparseFieldsetLinkageExemptions);
  }
}
