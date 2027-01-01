package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.JsonApiMembers;
import java.util.Objects;
import org.jspecify.annotations.NullMarked;

/**
 * The logical name identifies the Java property and matches relationship-meta declarations to their
 * targets. The external name is Jackson's configured property key for conversion and construction.
 * The JSON:API name is the wire name: {@code id}, {@code lid}, {@code meta}, or the external name
 * for attributes and relationships. Resolved relationship meta uses the target relationship's wire
 * name while keeping its own external name for construction.
 */
@NullMarked
record SemanticProperty(
    PropertyRole role, String logicalName, String externalName, String jsonapiName) {

  public SemanticProperty {
    Objects.requireNonNull(role, "role");
    Objects.requireNonNull(logicalName, "logicalName");
    Objects.requireNonNull(externalName, "externalName");
    Objects.requireNonNull(jsonapiName, "jsonapiName");
    requireRoleNameInvariant(role, externalName, jsonapiName);
  }

  private static void requireRoleNameInvariant(
      PropertyRole role, String externalName, String jsonapiName) {
    switch (role) {
      case ID -> requireFixedJsonapiName(role, jsonapiName, JsonApiMembers.ID);
      case LOCAL_ID -> requireFixedJsonapiName(role, jsonapiName, JsonApiMembers.LID);
      case RESOURCE_META -> requireFixedJsonapiName(role, jsonapiName, JsonApiMembers.META);
      case ATTRIBUTE, RELATIONSHIP -> requireExternalName(role, externalName, jsonapiName);
      case RELATIONSHIP_META -> requireResolvedRelationshipMeta(jsonapiName);
    }
  }

  private static void requireFixedJsonapiName(
      PropertyRole role, String jsonapiName, String expectedName) {
    if (!expectedName.equals(jsonapiName)) {
      throw new IllegalArgumentException(
          role + " JSON:API name must be '" + expectedName + "', was '" + jsonapiName + "'");
    }
  }

  private static void requireExternalName(
      PropertyRole role, String externalName, String jsonapiName) {
    if (!jsonapiName.equals(externalName)) {
      throw new IllegalArgumentException(
          role
              + " JSON:API name must equal the backend external name '"
              + externalName
              + "', was '"
              + jsonapiName
              + "'");
    }
  }

  private static void requireResolvedRelationshipMeta(String jsonapiName) {
    if (jsonapiName.isEmpty()) {
      throw new IllegalArgumentException(
          "RELATIONSHIP_META is valid only in resolved form and requires a non-empty target JSON:API"
              + " name");
    }
  }
}
