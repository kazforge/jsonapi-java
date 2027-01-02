package com.kazforge.jsonapi.core.model;

import com.kazforge.jsonapi.core.validation.LocalValidation;
import java.util.List;

/**
 * The value of a present top-level {@code data} member. Use {@link NullData} for {@code "data":
 * null} and a collection variant for {@code "data": []}. A Java {@code null} in {@link
 * JsonApiDocument#data()} omits the member.
 *
 * <p>Single values, collection lists and collection elements must be non-null. Collection variants
 * take immutable snapshots. {@link com.kazforge.jsonapi.core.validation.PrimaryDataContext}
 * describes the endpoint role used to validate these forms.
 */
public sealed interface DocumentData
    permits DocumentData.NullData,
        DocumentData.SingleResource,
        DocumentData.ResourceCollection,
        DocumentData.SingleIdentifier,
        DocumentData.IdentifierCollection {

  /** Explicit JSON {@code null} primary data. */
  record NullData() implements DocumentData {
    public static final NullData INSTANCE = new NullData();
  }

  /** Primary data containing one resource object. */
  record SingleResource(ResourceObject resource) implements DocumentData {
    public SingleResource {
      LocalValidation.requireNonNull(resource, path(), "Resource payload must not be null");
    }
  }

  /** Primary data containing an array of resource objects. */
  record ResourceCollection(List<ResourceObject> resources) implements DocumentData {
    public ResourceCollection {
      resources = LocalValidation.copyRequiredList(resources, path());
    }
  }

  /** Primary data containing one resource identifier. */
  record SingleIdentifier(ResourceIdentifier identifier) implements DocumentData {
    public SingleIdentifier {
      LocalValidation.requireNonNull(identifier, path(), "Identifier payload must not be null");
    }
  }

  /** Primary data containing an array of resource identifiers. */
  record IdentifierCollection(List<ResourceIdentifier> identifiers) implements DocumentData {
    public IdentifierCollection {
      identifiers = LocalValidation.copyRequiredList(identifiers, path());
    }
  }

  private static String path() {
    return "/data";
  }
}
