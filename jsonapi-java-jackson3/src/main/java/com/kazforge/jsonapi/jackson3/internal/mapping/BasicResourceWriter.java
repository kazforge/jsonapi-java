package com.kazforge.jsonapi.jackson3.internal.mapping;

import static com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceWriter.readValue;
import static com.kazforge.jsonapi.jackson3.internal.mapping.DomainResourceWriter.unwrapOptional;
import static com.kazforge.jsonapi.jackson3.internal.mapping.RelationshipMetaSupport.relationshipLocation;
import static com.kazforge.jsonapi.jackson3.internal.mapping.RelationshipMetaSupport.relationshipMetaLocation;

import com.kazforge.jsonapi.core.model.Attributes;
import com.kazforge.jsonapi.core.model.JsonApiMembers;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.Relationship;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.Relationships;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.core.validation.JsonApiValidationException;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import com.kazforge.jsonapi.representation.FieldPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Applies field selection and identity rules and assembles the resource before decoration. Each
 * relationship's linkage and meta complete before the next relationship is read.
 */
final class BasicResourceWriter {

  private final DomainResourceWriter writer;

  BasicResourceWriter(DomainResourceWriter writer) {
    this.writer = writer;
  }

  /** Validate in request order before reading even the identifier. */
  static @Nullable List<String> validatedFields(
      ResourceMapping mapping, Class<?> ownerClass, EffectiveRepresentation representation) {
    List<String> fields = representation.fieldsFor(mapping.resourceType());
    if (fields == null || fields.isEmpty()) {
      return fields;
    }
    FieldPolicy fieldPolicy = representation.policy().fieldPolicy();
    Set<String> mappedNames = new HashSet<>();
    mapping.attributes().stream().map(MappingProperty::jsonapiName).forEach(mappedNames::add);
    mapping.relationships().stream().map(MappingProperty::jsonapiName).forEach(mappedNames::add);
    for (String name : fields) {
      if (!mappedNames.contains(name)) {
        // Fieldset specification failures have no document member location; the offending field
        // name stays in the message per the mapping-location contract.
        throw JsonApiMappingException.forParameter(
            MappingDiagnostic.INVALID_FIELDSET_FIELD,
            ownerClass,
            "fields[" + mapping.resourceType() + "]",
            "Unknown fieldset field '" + name + "' on " + mapping.resourceType());
      }
      if (!fieldPolicy.allows(mapping.resourceType(), name)) {
        throw JsonApiMappingException.forParameter(
            MappingDiagnostic.DENIED_FIELDSET_FIELD,
            ownerClass,
            "fields[" + mapping.resourceType() + "]",
            "Fieldset field denied for " + mapping.resourceType() + "." + name);
      }
    }
    return fields;
  }

  ResourceObject writeBasic(
      Object resource,
      ResourceMapping mapping,
      @Nullable Set<String> allowedFields,
      boolean allowAbsentIdentity) {
    IdentityValues identity = identityValues(resource, mapping, allowAbsentIdentity);
    Attributes attributes = buildAttributes(resource, mapping, allowedFields);
    Relationships relationships = buildRelationships(resource, mapping, allowedFields);
    ResourceObject base =
        new ResourceObject(
            mapping.resourceType(),
            identity.id(),
            identity.localId(),
            attributes.isEmpty() ? null : attributes,
            relationships.isEmpty() ? null : relationships,
            null,
            null,
            Map.of());
    Meta meta = buildResourceMeta(resource, mapping);
    if (meta == null) {
      return base;
    }
    return base.withMeta(meta);
  }

  ResourceIdentifier identifier(Object domain, ResourceMapping mapping) {
    IdentityValues identity = identityValues(domain, mapping, false);
    return new ResourceIdentifier(
        mapping.resourceType(), identity.id(), identity.localId(), null, Map.of());
  }

  boolean hasIdentity(Object domain, ResourceMapping mapping) {
    return extractIdValue(domain, mapping.identifierProperty()) != null
        || extractLocalIdValue(domain, mapping.localIdProperty()) != null;
  }

  /** Direct linkage and empty values need no target mapping. */
  private RelationshipData relationshipData(
      Object resource, MappingProperty property, @Nullable Object value) {
    RelationshipShape shape = MappingTypeSupport.relationshipShape(property.type());
    if (shape.toMany()) {
      return toManyRelationshipData(resource, property, shape, value);
    }
    return toOneRelationshipData(resource, property, shape, value, -1);
  }

  private RelationshipData toOneRelationshipData(
      Object resource,
      MappingProperty property,
      RelationshipShape shape,
      @Nullable Object rawValue,
      int occurrenceIndex) {
    Object value = unwrapOptional(rawValue);
    if (value == null) {
      return RelationshipData.NullLinkage.INSTANCE;
    }
    return switch (shape) {
      case RelationshipShape.Wrapped wrapped ->
          new RelationshipData.SingleLinkage(
              wrapperIdentifier(resource, property, wrapped, value, occurrenceIndex));
      case RelationshipShape.Reference reference ->
          new RelationshipData.SingleLinkage(
              referenceIdentifier(property, reference, value, occurrenceIndex));
      case RelationshipShape.Ordinary ordinary ->
          ordinaryLinkage(value, ordinary.declaredTarget(), property, occurrenceIndex);
    };
  }

  private RelationshipData ordinaryLinkage(
      Object value, @Nullable JavaType declared, MappingProperty property, int occurrenceIndex) {
    return switch (value) {
      case ResourceIdentifier resourceIdentifier ->
          new RelationshipData.SingleLinkage(resourceIdentifier);
      case RelationshipData relationshipData -> relationshipData;
      default -> {
        JavaType effective =
            occurrenceIndex < 0
                ? writer.resolveToOneTarget(value, declared)
                : writer.effectiveType(
                    value,
                    writer.resolveToManyDeclaredTarget(declared, relationshipLocation(property)));
        yield new RelationshipData.SingleLinkage(identifier(value, writer.mappingFor(effective)));
      }
    };
  }

  private ResourceIdentifier wrapperIdentifier(
      Object resource,
      MappingProperty property,
      RelationshipShape.Wrapped wrapped,
      Object value,
      int occurrenceIndex) {
    if (!(value instanceof RelationshipLinkage<?, ?>(Object target, Object meta))) {
      String valueType = value.getClass().getName();
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
          value.getClass(),
          relationshipLocation(property),
          occurrenceIndex < 0
              ? "Relationship '"
                  + property.logicalName()
                  + "' requires RelationshipLinkage values, got "
                  + valueType
              : "To-many RelationshipLinkage collection contains " + valueType);
    }
    RelationshipData mappedTarget =
        toOneRelationshipData(resource, property, wrapped.targetShape(), target, occurrenceIndex);
    return requireWrapperSingleIdentifier(
        resource, property, mappedTarget, meta, wrapped.meta(), occurrenceIndex);
  }

  private RelationshipData toManyRelationshipData(
      Object resource, MappingProperty property, RelationshipShape shape, @Nullable Object value) {
    if (value == null) {
      return RelationshipData.IdentifierCollectionLinkage.empty();
    }
    MappingLocation location = relationshipLocation(property);
    List<@Nullable Object> items = materializeToMany(value, location);
    if (!(shape instanceof RelationshipShape.Ordinary ordinary)) {
      return toManyOccurrenceLinkage(resource, property, shape, items);
    }
    return ordinaryCollectionLinkage(items, ordinary.declaredTarget(), location);
  }

  private RelationshipData ordinaryCollectionLinkage(
      List<@Nullable Object> items, @Nullable JavaType declaredTarget, MappingLocation location) {
    if (items.isEmpty()) {
      return RelationshipData.IdentifierCollectionLinkage.empty();
    }
    List<ResourceIdentifier> identifiers = new ArrayList<>();
    List<Object> domainObjects = new ArrayList<>();
    for (Object item : items) {
      if (item == null) {
        continue;
      }
      if (item instanceof ResourceIdentifier resourceIdentifier) {
        identifiers.add(resourceIdentifier);
      } else {
        domainObjects.add(item);
      }
    }
    if (!identifiers.isEmpty()) {
      if (!domainObjects.isEmpty()) {
        throw mixedToManyElements(domainObjects.getFirst(), location);
      }
      return new RelationshipData.IdentifierCollectionLinkage(identifiers);
    }
    if (domainObjects.isEmpty()) {
      return RelationshipData.IdentifierCollectionLinkage.empty();
    }
    JavaType declared = writer.resolveToManyDeclaredTarget(declaredTarget, location);
    for (Object target : domainObjects) {
      JavaType effective = writer.effectiveType(target, declared);
      identifiers.add(identifier(target, writer.mappingFor(effective)));
    }
    return new RelationshipData.IdentifierCollectionLinkage(identifiers);
  }

  private RelationshipData toManyOccurrenceLinkage(
      Object resource,
      MappingProperty property,
      RelationshipShape shape,
      List<@Nullable Object> items) {
    List<ResourceIdentifier> identifiers = new ArrayList<>();
    for (Object item : items) {
      Object occurrence = shape instanceof RelationshipShape.Wrapped ? unwrapOptional(item) : item;
      if (occurrence == null) {
        continue;
      }
      int index = identifiers.size();
      ResourceIdentifier identifier =
          switch (shape) {
            case RelationshipShape.Wrapped wrapped ->
                wrapperIdentifier(resource, property, wrapped, occurrence, index);
            case RelationshipShape.Reference reference ->
                referenceIdentifier(property, reference, occurrence, index);
            case RelationshipShape.Ordinary ignored ->
                throw new IllegalStateException("Expected a mapped occurrence shape");
          };
      identifiers.add(identifier);
    }
    return new RelationshipData.IdentifierCollectionLinkage(identifiers);
  }

  private ResourceIdentifier referenceIdentifier(
      MappingProperty property, RelationshipShape.Reference reference, Object value, int index) {
    MappingLocation data = relationshipLocation(property);
    MappingLocation location = index < 0 ? data : data.append(Integer.toString(index));
    return writer.referenceIdentifier(value, reference.declaredReference(), location);
  }

  /**
   * Requires to-one linkage for one wrapper occurrence before wrapper meta is considered, then
   * applies identifier-meta enrichment only when the occurrence carries a meta value. Explicit-null
   * and collection targets fail consistently at the occurrence's identifier-meta location,
   * including when the wrapper meta is absent.
   */
  private ResourceIdentifier requireWrapperSingleIdentifier(
      Object resource,
      MappingProperty property,
      RelationshipData mappedTarget,
      @Nullable Object occurrenceMeta,
      JavaType declaredMetaType,
      int occurrenceIndex) {
    String relationshipName = property.jsonapiName();
    if (!(mappedTarget instanceof RelationshipData.SingleLinkage(ResourceIdentifier identifier))) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_IDENTIFIER_META_TARGET,
          resource.getClass(),
          identifierMetaLocation(relationshipName, occurrenceIndex),
          "RelationshipLinkage requires a mappable target for relationship '"
              + relationshipName
              + "'");
    }
    if (occurrenceMeta == null) {
      return identifier;
    }
    return overlayIdentifierMeta(
        resource, relationshipName, occurrenceIndex, declaredMetaType, occurrenceMeta, identifier);
  }

  /**
   * Applies one wrapper occurrence's identifier meta onto the mapped to-one identifier.
   * Non-emission leaves the identifier's own meta in place, an emitted JSON null is an
   * authoritative overlay that clears it, an emitted object replaces it wholesale, any other
   * emitted shape fails, and conversion failures keep the stable identifier-meta diagnostics at the
   * occurrence's location.
   */
  private ResourceIdentifier overlayIdentifierMeta(
      Object resource,
      String relationshipName,
      int occurrenceIndex,
      JavaType declaredMetaType,
      Object occurrenceMeta,
      ResourceIdentifier identifier) {
    MappingLocation location = identifierMetaLocation(relationshipName, occurrenceIndex);
    MemberConversion converted;
    try {
      converted = writer.convertIdentifierMeta(declaredMetaType, occurrenceMeta);
    } catch (RuntimeException e) {
      throw new JsonApiMappingException(
          MappingDiagnostic.INVALID_META_TARGET,
          resource.getClass(),
          location,
          "Failed to convert identifier meta for relationship '" + relationshipName + "'",
          e);
    }
    if (!converted.emitted()) {
      return identifier;
    }
    return IdentifierMetaSupport.withMeta(
        identifier, metaFromConverted(converted.value(), resource, location));
  }

  // The Iterable loop directly builds the same ordered, mutable, null-tolerant snapshot as the
  // other branches.
  @SuppressWarnings("java:S9391")
  static List<@Nullable Object> materializeToMany(
      Object value, @Nullable MappingLocation relationshipLocation) {
    return switch (value) {
      case List<?> list -> {
        List<Object> result = new ArrayList<>(list.size());
        result.addAll(list);
        yield result;
      }
      case Object[] array -> {
        List<Object> result = new ArrayList<>(array.length);
        Collections.addAll(result, array);
        yield result;
      }
      case Iterable<?> iterable -> {
        List<Object> result = new ArrayList<>();
        for (Object item : iterable) {
          result.add(item);
        }
        yield result;
      }
      default -> throw unsupportedToManyValue(value, relationshipLocation);
    };
  }

  /**
   * Inclusion traversal has no JSON:API member coordinate for this value, so a null location uses
   * the location-less diagnostic; write-side materialization supplies the relationship data
   * pointer.
   */
  private static JsonApiMappingException unsupportedToManyValue(
      Object value, @Nullable MappingLocation relationshipLocation) {
    String message =
        "To-many relationship value is not a supported collection type: "
            + value.getClass().getName();
    if (relationshipLocation == null) {
      return JsonApiMappingException.withoutLocation(
          MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE, value.getClass(), message);
    }
    return new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
        value.getClass(),
        relationshipLocation,
        message);
  }

  private static MappingLocation identifierMetaLocation(
      String relationshipName, int occurrenceIndex) {
    return occurrenceIndex < 0
        ? IdentifierMetaSupport.identifierMetaLocation(relationshipName)
        : IdentifierMetaSupport.identifierMetaLocation(relationshipName, occurrenceIndex);
  }

  private static JsonApiMappingException mixedToManyElements(
      Object firstNonResourceIdentifier, MappingLocation relationshipLocation) {
    return new JsonApiMappingException(
        MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE,
        firstNonResourceIdentifier.getClass(),
        relationshipLocation,
        "Mixed element types in to-many relationship collection: expected ResourceIdentifier, got "
            + firstNonResourceIdentifier.getClass().getName());
  }

  private IdentityValues identityValues(
      Object domain, ResourceMapping mapping, boolean allowAbsentIdentity) {
    String id = extractIdValue(domain, mapping.identifierProperty());
    String localId = extractLocalIdValue(domain, mapping.localIdProperty());
    if (!allowAbsentIdentity && id == null && localId == null) {
      throw missingIdentity(domain, mapping);
    }
    return new IdentityValues(id, localId);
  }

  private @Nullable String extractIdValue(
      Object domain, @Nullable MappingProperty identifierProperty) {
    return identityValue(domain, identifierProperty, JsonApiMembers.ID, "Identifier");
  }

  private @Nullable String extractLocalIdValue(
      Object domain, @Nullable MappingProperty localIdProperty) {
    return identityValue(domain, localIdProperty, JsonApiMembers.LID, "Local-id");
  }

  private @Nullable String identityValue(
      Object domain, @Nullable MappingProperty property, String wireName, String roleLabel) {
    if (property == null) {
      return null;
    }
    Object value = unwrapOptional(readValue(domain, property));
    if (value == null) {
      return null;
    }
    String converted = writer.convertIdentifier(value);
    if (converted == null) {
      throw missingIdentifier(
          domain.getClass(),
          MappingLocation.of(wireName),
          roleLabel + " converter returned null for property '" + property.logicalName() + "'");
    }
    return converted;
  }

  private static JsonApiMappingException missingIdentity(Object domain, ResourceMapping mapping) {
    MappingProperty idProperty = mapping.identifierProperty();
    if (idProperty != null) {
      return missingIdentifier(
          domain.getClass(),
          MappingLocation.of(JsonApiMembers.ID),
          "Identifier property '" + idProperty.logicalName() + "' is null");
    }
    // The resolver guarantees at least one identity role, so a missing id role implies a lid role.
    MappingProperty localIdProperty = Objects.requireNonNull(mapping.localIdProperty(), "localId");
    return missingIdentifier(
        domain.getClass(),
        MappingLocation.of(JsonApiMembers.LID),
        "Local-id property '" + localIdProperty.logicalName() + "' is null");
  }

  private static JsonApiMappingException missingIdentifier(
      Class<?> type, MappingLocation location, String message) {
    return new JsonApiMappingException(
        MappingDiagnostic.MISSING_IDENTIFIER, type, location, message);
  }

  private Attributes buildAttributes(
      Object resource, ResourceMapping mapping, @Nullable Set<String> allowedFields) {
    if (mapping.attributes().isEmpty()) {
      return Attributes.empty();
    }
    Map<String, @Nullable Object> attributes = new LinkedHashMap<>();
    for (MappingProperty property : mapping.attributes()) {
      if (allowedFields == null || allowedFields.contains(property.jsonapiName())) {
        MemberConversion converted = writer.convertAttribute(resource, mapping, property);
        if (converted.emitted()) {
          attributes.put(property.jsonapiName(), converted.value());
        }
      }
    }
    return Attributes.ofAttributes(attributes);
  }

  /**
   * Applies the single mapped resource-meta property independently of any fieldset, after
   * attributes and relationships are built.
   */
  private @Nullable Meta buildResourceMeta(Object resource, ResourceMapping mapping) {
    MappingProperty property = mapping.resourceMeta();
    if (property == null) {
      return null;
    }
    return buildWholeMeta(
        resource, mapping, property, RelationshipMetaSupport.resourceMetaLocation());
  }

  /**
   * Filters the mapped relationships by the selected fields, then builds each selected relationship
   * in declaration order: read and normalize linkage, then convert and attach the matched
   * relationship meta.
   */
  private Relationships buildRelationships(
      Object resource, ResourceMapping mapping, @Nullable Set<String> allowedFields) {
    if (mapping.relationships().isEmpty()) {
      return Relationships.empty();
    }
    Map<String, @Nullable Relationship> relationships = new LinkedHashMap<>();
    for (MappingProperty property : mapping.relationships()) {
      if (allowedFields == null || allowedFields.contains(property.jsonapiName())) {
        relationships.put(property.jsonapiName(), buildRelationship(resource, mapping, property));
      }
    }
    return Relationships.ofRelationships(relationships);
  }

  private Relationship buildRelationship(
      Object resource, ResourceMapping mapping, MappingProperty property) {
    Object value = readValue(resource, property);
    RelationshipData linkage = relationshipData(resource, property, value);
    Meta meta = null;
    MappingProperty metaProperty = mapping.relationshipMetaFor(property.jsonapiName());
    if (metaProperty != null) {
      meta =
          buildWholeMeta(
              resource, mapping, metaProperty, relationshipMetaLocation(property.jsonapiName()));
    }
    return new Relationship(linkage, null, meta, Map.of());
  }

  /**
   * Converts one present whole-meta property value into a core {@link Meta}. The converted result
   * must be a {@link Map}; scalar/array/non-object runtime values fail with a stable meta
   * diagnostic (never a leaked cast or core-validation failure). Failures report the
   * location-specific {@code metaLocation}.
   */
  private @Nullable Meta buildWholeMeta(
      Object resource,
      ResourceMapping mapping,
      MappingProperty property,
      MappingLocation metaLocation) {
    Object rawValue = readValue(resource, property);
    Object value = unwrapOptional(rawValue);
    if (value == null) {
      return null;
    }
    MemberConversion converted;
    try {
      converted = writer.convertMember(resource, mapping, property, rawValue, value);
    } catch (RuntimeException e) {
      throw metaValueFailure(resource, metaLocation, "Failed to convert meta value", e);
    }
    if (!converted.emitted()) {
      return null;
    }
    Object convertedValue = converted.value();
    if (!(convertedValue instanceof Map<?, ?> map)) {
      throw metaValueFailure(
          resource,
          metaLocation,
          "Converted meta value is not an object (expected a JSON object, got "
              + convertedTypeName(convertedValue)
              + ")",
          null);
    }
    try {
      return Meta.of(castMembers(map, resource, metaLocation));
    } catch (JsonApiValidationException e) {
      throw metaValueFailure(resource, metaLocation, "Invalid meta members", e);
    }
  }

  /**
   * Builds identifier meta from a converted wrapper value. A converted Java null is the
   * authoritative emitted-JSON-null overlay that clears existing identifier meta; any other
   * non-{@link Map} value fails at the occurrence's identifier-meta location.
   */
  private @Nullable Meta metaFromConverted(
      @Nullable Object converted, Object resource, MappingLocation metaLocation) {
    if (converted == null) {
      return null;
    }
    if (!(converted instanceof Map<?, ?> map)) {
      throw metaValueFailure(
          resource,
          metaLocation,
          "Converted identifier meta value is not an object (expected a JSON object, got "
              + convertedTypeName(converted)
              + ")",
          null);
    }
    try {
      return Meta.of(castMembers(map, resource, metaLocation));
    } catch (JsonApiValidationException e) {
      throw metaValueFailure(resource, metaLocation, "Invalid identifier meta members", e);
    }
  }

  private static String convertedTypeName(@Nullable Object converted) {
    return converted == null ? "null" : converted.getClass().getName();
  }

  /**
   * Rebuilds the converted meta value into a string-keyed member map. Configured whole-meta
   * conversion targets {@code Object.class}, which normally yields string keys, so the non-string
   * branch keeps the stable {@link MappingDiagnostic#INVALID_META_TARGET} diagnostic at the known
   * {@code metaLocation} instead of leaking a class cast or a core-validation failure when
   * conversion produces non-string keys.
   */
  private static Map<String, Object> castMembers(
      Map<?, ?> map, Object resource, MappingLocation metaLocation) {
    Map<String, Object> members = new LinkedHashMap<>();
    for (Map.Entry<?, ?> entry : map.entrySet()) {
      Object key = entry.getKey();
      if (!(key instanceof String stringKey)) {
        throw new JsonApiMappingException(
            MappingDiagnostic.INVALID_META_TARGET,
            resource.getClass(),
            metaLocation,
            "Meta object key is not a string: " + key);
      }
      members.put(stringKey, entry.getValue());
    }
    return members;
  }

  private static JsonApiMappingException metaValueFailure(
      Object resource, MappingLocation metaLocation, String message, @Nullable Throwable cause) {
    return cause == null
        ? new JsonApiMappingException(
            MappingDiagnostic.INVALID_META_TARGET, resource.getClass(), metaLocation, message)
        : new JsonApiMappingException(
            MappingDiagnostic.INVALID_META_TARGET,
            resource.getClass(),
            metaLocation,
            message,
            cause);
  }

  /** Extracted identity-role values; either may be null when its member is absent. */
  private record IdentityValues(@Nullable String id, @Nullable String localId) {}
}
