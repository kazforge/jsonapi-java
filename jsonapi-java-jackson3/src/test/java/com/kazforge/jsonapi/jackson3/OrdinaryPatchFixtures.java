package com.kazforge.jsonapi.jackson3;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiMeta;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class OrdinaryPatchFixtures {
  private OrdinaryPatchFixtures() {}

  @JsonApiResource(type = "items")
  record Plain(
      @JsonApiId String id,
      @JsonApiAttribute @Nullable Boolean checked,
      @JsonApiAttribute @Nullable Integer count) {}

  record Address(@Nullable String city, @Nullable String street) {}

  record Details(
      @JsonProperty("zone-id") @Nullable Integer zone,
      PatchPresence<String> note,
      @Nullable Address address) {}

  record Defaulted(@Nullable Integer count, PatchPresence<String> note) {
    Defaulted {
      if (count == null) count = 99;
    }
  }

  record Bridge(PatchPresence<Details> details, PatchPresence<Defaulted> defaults) {}

  @JsonApiResource(type = "items")
  record Mixed(
      @JsonApiId String id,
      @JsonApiAttribute @Nullable Boolean checked,
      @JsonApiAttribute PatchPresence<String> label,
      @JsonApiAttribute @Nullable Details details,
      @JsonApiAttribute PatchPresence<Bridge> bridge,
      @JsonApiAttribute @Nullable Bridge ordinary,
      @JsonApiAttribute PatchPresence<Optional<Defaulted>> optional,
      @JsonApiAttribute @Nullable List<Address> addresses) {}

  @JsonApiResource(type = "items")
  record Wrapped(
      @JsonApiId String id,
      @JsonApiAttribute PatchPresence<Address> address,
      @JsonApiAttribute PatchPresence<Bridge> bridge) {}

  @JsonApiResource(type = "items")
  record Roles(
      @JsonApiId String id,
      @JsonApiAttribute @Nullable Boolean checked,
      @JsonApiRelationship PatchPresence<ResourceIdentifier> owner,
      @JsonApiMeta PatchPresence<Details> meta) {}

  record SynthesizingParent(PatchPresence<Details> details) {
    SynthesizingParent {
      if (details.isOmitted()) {
        details = PatchPresence.present(new Details(99, PatchPresence.omitted(), null));
      }
    }
  }

  @JsonApiResource(type = "items")
  record Synthesized(
      @JsonApiId String id, @JsonApiAttribute PatchPresence<SynthesizingParent> parent) {
    Synthesized {
      if (parent.isOmitted()) {
        parent = PatchPresence.present(new SynthesizingParent(PatchPresence.omitted()));
      }
    }
  }

  record Recursive(PatchPresence<Recursive> next, PatchPresence<Address> address) {}

  @JsonApiResource(type = "items")
  static final class WrapperOnly {
    @JsonApiId public @Nullable String id;
    private PatchPresence<Recursive> tree = PatchPresence.omitted();
    private int reads;

    @JsonApiAttribute
    public PatchPresence<Recursive> getTree() {
      reads++;
      return tree;
    }

    public void setTree(PatchPresence<Recursive> tree) {
      this.tree = tree;
    }

    int reads() {
      return reads;
    }
  }

  record Replacement(Details child) {}

  record PrimitiveChild(int count, PatchPresence<String> note) {}

  @JsonApiResource(type = "items")
  record Unsupported(@JsonApiId String id, @JsonApiAttribute @Nullable PrimitiveChild child) {}

  @JsonApiResource(type = "items")
  record Hidden(
      @JsonApiId String id,
      @JsonApiAttribute @Nullable Replacement value,
      @JsonApiAttribute PatchPresence<Replacement> wrapped,
      @JsonApiAttribute @Nullable List<Details> values) {}

  @JsonApiResource(type = "items")
  record Primitive(@JsonApiId String id, @JsonApiAttribute boolean checked) {}

  @JsonApiResource(type = "items")
  record Initialized(
      @JsonApiId String id,
      @JsonApiAttribute @JsonSetter(nulls = Nulls.AS_EMPTY) @Nullable String title) {}
}
