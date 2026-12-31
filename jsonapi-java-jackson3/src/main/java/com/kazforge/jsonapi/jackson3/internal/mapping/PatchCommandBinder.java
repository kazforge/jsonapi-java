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
import com.kazforge.jsonapi.patch.PatchChange;
import com.kazforge.jsonapi.patch.PatchCommand;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Binds id, then resource meta, attributes and relationships. Within each group, changes follow
 * wire order. Relationship meta follows its linkage only when data is supplied.
 */
final class PatchCommandBinder {

  private static final MappingLocation ID_LOCATION = MappingLocation.of(JsonApiMembers.ID);

  private final PatchMemberConverter converter;
  private final StructuredValueBinder structured;
  private final RelationshipLinkageBinder<JavaType, ReadMappingProperty> linkageBinder;

  PatchCommandBinder(
      PatchMemberConverter converter,
      StructuredValueBinder structured,
      RelationshipLinkageBinder<JavaType, ReadMappingProperty> linkageBinder) {
    this.converter = converter;
    this.structured = structured;
    this.linkageBinder = linkageBinder;
  }

  <T> PatchCommand<T> bind(
      ResourceObject resource, ReadResourceMapping mapping, JavaType beanType, Class<T> rawType) {
    Object identity = convertIdentity(resource, mapping, beanType, rawType);
    List<PatchChange> changes = new ArrayList<>();
    bindResourceMeta(resource, mapping, beanType, changes);
    bindAttributes(resource, mapping, beanType, changes);
    bindRelationships(resource, mapping, beanType, changes);
    return new PatchCommand<>(rawType, identity, changes);
  }

  private Object convertIdentity(
      ResourceObject resource, ReadResourceMapping mapping, JavaType beanType, Class<?> rawType) {
    ReadMappingProperty identifier = mapping.identifierProperty();
    if (identifier == null || !resource.hasId()) {
      throw new JsonApiMappingException(
          MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED,
          rawType,
          ID_LOCATION,
          "Resource update identity requires a non-null id at '" + ID_LOCATION + "'");
    }
    identifier.requireDeserializable(rawType);
    return converter.convertIdentity(
        Objects.requireNonNull(resource.id()), identifier, beanType, rawType);
  }

  private void bindResourceMeta(
      ResourceObject resource,
      ReadResourceMapping mapping,
      JavaType beanType,
      List<PatchChange> changes) {
    ReadMappingProperty property = mapping.resourceMeta();
    Meta meta = resource.meta();
    if (property == null || meta == null) {
      return;
    }
    Object value = bindMember(property, meta.members(), beanType);
    changes.add(
        new PatchChange.ResourceMetaChange(JsonApiMembers.META, property.logicalName(), value));
  }

  private void bindAttributes(
      ResourceObject resource,
      ReadResourceMapping mapping,
      JavaType beanType,
      List<PatchChange> changes) {
    Attributes attributes = resource.attributes();
    if (attributes == null || mapping.attributes().isEmpty()) {
      return;
    }
    var byName = byJsonapiName(mapping.attributes());
    for (var entry : attributes.attributes().entrySet()) {
      ReadMappingProperty property = byName.get(entry.getKey());
      if (property == null) {
        continue;
      }
      Object value = bindMember(property, entry.getValue(), beanType);
      changes.add(
          new PatchChange.AttributeChange(property.jsonapiName(), property.logicalName(), value));
    }
  }

  private void bindRelationships(
      ResourceObject resource,
      ReadResourceMapping mapping,
      JavaType beanType,
      List<PatchChange> changes) {
    Relationships relationships = resource.relationships();
    if (relationships == null || mapping.relationships().isEmpty()) {
      return;
    }
    var byName = byJsonapiName(mapping.relationships());
    var metaByTarget = byJsonapiName(mapping.relationshipMetaProperties());
    for (var entry : relationships.relationships().entrySet()) {
      ReadMappingProperty property = byName.get(entry.getKey());
      Relationship relationship = entry.getValue();
      RelationshipData data = relationship.data();
      if (property == null || data == null) {
        continue;
      }
      property.requireDeserializable(beanType.getRawClass());
      Object value = converter.coerceRelationship(property, linkageBinder.bind(property, data));
      changes.add(
          new PatchChange.RelationshipChange(
              property.jsonapiName(), property.logicalName(), value));

      ReadMappingProperty metaProperty = metaByTarget.get(entry.getKey());
      Meta meta = relationship.meta();
      if (metaProperty != null && meta != null) {
        Object metaValue = bindMember(metaProperty, meta.members(), beanType);
        changes.add(
            new PatchChange.RelationshipMetaChange(
                metaProperty.jsonapiName(), metaProperty.logicalName(), metaValue));
      }
    }
  }

  private static Map<String, ReadMappingProperty> byJsonapiName(
      List<ReadMappingProperty> properties) {
    if (properties.isEmpty()) {
      return Map.of();
    }
    Map<String, ReadMappingProperty> byName = HashMap.newHashMap(properties.size());
    for (var property : properties) {
      byName.put(property.jsonapiName(), property);
    }
    return byName;
  }

  private @Nullable Object bindMember(
      ReadMappingProperty property, @Nullable Object rawValue, JavaType beanType) {
    Class<?> rawType = beanType.getRawClass();
    property.requireDeserializable(rawType);
    MappingLocation location = ResolvedTypeSupport.location(property);
    boolean attribute = property.role() == PropertyRole.ATTRIBUTE;
    JavaType declaredType = property.type();
    if (attribute && rawValue == null) {
      return converter.convertAttribute(property, null, declaredType, rawType, beanType, location);
    }
    StructuredPatchBinder.LowLevelKind kind =
        structured.lowLevelKind(
            declaredType,
            rawValue,
            property.serializationMember(),
            property.definition().getMutator(),
            location,
            rawType);
    if (kind == StructuredPatchBinder.LowLevelKind.RECURSE) {
      return structured.bindLowLevelStructured(rawValue, declaredType, location, rawType);
    }
    JavaType targetType = PatchMemberConverter.unwrapPatchPresence(declaredType);
    return attribute
        ? converter.convertAttribute(property, rawValue, targetType, rawType, beanType, location)
        : converter.convertWholeMeta(property, rawValue, targetType, beanType, location, rawType);
  }
}
