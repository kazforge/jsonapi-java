package com.kazforge.jsonapi.jackson3;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonView;
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiLocalId;
import com.kazforge.jsonapi.annotation.JsonApiMeta;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Flag;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Value;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiRelationshipMeta;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.mapping.ResourceReference;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * Typed PATCH DTO shapes whose annotated members accept input without a readable accessor. Each
 * nested shape isolates one Jackson access mechanic (setter-only, explicit write-only,
 * creator-only, nested setter-only) so {@code InputOnlyPatchDtoBindingSpec} can prove the typed
 * path discovers members through the configured deserialization model.
 */
@SuppressWarnings("unused")
public final class InputOnlyPatchFixtures {

  private InputOnlyPatchFixtures() {}

  /** Ordinary attribute with only a setter. */
  @JsonApiResource(type = "items")
  public static final class SetterOnlyTitle {
    @JsonApiId public String id;

    private String title;

    @JsonApiAttribute
    public void setTitle(String title) {
      this.title = title;
    }

    public String titleValue() {
      return title;
    }
  }

  /** Presence-wrapped attribute and relationship with only setters. */
  @JsonApiResource(type = "items")
  public static final class SetterOnlyPresence {
    @JsonApiId public String id;

    private PatchPresence<String> title;
    private PatchPresence<ResourceIdentifier> author;

    @JsonApiAttribute
    public void setTitle(PatchPresence<String> title) {
      this.title = title;
    }

    @JsonApiRelationship
    public void setAuthor(PatchPresence<ResourceIdentifier> author) {
      this.author = author;
    }

    public PatchPresence<String> titleValue() {
      return title;
    }

    public PatchPresence<ResourceIdentifier> authorValue() {
      return author;
    }
  }

  /** Presence-wrapped attribute Jackson declares write-only, next to an ordinary attribute. */
  @JsonApiResource(type = "items")
  public static final class WriteOnlySecret {
    @JsonApiId public String id;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @JsonApiAttribute
    public PatchPresence<String> secret;

    @JsonApiAttribute public PatchPresence<String> label;

    /** Seeds values for write-side checks without becoming a Jackson creator. */
    public WriteOnlySecret seed(
        String id, PatchPresence<String> secret, PatchPresence<String> label) {
      this.id = id;
      this.secret = secret;
      this.label = label;
      return this;
    }
  }

  /** Ordinary attribute Jackson declares write-only, next to an ordinary readable attribute. */
  @JsonApiResource(type = "items")
  public static final class WriteOnlyPlainSecret {
    @JsonApiId public String id;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @JsonApiAttribute
    public String secret;

    @JsonApiAttribute public String label;

    /** Seeds values for write-side checks without becoming a Jackson creator. */
    public WriteOnlyPlainSecret seed(String id, String secret, String label) {
      this.id = id;
      this.secret = secret;
      this.label = label;
      return this;
    }
  }

  /** Every annotated member, including the identifier, is bound through the creator only. */
  @JsonApiResource(type = "items")
  public static final class CreatorOnly {
    private final String id;
    private final PatchPresence<String> title;
    private final String label;

    @JsonCreator
    public CreatorOnly(
        @JsonProperty("id") @JsonApiId String id,
        @JsonProperty("title") @JsonApiAttribute PatchPresence<String> title,
        @JsonProperty("label") @JsonApiAttribute String label) {
      this.id = id;
      this.title = title;
      this.label = label;
    }

    public String idValue() {
      return id;
    }

    public PatchPresence<String> titleValue() {
      return title;
    }

    public String labelValue() {
      return label;
    }
  }

  /** Nested object whose members have setters and no getters. */
  public static final class SetterOnlyAddress {
    private PatchPresence<String> street;
    private String label;

    public void setStreet(PatchPresence<String> street) {
      this.street = street;
    }

    public void setLabel(String label) {
      this.label = label;
    }

    public PatchPresence<String> streetValue() {
      return street;
    }

    public String labelValue() {
      return label;
    }
  }

  /** Structured attribute with nested setter-only members. */
  @JsonApiResource(type = "items")
  public record NestedSetterOnly(
      @JsonApiId String id, @JsonApiAttribute PatchPresence<SetterOnlyAddress> address) {}

  /**
   * Application-defined presence wrapper whose readable presence is verified after construction.
   */
  @JsonApiPatchPresence
  public record ReadablePresence<T>(@Flag boolean supplied, @Value T content) {}

  /**
   * Setter-only title beside a readable presence member whose creator invents a value for omission.
   * Post-construction verification must reject the readable member while the setter-only member
   * still binds.
   */
  @JsonApiResource(type = "items")
  public static final class ReadableVerificationWithSetterOnly {
    private final String id;
    private final ReadablePresence<String> visible;
    private PatchPresence<String> title;

    @JsonCreator
    public ReadableVerificationWithSetterOnly(
        @JsonProperty("id") @JsonApiId String id,
        @JsonProperty("visible") @JsonApiAttribute ReadablePresence<String> visible) {
      this.id = id;
      this.visible = visible.supplied() ? visible : new ReadablePresence<>(true, "invented");
    }

    public String idValue() {
      return id;
    }

    @JsonApiAttribute
    public ReadablePresence<String> getVisible() {
      return visible;
    }

    @JsonApiAttribute
    public void setTitle(PatchPresence<String> title) {
      this.title = title;
    }

    public PatchPresence<String> titleValue() {
      return title;
    }
  }

  /** Presence-wrapped local identifier must stay rejected as a typed PATCH declaration. */
  @JsonApiResource(type = "items")
  public record LocalIdPresence(
      @JsonApiId String id,
      @JsonApiLocalId PatchPresence<String> localId,
      @JsonApiAttribute PatchPresence<String> title) {}

  /** Ordinary attribute whose setter refines the declared type through Jackson. */
  @JsonApiResource(type = "items")
  public static final class RefinedAttribute {
    @JsonApiId public String id;

    private StructuredRecursionFixtures.BaseProfile profile;

    @JsonApiAttribute
    public StructuredRecursionFixtures.BaseProfile getProfile() {
      return profile;
    }

    @JsonDeserialize(as = StructuredRecursionFixtures.ExtendedProfile.class)
    public void setProfile(StructuredRecursionFixtures.BaseProfile profile) {
      this.profile = profile;
    }

    public StructuredRecursionFixtures.BaseProfile profileValue() {
      return profile;
    }
  }

  public interface IncludedView {}

  public interface ExcludedView {}

  /** Setter-only identifier excluded from the active deserialization view. */
  @JsonApiResource(type = "items")
  public static final class ViewExcludedIdentifier {
    private String id;
    private PatchPresence<String> title;

    @JsonApiId
    @JsonView(ExcludedView.class)
    public void setId(String id) {
      this.id = id;
    }

    @JsonApiAttribute
    @JsonView(IncludedView.class)
    public void setTitle(PatchPresence<String> title) {
      this.title = title;
    }

    public String idValue() {
      return id;
    }

    public PatchPresence<String> titleValue() {
      return title;
    }
  }

  /** Presence-wrapped attribute Jackson declares read-only; supplying it must be rejected. */
  @JsonApiResource(type = "items")
  public static final class ReadOnlyTitle {
    @JsonApiId public String id;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiAttribute
    public PatchPresence<String> getTitle() {
      return PatchPresence.omitted();
    }
  }

  @JsonApiResource(type = "items")
  public static final class ReadOnlyAuthor {
    @JsonApiId public String id;

    @JsonProperty(value = "author", access = JsonProperty.Access.READ_ONLY)
    @JsonApiRelationship
    public PatchPresence<ResourceReference<ResourceReferenceFixtures.Person, UUID>> getWrittenBy() {
      return PatchPresence.omitted();
    }

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @JsonApiRelationship
    public PatchPresence<ResourceReference<ResourceReferenceFixtures.Person, UUID>> editor;
  }

  @JsonApiResource(type = "items")
  public static final class ReadOnlyMeta {
    @JsonApiId public String id;

    @JsonProperty("author")
    @JsonApiRelationship
    public PatchPresence<ResourceIdentifier> writtenBy;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiMeta
    public PatchPresence<Map<String, Object>> getDetails() {
      return PatchPresence.omitted();
    }

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiRelationshipMeta(relationship = "writtenBy")
    public PatchPresence<Map<String, Object>> getAuthorDetails() {
      return PatchPresence.omitted();
    }
  }

  @JsonApiResource(type = "items")
  public static final class DerivedAuthor {
    @JsonApiId public String id;
    @JsonApiAttribute public String title;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiRelationship
    public ReadablePresence<ResourceIdentifier> getAuthor() {
      return new ReadablePresence<>(title != null, null);
    }
  }

  /** Getter-only attribute with an application-defined presence wrapper. */
  @JsonApiResource(type = "items")
  public static final class GetterOnlyApplicationPresence {
    @JsonApiId public String id;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiAttribute
    public ReadablePresence<String> getTitle() {
      return new ReadablePresence<>(false, null);
    }
  }

  /** Ordinary attribute Jackson declares read-only; supplying it must be rejected. */
  @JsonApiResource(type = "items")
  public static final class ReadOnlyLabel {
    @JsonApiId public String id;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @JsonApiAttribute
    public String getLabel() {
      return "derived";
    }
  }

  /** Setter-only presence attribute excluded from the active deserialization view. */
  @JsonApiResource(type = "items")
  public static final class ViewExcludedSetterOnlyPresence {
    @JsonApiId
    @JsonView(IncludedView.class)
    public String id;

    private PatchPresence<String> title;

    @JsonApiAttribute
    @JsonView(ExcludedView.class)
    public void setTitle(PatchPresence<String> title) {
      this.title = title;
    }

    public PatchPresence<String> titleValue() {
      return title;
    }
  }

  /** DTO deserialized as a whole from the synthetic typed PATCH property map. */
  @JsonDeserialize(using = WholeDtoDeserializer.class)
  @JsonApiResource(type = "items")
  public record WholeDeserializedPatch(
      @JsonApiId String id, @JsonApiAttribute PatchPresence<String> title) {}

  /** Whole-DTO deserializer over the synthetic typed PATCH property map. */
  public static final class WholeDtoDeserializer extends StdDeserializer<WholeDeserializedPatch> {
    public WholeDtoDeserializer() {
      super(WholeDeserializedPatch.class);
    }

    @Override
    public WholeDeserializedPatch deserialize(JsonParser parser, DeserializationContext context) {
      JsonNode node = context.readTree(parser);
      String id = node.get("id").stringValue();
      JsonNode titleNode = node.get("title");
      PatchPresence<String> title =
          titleNode != null && titleNode.get("present").booleanValue()
              ? PatchPresence.present(
                  titleNode.get("value").isNull()
                      ? null
                      : "custom:" + titleNode.get("value").stringValue())
              : PatchPresence.omitted();
      return new WholeDeserializedPatch(id, title);
    }
  }

  @JsonApiResource(type = "items")
  public static final class GetterOnlyWildcardRelationship {
    @JsonApiId public String id;

    @JsonApiRelationship
    public PatchPresence<ResourceReference<? extends ResourceReferenceFixtures.Person, UUID>>
        getAuthor() {
      return PatchPresence.omitted();
    }
  }

  @JsonApiResource(type = "items")
  public static final class ViewExcludedNestedPresence {
    @JsonApiId
    @JsonView(IncludedView.class)
    public String id;

    private PatchPresence<ViewAddress> address;

    @JsonApiAttribute
    @JsonView(IncludedView.class)
    public void setAddress(PatchPresence<ViewAddress> address) {
      this.address = address;
    }

    public PatchPresence<ViewAddress> addressValue() {
      return address;
    }
  }

  public static final class ViewAddress {
    @JsonView(IncludedView.class)
    public PatchPresence<String> city = PatchPresence.omitted();

    @JsonView(ExcludedView.class)
    public PatchPresence<String> street = PatchPresence.omitted();
  }

  @JsonApiResource(type = "items")
  public record ReadableViewPresenceAddress(
      @JsonApiId @JsonView(IncludedView.class) String id,
      @JsonApiAttribute @JsonView(IncludedView.class) PatchPresence<ViewAddress> address) {}

  @JsonApiResource(type = "items")
  public record ReadableViewAddress(
      @JsonApiId @JsonView(IncludedView.class) String id,
      @JsonApiAttribute @JsonView(IncludedView.class)
          PatchPresence<ViewAddressWithDefault> address) {}

  public static final class ViewAddressWithDefault {
    @JsonView(IncludedView.class)
    public PatchPresence<String> city = PatchPresence.omitted();

    @JsonView(ExcludedView.class)
    public PatchPresence<String> street = PatchPresence.omitted();

    @JsonView(ExcludedView.class)
    public String label = "default";
  }
}
