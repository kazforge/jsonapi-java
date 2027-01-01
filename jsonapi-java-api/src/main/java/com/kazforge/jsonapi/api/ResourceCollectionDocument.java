package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.ResourceObject;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Resource DTOs with top-level document members.
 *
 * <p>{@link #resources()} is always the present primary {@code data} array in wire order; an empty
 * list preserves {@code "data": []} and never means absent data. Top-level members and included
 * resources follow the same rules as {@link ResourceDocument}.
 */
public record ResourceCollectionDocument<T>(
    List<T> resources,
    @Nullable Meta meta,
    @Nullable Links links,
    @Nullable JsonApiObject jsonapi,
    @Nullable List<ResourceObject> included) {

  public ResourceCollectionDocument {
    Objects.requireNonNull(resources, "resources");
    for (T resource : resources) {
      Objects.requireNonNull(resource, "resources element");
    }
    resources = List.copyOf(resources);
    if (included != null) {
      for (ResourceObject includedResource : included) {
        Objects.requireNonNull(includedResource, "included element");
      }
      included = List.copyOf(included);
    }
  }
}
