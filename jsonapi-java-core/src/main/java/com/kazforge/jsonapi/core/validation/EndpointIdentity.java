package com.kazforge.jsonapi.core.validation;

/**
 * The {@code type} and {@code id} addressed by a resource update endpoint. Callers supply this
 * identity from the route for the optional comparison described by {@link
 * DocumentUsage#UPDATE_REQUEST}.
 */
public record EndpointIdentity(String type, String id) {

  public EndpointIdentity {
    type =
        LocalValidation.requireNonNull(
            type, "/endpointIdentity/type", "Endpoint identity type must not be null");
    id =
        LocalValidation.requireNonNull(
            id, "/endpointIdentity/id", "Endpoint identity id must not be null");
  }
}
