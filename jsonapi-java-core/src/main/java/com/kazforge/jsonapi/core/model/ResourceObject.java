package com.kazforge.jsonapi.core.model;

import com.kazforge.jsonapi.core.internal.AdditionalMembers;
import com.kazforge.jsonapi.core.internal.JsonPointers;
import com.kazforge.jsonapi.core.validation.LocalValidation;
import com.kazforge.jsonapi.core.validation.MemberNames;
import com.kazforge.jsonapi.core.validation.ValidationRuleCode;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A JSON:API resource object. {@code id} and {@code lid} are independent and both may be absent at
 * construction. {@link com.kazforge.jsonapi.core.validation.DocumentUsage} describes when
 * whole-document validation allows an absent {@code id}.
 *
 * <p>Attributes and relationships share a field namespace. A name in one cannot also occur in the
 * other, whether it is an attribute, a relationship, or an additional member. Names starting with
 * {@code @} are exempt.
 *
 * <p>The {@code with…} methods return a new resource and replace the named component. Pass {@code
 * null} to omit an optional component. See {@link #withAdditionalMembers(Map)} for the
 * additional-member map.
 */
public record ResourceObject(
    String type,
    @Nullable String id,
    @Nullable String lid,
    @Nullable Attributes attributes,
    @Nullable Relationships relationships,
    @Nullable Links links,
    @Nullable Meta meta,
    Map<String, @Nullable Object> additionalMembers) {

  public ResourceObject {
    requireType(type);
    if (!MemberNames.isValid(type)) {
      LocalValidation.fail(
          ValidationRuleCode.INVALID_MEMBER_NAME, "/data/type", "Invalid resource type: " + type);
    }
    validateFieldNamespace(attributes, relationships);
    additionalMembers =
        AdditionalMembers.copy(
            additionalMembers,
            "/data",
            "Invalid resource member name: ",
            Set.of(
                JsonApiMembers.TYPE,
                JsonApiMembers.ID,
                JsonApiMembers.LID,
                JsonApiMembers.ATTRIBUTES,
                JsonApiMembers.RELATIONSHIPS,
                JsonApiMembers.LINKS,
                JsonApiMembers.META));
  }

  /** Creates a type-only resource, such as a primary resource awaiting create validation. */
  public static ResourceObject ofType(String type) {
    return new ResourceObject(type, null, null, null, null, null, null, Map.of());
  }

  /** Creates a resource with {@code type} and {@code id} only. */
  public static ResourceObject of(String type, String id) {
    return new ResourceObject(type, id, null, null, null, null, null, Map.of());
  }

  /** Replaces the local identifier. */
  public ResourceObject withLid(@Nullable String lid) {
    return new ResourceObject(
        type, id, lid, attributes, relationships, links, meta, additionalMembers);
  }

  /** Replaces the attributes. */
  public ResourceObject withAttributes(@Nullable Attributes attributes) {
    return new ResourceObject(
        type, id, lid, attributes, relationships, links, meta, additionalMembers);
  }

  /** Replaces the relationships. */
  public ResourceObject withRelationships(@Nullable Relationships relationships) {
    return new ResourceObject(
        type, id, lid, attributes, relationships, links, meta, additionalMembers);
  }

  /** Replaces the links. */
  public ResourceObject withLinks(@Nullable Links links) {
    return new ResourceObject(
        type, id, lid, attributes, relationships, links, meta, additionalMembers);
  }

  /** Replaces the metadata. */
  public ResourceObject withMeta(@Nullable Meta meta) {
    return new ResourceObject(
        type, id, lid, attributes, relationships, links, meta, additionalMembers);
  }

  /**
   * Replaces the entire additional-member map with a validated, immutable snapshot. Null values in
   * the map represent explicit JSON nulls. A {@code null} map clears all additional members.
   */
  public ResourceObject withAdditionalMembers(@Nullable Map<String, @Nullable Object> members) {
    return new ResourceObject(
        type,
        id,
        lid,
        attributes,
        relationships,
        links,
        meta,
        members == null ? Map.of() : members);
  }

  /**
   * Whether the {@code id} member is present; empty and whitespace values still count as present.
   */
  public boolean hasId() {
    return id != null;
  }

  /**
   * Whether the {@code lid} member is present; empty and whitespace values still count as present.
   */
  public boolean hasLid() {
    return lid != null;
  }

  /**
   * Returns the {@link ResourceIdentity} for {@code id} if present, otherwise for {@code lid}.
   * Returns {@code null} if both are absent.
   */
  public @Nullable ResourceIdentity identityKey() {
    if (hasId()) {
      return ResourceIdentity.ofId(type, Objects.requireNonNull(id));
    }
    if (hasLid()) {
      return ResourceIdentity.ofLid(type, Objects.requireNonNull(lid));
    }
    return null;
  }

  /**
   * Creates a {@link ResourceIdentifier} from the type, identity members, meta, and additional
   * members, preserving explicit JSON-null map values.
   *
   * @throws com.kazforge.jsonapi.core.validation.JsonApiValidationException if both {@code id} and
   *     {@code lid} are absent
   */
  // Incremental compilation reads ResourceIdentifier from bytecode, where NullAway still loses
  // the constructor's nullable map-value annotation. The identical component type is preserved.
  @SuppressWarnings("NullAway")
  public ResourceIdentifier toIdentifier() {
    return new ResourceIdentifier(type, id, lid, meta, additionalMembers);
  }

  private static void requireType(@Nullable String type) {
    if (type == null) {
      LocalValidation.fail(
          ValidationRuleCode.MISSING_RESOURCE_TYPE, "/data/type", "Resource object requires type");
    }
  }

  private static void validateFieldNamespace(
      @Nullable Attributes attributes, @Nullable Relationships relationships) {
    if (attributes == null || relationships == null) {
      return;
    }
    for (String name : attributes.attributes().keySet()) {
      validateAttributeFieldName(name, relationships);
    }
    for (String name : attributes.additionalMembers().keySet()) {
      validateAttributeFieldName(name, relationships);
    }
  }

  private static void validateAttributeFieldName(String name, Relationships relationships) {
    if (MemberNames.isAtMember(name)) {
      return;
    }
    if (relationships.relationships().containsKey(name)
        || relationships.additionalMembers().containsKey(name)) {
      LocalValidation.fail(
          ValidationRuleCode.MEMBER_NAME_COLLISION,
          JsonPointers.child("/data/relationships", name),
          "Attribute and relationship name collision: " + name);
    }
  }
}
