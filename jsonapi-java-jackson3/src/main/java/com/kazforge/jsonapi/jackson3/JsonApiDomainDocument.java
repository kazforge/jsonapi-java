package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.model.ErrorObject;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import com.kazforge.jsonapi.diagnostic.MappingLocation;
import com.kazforge.jsonapi.jackson3.internal.mapping.TypedEnvelopeComponents;
import com.kazforge.jsonapi.mapping.DomainData;
import com.kazforge.jsonapi.mapping.IncludedResources;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Immutable envelope returned by {@link JsonApiDomainDocumentReader}. Primary and included
 * resources are bound to DTOs. Use {@link #metaAs(Class)} or {@link #metaAs(JavaType)} to convert
 * top-level metadata with the same derived mapper that bound the resources.
 *
 * <p>Java {@code null} means a member is absent. {@link DomainData.NullData} represents explicit
 * JSON {@code null} for primary data. A present {@code included: []} yields an empty {@link
 * IncludedResources}. Collections exposed by the envelope are unmodifiable snapshots.
 */
public final class JsonApiDomainDocument {

  private final TypedEnvelopeComponents components;
  private final JsonMapper binderMapper;

  JsonApiDomainDocument(TypedEnvelopeComponents components, JsonMapper binderMapper) {
    this.components = Objects.requireNonNull(components, "components");
    this.binderMapper = Objects.requireNonNull(binderMapper, "binderMapper");
  }

  /** Primary data; {@code null} when the {@code data} member is absent. */
  public @Nullable DomainData data() {
    return components.data();
  }

  /** Error objects; unmodifiable view of a defensive copy. */
  public @Nullable List<ErrorObject> errors() {
    return components.errors();
  }

  /** Document-level metadata; the already-decoded core value. */
  public @Nullable Meta meta() {
    return components.meta();
  }

  /** JSON:API object; the already-decoded core value. */
  public @Nullable JsonApiObject jsonapi() {
    return components.jsonapi();
  }

  /** Document-level links; the already-decoded core value. */
  public @Nullable Links links() {
    return components.links();
  }

  /** Bound included DTOs; {@code null} when the {@code included} member is absent. */
  public @Nullable IncludedResources included() {
    return components.included();
  }

  /** Additional document members in insertion order; unmodifiable view of a defensive copy. */
  public Map<String, @Nullable Object> additionalMembers() {
    return components.additionalMembers();
  }

  /**
   * Converts {@link #meta()} members to the given target type using the domain reader's derived
   * binder mapper (the same mapper that bound the document), or returns {@code null} when {@code
   * meta} is absent.
   *
   * @throws JsonApiMappingException with {@link MappingDiagnostic#UNSUPPORTED_ATTRIBUTE_VALUE} at
   *     {@code /meta} when conversion fails
   */
  public <T> @Nullable T metaAs(Class<T> targetType) {
    return targetType.cast(convertMeta(targetType));
  }

  /**
   * Converts metadata to a parameterized target type using the contract of {@link #metaAs(Class)}.
   */
  public @Nullable Object metaAs(JavaType targetType) {
    return convertMeta(targetType);
  }

  private @Nullable Object convertMeta(Type targetType) {
    Objects.requireNonNull(targetType, "targetType");
    Meta meta = components.meta();
    if (meta == null) {
      return null;
    }
    try {
      return binderMapper.convertValue(meta.members(), binderMapper.constructType(targetType));
    } catch (RuntimeException ex) {
      throw new JsonApiMappingException(
          MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE,
          null,
          MappingLocation.of("meta"),
          "Failed to convert meta members to " + targetType,
          ex);
    }
  }
}
