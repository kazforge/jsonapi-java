package com.kazforge.jsonapi.jackson3;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Flag;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence.Value;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Field;
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Label;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class PresenceClassFixtures {
  private PresenceClassFixtures() {}

  @JsonApiPatchPresence
  static final class ViaConstructor<T> {
    private final boolean found;
    private final @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    ViaConstructor(@JsonProperty("item") @Nullable T payload, @JsonProperty("set") boolean found) {
      this.payload = payload;
      this.found = found;
    }

    @Flag
    @JsonProperty("set")
    public boolean included() {
      return found;
    }

    @Value
    @JsonProperty("item")
    public @Nullable T read() {
      return payload;
    }
  }

  static class Base<X> {
    private final @Nullable X payload;

    Base(@Nullable X payload) {
      this.payload = payload;
    }

    @Value
    public @Nullable X getPayload() {
      return payload;
    }
  }

  @JsonApiPatchPresence
  static final class Inherited<T> extends Base<T> {
    @Flag public final boolean set;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Inherited(@JsonProperty("set") boolean set, @JsonProperty("payload") @Nullable T payload) {
      super(payload);
      this.set = set;
    }
  }

  @JsonApiPatchPresence
  static final class Fixed<T> extends Base<String> {
    @Flag public final boolean set;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Fixed(@JsonProperty("set") boolean set, @JsonProperty("payload") @Nullable T payload) {
      super((String) payload);
      this.set = set;
    }
  }

  @JsonApiPatchPresence
  static final class ViaFactory<T> {
    @Value public final @Nullable T payload;
    @Flag public final boolean changed;

    private ViaFactory(@Nullable T payload, boolean changed) {
      this.payload = payload;
      this.changed = changed;
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    static <U> ViaFactory<U> make(
        @JsonProperty("changed") boolean bit, @JsonProperty("payload") @Nullable U value) {
      return new ViaFactory<>(value, bit);
    }
  }

  @JsonApiResource(type = "items")
  record Generic<T>(
      @JsonApiId String id,
      @JsonApiAttribute ViaConstructor<T> left,
      @JsonApiAttribute ViaFactory<T> right) {}

  record Details(
      ViaFactory<List<Integer>> numbers,
      Field<String> note,
      PatchPresence<String> label,
      @Nullable Boolean enabled) {}

  @JsonApiResource(type = "items")
  record MixedClasses(
      @JsonApiId String id,
      @JsonApiAttribute ViaConstructor<Details> details,
      @JsonApiAttribute ViaFactory<Label> title,
      @JsonApiAttribute @Nullable Integer count) {}

  @JsonApiPatchPresence
  static final class Bounded<T extends Comparable<T>> {
    @Flag public final boolean set;
    @Value public final @Nullable T payload;

    private Bounded(boolean set, @Nullable T payload) {
      this.set = set;
      this.payload = payload;
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    static <U extends Comparable<U>> Bounded<U> create(
        @JsonProperty("set") boolean bit, @JsonProperty("payload") @Nullable U payload) {
      return new Bounded<>(bit, payload);
    }
  }

  @JsonApiPatchPresence
  static final class Specialized<T> {
    @Flag public final boolean set;
    @Value public final @Nullable T payload;

    private Specialized(boolean set, @Nullable T payload) {
      this.set = set;
      this.payload = payload;
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    static Specialized<String> create(
        @JsonProperty("set") boolean bit, @JsonProperty("payload") @Nullable String payload) {
      return new Specialized<>(bit, payload);
    }
  }

  @JsonApiPatchPresence
  static final class Unmatched<T> {
    @Flag public final boolean set;
    @Value public final @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Unmatched(@JsonProperty("set") boolean bit, @JsonProperty("other") @Nullable T value) {
      set = bit;
      payload = value;
    }
  }

  @JsonApiPatchPresence
  static final class Delegating<T> {
    @Flag public final boolean set;
    @Value public final @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    Delegating(@Nullable T payload) {
      this.set = true;
      this.payload = payload;
    }
  }

  @JsonApiPatchPresence
  static final class Mutable<T> {
    @Flag public final boolean set;
    @Value public @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Mutable(@JsonProperty("set") boolean set, @JsonProperty("payload") @Nullable T payload) {
      this.set = set;
      this.payload = payload;
    }

    public void setPayload(@Nullable T value) {
      payload = value;
    }
  }

  @JsonApiPatchPresence
  static final class Conflicting<T> {
    @Flag public final boolean set;
    @Value public final @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Conflicting(@JsonProperty("set") boolean set, @JsonProperty("payload") @Nullable T payload) {
      this.set = set;
      this.payload = payload;
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    static <U> Conflicting<U> also(
        @JsonProperty("payload") @Nullable U payload, @JsonProperty("set") boolean set) {
      return new Conflicting<>(set, payload);
    }
  }

  @JsonApiPatchPresence
  static final class Lossy<T> {
    @Value public final @Nullable T payload;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    Lossy(@JsonProperty("set") boolean set, @JsonProperty("payload") @Nullable T payload) {
      this.payload = payload;
    }

    @Flag
    @JsonProperty("set")
    public boolean included() {
      return payload != null;
    }
  }
}
