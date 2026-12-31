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
import com.kazforge.jsonapi.jackson3.internal.mapping.StructuredPatchBinder.Scope;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Assembles the synthetic PATCH input in diagnostic order, before Jackson constructs the DTO. */
final class TypedPatchBinder {
  static final MappingLocation ID_LOCATION = MappingLocation.of(JsonApiMembers.ID);
  private static final MappingLocation ATTRIBUTES_LOCATION =
      MappingLocation.of(JsonApiMembers.ATTRIBUTES);
  private static final MappingLocation RELATIONSHIPS_LOCATION =
      MappingLocation.of(JsonApiMembers.RELATIONSHIPS);

  private final PatchMemberConverter converter;
  private final StructuredPatchBinder structured;
  private final RelationshipLinkageBinder linkageBinder;

  TypedPatchBinder(
      PatchMemberConverter converter,
      StructuredPatchBinder structured,
      RelationshipLinkageBinder linkageBinder) {
    this.converter = converter;
    this.structured = structured;
    this.linkageBinder = linkageBinder;
  }

  Map<String, @Nullable Object> bind(
      ResourceObject resource, ReadResourceMapping mapping, Class<?> rawType) {
    Map<String, @Nullable Object> properties = new LinkedHashMap<>();
    bindIdentity(resource, mapping, properties, rawType);
    bindAttributes(resource, mapping, properties, rawType);
    bindRelationships(resource, mapping, properties, rawType);
    bindResourceMeta(resource, mapping, properties, rawType);
    bindRelationshipMeta(resource, mapping, properties, rawType);
    return properties;
  }

  private void bindIdentity(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    ReadMappingProperty identifier = mapping.identifierProperty();
    if (identifier == null || !resource.hasId()) {
      throw new JsonApiMappingException(
          MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED,
          rawType,
          ID_LOCATION,
          "Resource update identity requires a non-null id at '" + ID_LOCATION + "'");
    }
    Object identity = converter.parseIdentity(Objects.requireNonNull(resource.id()), rawType);
    properties.put(identifier.externalName(), identity);
  }

  private void bindAttributes(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    Attributes attributes = resource.attributes();
    Map<String, @Nullable Object> supplied =
        attributes == null ? Map.of() : attributes.attributes();
    requireKnownMembers(
        supplied.keySet(), mapping.attributes(), rawType, ATTRIBUTES_LOCATION, "attribute");
    // The scope only controls validation of wrappers behind an atomic boundary.
    // Presence semantics are always selected per property.
    Scope scope =
        mapping.attributes().stream()
                .filter(mapping::patchBindable)
                .allMatch(property -> WrapperCustomization.isPatchPresence(property.type()))
            ? Scope.WRAPPED_ATTRIBUTES
            : Scope.CHECK_REPLACEMENTS;
    for (ReadMappingProperty property : mapping.attributes()) {
      boolean present = supplied.containsKey(property.jsonapiName());
      if (shouldSkip(mapping, property, present, rawType)) {
        continue;
      }
      Object value =
          present
              ? structured.typedMemberValue(
                  supplied.get(property.jsonapiName()),
                  property.type(),
                  ResolvedTypeSupport.location(property),
                  rawType,
                  scope)
              : null;
      properties.put(
          property.externalName(),
          WrapperCustomization.isPatchPresence(property.type())
              ? new PresenceMarker(property.type(), present, value)
              : value);
    }
  }

  private void bindRelationships(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    Relationships relationships = resource.relationships();
    Map<String, Relationship> supplied =
        relationships == null ? Map.of() : relationships.relationships();
    requireKnownMembers(
        supplied.keySet(),
        mapping.relationships(),
        rawType,
        RELATIONSHIPS_LOCATION,
        "relationship");
    for (ReadMappingProperty property : mapping.relationships()) {
      Relationship relationship = supplied.get(property.jsonapiName());
      RelationshipData data = relationship == null ? null : relationship.data();
      if (shouldSkip(mapping, property, data != null, rawType)) {
        continue;
      }
      // Missing data on the non-revalidating path is omission. Null linkage is supplied data.
      Object value =
          data == null
              ? null
              : linkageBinder.bind(property, property.type().containedType(0), data);
      properties.put(
          property.externalName(), new PresenceMarker(property.type(), data != null, value));
    }
  }

  /**
   * Binds supplied resource meta as a {@code PatchPresence} member. Supplied meta without a
   * declared {@code @JsonApiMeta} member is rejected on the strict typed path.
   */
  private void bindResourceMeta(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    ReadMappingProperty property = mapping.resourceMeta();
    if (property == null) {
      if (resource.meta() != null) {
        throw unknownPatchMember(
            rawType, RelationshipMetaSupport.resourceMetaLocation(), "meta", JsonApiMembers.META);
      }
      return;
    }
    bindMeta(mapping, property, resource.meta(), properties, rawType);
  }

  /**
   * Binds supplied relationship meta for each mapped relationship-meta member. Meta participates
   * only when the relationship carries {@code data}; supplied meta for a mapped relationship
   * without a declared {@code @JsonApiRelationshipMeta} member is rejected on the strict typed
   * path.
   */
  private void bindRelationshipMeta(
      ResourceObject resource,
      ReadResourceMapping mapping,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    Relationships relationships = resource.relationships();
    Map<String, Relationship> supplied =
        relationships == null ? Map.of() : relationships.relationships();
    if (!supplied.isEmpty()) {
      var metaByTarget = wireNames(mapping.relationshipMetaProperties());
      for (Map.Entry<String, Relationship> entry : supplied.entrySet()) {
        Relationship relationship = entry.getValue();
        if (relationship.data() != null
            && relationship.meta() != null
            && !metaByTarget.contains(entry.getKey())) {
          throw unknownPatchMember(
              rawType,
              RelationshipMetaSupport.relationshipMetaLocation(entry.getKey()),
              "relationship meta",
              entry.getKey());
        }
      }
    }
    for (ReadMappingProperty property : mapping.relationshipMetaProperties()) {
      Relationship relationship = supplied.get(property.jsonapiName());
      var meta = relationship == null || relationship.data() == null ? null : relationship.meta();
      bindMeta(mapping, property, meta, properties, rawType);
    }
  }

  private void bindMeta(
      ReadResourceMapping mapping,
      ReadMappingProperty property,
      @Nullable Meta meta,
      Map<String, @Nullable Object> properties,
      Class<?> rawType) {
    if (shouldSkip(mapping, property, meta != null, rawType)) {
      return;
    }
    Object value =
        meta == null
            ? null
            : structured.typedMemberValue(
                meta.members(),
                property.type(),
                ResolvedTypeSupport.location(property),
                rawType,
                Scope.META);
    properties.put(
        property.externalName(), new PresenceMarker(property.type(), meta != null, value));
  }

  private static void requireKnownMembers(
      Set<String> supplied,
      List<ReadMappingProperty> properties,
      Class<?> rawType,
      MappingLocation container,
      String kind) {
    if (supplied.isEmpty()) {
      return;
    }
    var names = wireNames(properties);
    for (String name : supplied) {
      if (!names.contains(name)) {
        throw unknownPatchMember(rawType, container.append(name), kind, name);
      }
    }
  }

  private static Set<String> wireNames(List<ReadMappingProperty> properties) {
    if (properties.isEmpty()) {
      return Set.of();
    }
    Set<String> names = HashSet.newHashSet(properties.size());
    for (var property : properties) {
      names.add(property.jsonapiName());
    }
    return names;
  }

  private static JsonApiMappingException unknownPatchMember(
      Class<?> rawType, MappingLocation path, String kind, String name) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNKNOWN_PATCH_MEMBER,
        rawType,
        path,
        "Unknown supplied " + kind + " '" + name + "' for PATCH DTO " + rawType.getName());
  }

  private static boolean shouldSkip(
      ReadResourceMapping mapping,
      ReadMappingProperty property,
      boolean present,
      Class<?> rawType) {
    if (mapping.patchBindable(property)) {
      return false;
    }
    if (!present) {
      return true;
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
}
