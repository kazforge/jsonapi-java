package com.kazforge.jsonapi.jackson3;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiMeta;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Flag;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Value;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiRelationshipMeta;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class PresenceRecordFixtures {
  private PresenceRecordFixtures() {}

  @JsonApiPatchPresence
  record Field<T>(@Flag boolean supplied, @Value @Nullable T content) {}

  @JsonApiPatchPresence
  record Reversed<T>(@Value @Nullable T item, @Flag boolean changed) {}

  @JsonApiResource(type = "items")
  record Item<T>(@JsonApiId String id, @JsonApiAttribute Field<T> note) {}

  record Details(
      @JsonProperty("zone-id") @Nullable Integer zone,
      Reversed<String> note,
      PatchPresence<String> label) {}

  record Parent(Field<Details> details) {}

  @JsonApiResource(type = "items")
  record Mixed(
      @JsonApiId String id,
      @JsonApiAttribute @Nullable Boolean enabled,
      @JsonApiAttribute PatchPresence<Parent> parent,
      @JsonApiAttribute Field<Details> details) {}

  record Address(@Nullable String city) {}

  @JsonApiResource(type = "items")
  record Replacements(
      @JsonApiId String id,
      @JsonApiAttribute Field<List<Address>> addresses,
      @JsonApiAttribute Field<Set<Integer>> numbers,
      @JsonApiAttribute Field<Integer[]> array,
      @JsonApiAttribute Field<Map<String, Address>> map,
      @JsonApiAttribute Field<Address> address) {}

  record Info(Field<String> source) {}

  @JsonApiResource(type = "items")
  record Roles(
      @JsonApiId String id,
      @JsonApiRelationship Field<ResourceIdentifier> owner,
      @JsonApiMeta Field<Info> meta,
      @JsonApiRelationshipMeta(relationship = "owner") Reversed<Info> ownerMeta) {}

  record Label(String text) {}

  @JsonApiResource(type = "items")
  record Hidden(
      @JsonApiId String id,
      @JsonApiAttribute Field<List<Info>> entries,
      @JsonApiAttribute PatchPresence<Map<String, Field<String>>> labels) {}

  record BadNested(@JsonProperty("bad-name") Ambiguous<String> invalid) {}

  record Node(Field<Node> next, Field<String> message) {}

  @JsonApiResource(type = "items")
  record Recursive(@JsonApiId String id, @JsonApiAttribute Field<Node> node) {}

  @JsonApiResource(type = "items")
  record Nested(@JsonApiId String id, @JsonApiAttribute Field<BadNested> parent) {}

  @JsonApiResource(type = "items")
  record Lookalike(@JsonApiId String id, @JsonApiAttribute @Nullable Ordinary<String> note) {}

  record Ordinary<T>(boolean present, @Nullable T value) {}

  @JsonApiResource(type = "items")
  record Converted(@JsonApiId String id, @JsonApiAttribute Field<Label> label) {}

  @JsonApiPatchPresence
  static final class NotARecord<T> {
    public @Nullable T content;
  }

  @JsonApiPatchPresence
  record Extra<T>(@Flag boolean supplied, @Value T content, boolean other) {}

  @JsonApiPatchPresence
  record RejectNull<T>(@Flag boolean supplied, @Value @Nullable T content) {
    RejectNull {
      if (supplied && content == null) throw new IllegalArgumentException("null is not allowed");
    }
  }

  @JsonApiResource(type = "items")
  record Restricted(@JsonApiId String id, @JsonApiAttribute RejectNull<String> note) {}

  @JsonApiPatchPresence
  record Ambiguous<T>(@Flag boolean supplied, @Flag @Value T content) {}

  @JsonApiPatchPresence
  record WrongType<T>(@Flag boolean supplied, @Value List<T> content) {}

  @JsonApiPatchPresence
  record Boxed<T>(@Flag Boolean supplied, @Value T content) {}

  @JsonApiPatchPresence
  record Missing<T>(@Flag boolean supplied, T content) {}

  @JsonApiPatchPresence
  record Defaulting<T>(@Flag boolean supplied, @Value @Nullable T content) {
    Defaulting {
      supplied = true;
    }
  }

  @JsonApiResource(type = "items")
  record Property<T>(@JsonApiId String id, @JsonApiAttribute T slot) {}

  @JsonApiResource(type = "items")
  record Wildcard(@JsonApiId String id, @JsonApiAttribute Field<?> slot) {}

  @JsonApiResource(type = "items")
  record WrappedId(@JsonApiId Field<String> id) {}

  record Invented(Field<String> note) {
    Invented {
      if (!note.supplied() || note.content() == null) note = new Field<>(true, "unexpected");
    }
  }

  @JsonApiResource(type = "items")
  record Defaults(@JsonApiId String id, @JsonApiAttribute PatchPresence<Invented> parent) {
    Defaults {
      if (parent.isOmitted())
        parent = PatchPresence.present(new Invented(new Field<>(false, null)));
    }
  }
}
