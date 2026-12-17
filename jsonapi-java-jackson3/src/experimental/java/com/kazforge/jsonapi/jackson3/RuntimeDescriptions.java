package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.api.JsonApi;
import com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription;
import java.lang.reflect.Type;
import java.util.Optional;

/**
 * Experimental access to the configured mapping for one resolved resource type and operation.
 * Unsupported mappings return empty. Invalid declarations retain their mapping diagnostics.
 */
public final class RuntimeDescriptions {
  private RuntimeDescriptions() {}

  public static Optional<ResourceDescription> describe(
      JsonApi runtime, Type type, ResourceDescription.Use use) {
    if (!(runtime instanceof Jackson3JsonApi)) return Optional.empty();
    return switch (use) {
      case CREATE_READ -> ((Jackson3JsonApiResources) runtime.resources()).describeCreate(type);
      case TYPED_PATCH -> ((Jackson3JsonApiPatches) runtime.patches()).describe(type);
      case RESOURCE_WRITE -> ((Jackson3JsonApiResources) runtime.resources()).describe(type);
    };
  }
}
