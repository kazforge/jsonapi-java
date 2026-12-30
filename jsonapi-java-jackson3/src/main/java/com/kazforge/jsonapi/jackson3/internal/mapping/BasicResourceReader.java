package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.core.model.Attributes;
import com.kazforge.jsonapi.core.model.JsonApiMembers;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.Relationship;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.Relationships;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Binds a resource to Jackson input properties using the resolved read mapping. Absent members stay
 * absent and explicit nulls stay present. {@link RelationshipLinkageBinder} owns linkage conversion
 * shared with PATCH.
 *
 * <p>The caller checks the resource type, declared meta targets and create policy first. Identity
 * roles bind independently before attributes, relationships, resource meta and relationship meta.
 * Relationship shape resolution only runs for supplied, bindable linkage.
 *
 * @param <T> relationship target type token
 */
final class BasicResourceReader<T> {

  static final MappingLocation ID_LOCATION = MappingLocation.of(JsonApiMembers.ID);
  static final MappingLocation LID_LOCATION = MappingLocation.of(JsonApiMembers.LID);

  private final RelationshipLinkageBinder.Backend<T, ReadMappingProperty> backend;
  private final RelationshipLinkageBinder<T, ReadMappingProperty> linkageBinder;
  private final Function<String, @Nullable Object> parseIdentifier;

  BasicResourceReader(
      RelationshipLinkageBinder.Backend<T, ReadMappingProperty> backend,
      Function<String, @Nullable Object> parseIdentifier) {
    this.backend = backend;
    this.linkageBinder = new RelationshipLinkageBinder<>(backend);
    this.parseIdentifier = parseIdentifier;
  }

  Map<String, @Nullable Object> readBasic(
      ResourceObject resource, ReadResourceMapping mapping, Class<?> rawType) {
    Map<String, @Nullable Object> properties = new LinkedHashMap<>();
    ReadMappingProperty id = mapping.identifierProperty();
    if (id != null && resource.hasId()) {
      requireBindable(id, rawType);
      bindIdentifier(Objects.requireNonNull(resource.id()), ID_LOCATION, id, properties);
    }
    ReadMappingProperty lid = mapping.localIdProperty();
    if (lid != null && resource.hasLid()) {
      requireBindable(lid, rawType);
      bindIdentifier(Objects.requireNonNull(resource.lid()), LID_LOCATION, lid, properties);
    }
    bindAttributes(resource, mapping, properties, rawType);
    bindRelationships(resource, mapping, properties, rawType);
    bindResourceMeta(resource, mapping, properties, rawType);
    bindRelationshipMeta(resource, mapping, properties, rawType);
    return Collections.unmodifiableMap(properties);
  }

  private void bindIdentifier(
      String wireIdentifier,
      MappingLocation identifierLocation,
      ReadMappingProperty identifierProperty,
      Map<String, @Nullable Object> properties) {
    Object parsed;
    try {
      parsed = parseIdentifier.apply(wireIdentifier);
    } catch (RuntimeException e) {
      throw identifierConversionFailure(backend.rawType(identifierProperty), identifierLocation, e);
    }
    if (parsed == null) {
      throw identifierConversionFailure(
          backend.rawType(identifierProperty), identifierLocation, null);
    }
    // Keep the parsed JSON:API intermediate in the synthetic property map. The adapter's final bean
    // construction applies the target property's fully contextualized deserializer exactly once.
    properties.put(identifierProperty.externalName(), parsed);
  }

  private void bindAttributes(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    if (mapping.attributes().isEmpty()) {
      return;
    }
    Attributes attributes = resource.attributes();
    if (attributes == null) {
      return;
    }
    Map<String, @Nullable Object> members = attributes.attributes();
    for (ReadMappingProperty property : mapping.attributes()) {
      if (!members.containsKey(property.jsonapiName())) {
        continue;
      }
      requireBindable(property, rawType);
      properties.put(property.externalName(), members.get(property.jsonapiName()));
    }
  }

  private void bindRelationships(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    if (mapping.relationships().isEmpty()) {
      return;
    }
    Relationships relationships = resource.relationships();
    if (relationships == null) {
      return;
    }
    for (ReadMappingProperty property : mapping.relationships()) {
      Relationship relationship = relationships.relationships().get(property.jsonapiName());
      RelationshipData data = relationship == null ? null : relationship.data();
      if (data == null) {
        continue;
      }
      requireBindable(property, rawType);
      properties.put(property.externalName(), linkageBinder.bind(property, data));
    }
  }

  private void bindResourceMeta(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    ReadMappingProperty property = mapping.resourceMeta();
    Meta meta = resource.meta();
    if (property == null || meta == null) {
      return;
    }
    requireBindable(property, rawType);
    properties.put(property.externalName(), meta.members());
  }

  private void bindRelationshipMeta(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    if (mapping.relationshipMetaProperties().isEmpty()) {
      return;
    }
    Relationships relationships = resource.relationships();
    if (relationships == null) {
      return;
    }
    for (ReadMappingProperty property : mapping.relationshipMetaProperties()) {
      Relationship relationship = relationships.relationships().get(property.jsonapiName());
      Meta meta = relationship == null ? null : relationship.meta();
      if (meta == null) {
        continue;
      }
      requireBindable(property, rawType);
      properties.put(property.externalName(), meta.members());
    }
  }

  private static void requireBindable(ReadMappingProperty property, Class<?> rawType) {
    if (property.deserializable()) {
      return;
    }
    MappingLocation location = ResolvedTypeSupport.location(property);
    throw new JsonApiMappingException(
        MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY,
        rawType,
        location,
        "Supplied JSON:API member at '"
            + location
            + "' targets property '"
            + property.logicalName()
            + "' without an effective deserialization target on "
            + rawType.getName());
  }

  /**
   * Builds the stable identifier-conversion diagnostic for a supplied identity member.
   *
   * <p>{@code diagnosticClass} is the class reported on the mapping failure, which is deliberately
   * not always the mapped identity property's type. A direct wire-identifier parse failure reports
   * the identity property's raw type, while a backend's construction-failure reclassification
   * reports the containing resource type; both callers share this diagnostic without changing what
   * each reports. Exposed to backend cooperation so the reclassification reports the same
   * identifier-conversion failure without re-deriving its message.
   */
  public static JsonApiMappingException identifierConversionFailure(
      Class<?> diagnosticClass, MappingLocation identifierLocation, @Nullable Throwable cause) {
    String message =
        cause == null
            ? "Identifier converter returned null for the wire identifier at '"
                + identifierLocation
                + "'"
            : "Failed to convert the wire identifier at '"
                + identifierLocation
                + "' for "
                + diagnosticClass.getName();
    return cause == null
        ? new JsonApiMappingException(
            MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED,
            diagnosticClass,
            identifierLocation,
            message)
        : new JsonApiMappingException(
            MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED,
            diagnosticClass,
            identifierLocation,
            message,
            cause);
  }
}
