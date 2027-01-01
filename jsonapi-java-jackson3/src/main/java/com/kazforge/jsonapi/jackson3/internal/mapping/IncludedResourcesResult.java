package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.model.ResourceObject;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The included list is {@code null} if there was no include request and empty if the request
 * explicitly asked for no includes. A sparse-fieldset exemption marks an included resource that was
 * reached through a relationship whose linkage the fieldset omitted.
 */
public record IncludedResourcesResult(
    @Nullable List<ResourceObject> included,
    Set<ResourceIdentity> sparseFieldsetLinkageExemptions) {

  public IncludedResourcesResult {
    Objects.requireNonNull(sparseFieldsetLinkageExemptions, "sparseFieldsetLinkageExemptions");
    sparseFieldsetLinkageExemptions = Set.copyOf(sparseFieldsetLinkageExemptions);
  }
}
