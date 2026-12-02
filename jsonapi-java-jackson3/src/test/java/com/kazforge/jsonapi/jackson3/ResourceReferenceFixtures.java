package com.kazforge.jsonapi.jackson3;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiLocalId;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiRelationshipMeta;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import com.kazforge.jsonapi.mapping.ResourceReference;
import com.kazforge.jsonapi.mapping.ResourceReference.ById;
import com.kazforge.jsonapi.mapping.ResourceReference.Materialized;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class ResourceReferenceFixtures {

  private ResourceReferenceFixtures() {}

  @JsonApiResource(type = "people")
  public record Person(
      @JsonApiId UUID id,
      @JsonApiLocalId @Nullable String lid,
      @JsonApiAttribute String name,
      @JsonApiRelationship @Nullable ResourceReference<Person, UUID> manager) {
    public Person {
      Objects.requireNonNull(name);
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Person person && id.equals(person.id);
    }

    @Override
    public int hashCode() {
      return id.hashCode();
    }
  }

  @JsonApiResource(type = "articles")
  public record Article(
      @JsonApiId String id,
      @JsonApiRelationship @Nullable ResourceReference<Person, UUID> author,
      @JsonApiRelationship List<ResourceReference<Person, UUID>> reviewers) {}

  @JsonApiResource(type = "articles")
  public record NodeArticle(@JsonApiId String id, @JsonApiRelationship List<Node> nodes) {}

  @JsonApiResource(type = "nodes")
  public static class Node {
    private final String id;
    private final @Nullable Object manager;
    private final @Nullable Node child;

    public Node(String id, @Nullable Object manager) {
      this(id, manager, null);
    }

    public Node(String id, @Nullable Object manager, @Nullable Node child) {
      this.id = id;
      this.manager = manager;
      this.child = child;
    }

    @JsonApiId
    public String getId() {
      return id;
    }

    @JsonApiRelationship
    public @Nullable Object getManager() {
      return manager;
    }

    @JsonApiRelationship
    public @Nullable Node getChild() {
      return child;
    }
  }

  @JsonApiResource(type = "nodes")
  public static final class RefNode extends Node {
    private final ResourceReference<Person, UUID> manager;

    public RefNode(String id, ResourceReference<Person, UUID> manager) {
      super(id, null);
      this.manager = manager;
    }

    @Override
    @JsonApiRelationship
    public ResourceReference<Person, UUID> getManager() {
      return manager;
    }
  }

  @JsonApiResource(type = "articles")
  @SuppressWarnings("ArrayRecordComponent") // Exercises the adapter's array relationship shape.
  public record ReferenceContainers(
      @JsonApiId String id,
      @JsonApiRelationship Optional<ResourceReference<Person, UUID>> author,
      @JsonApiRelationship Set<ResourceReference<Person, UUID>> reviewers,
      @JsonApiRelationship ResourceReference<Person, UUID>[] alternates) {}

  @JsonApiResource(type = "articles")
  public record AnnotatedArticle(
      @JsonApiId String id,
      @JsonApiRelationship
          List<RelationshipLinkage<ResourceReference<Person, UUID>, Map<String, Object>>>
              contributors,
      @JsonApiRelationshipMeta(relationship = "contributors")
          Map<String, Object> contributionMeta) {}

  @JsonApiResource(type = "articles")
  record AnnotatedArticlePatch(
      @JsonApiId String id,
      @JsonApiRelationship
          PatchPresence<List<RelationshipLinkage<ById<Person, UUID>, Map<String, Object>>>>
              contributors,
      @JsonApiRelationshipMeta(relationship = "contributors")
          PatchPresence<Map<String, Object>> contributionMeta) {}

  @JsonApiResource(type = "employees")
  record Employee(
      @JsonApiId @JsonDeserialize(using = EmployeeIdDeserializer.class) long id,
      @JsonApiAttribute String name) {
    Employee {
      throw new AssertionError("A relationship ID must not construct an Employee");
    }
  }

  @JsonApiResource(type = "articles")
  record EmployeeCreate(
      @JsonApiRelationship ById<Employee, Long> author,
      @JsonApiRelationship List<ResourceReference<Employee, Long>> reviewers) {}

  @JsonApiResource(type = "articles")
  record EmployeePatch(
      @JsonApiId String id, @JsonApiRelationship PatchPresence<ById<Employee, Long>> author) {}

  @JsonApiResource(type = "articles")
  record ArticlePatch(
      @JsonApiId String id,
      @JsonProperty("written-by") @JsonApiRelationship PatchPresence<ById<Person, UUID>> author,
      @JsonApiRelationship PatchPresence<List<ResourceReference<Person, UUID>>> reviewers) {}

  @JsonApiResource(type = "articles")
  record WrongIdCreate(@JsonApiRelationship ResourceReference<Person, String> author) {}

  @SuppressWarnings("rawtypes")
  @JsonApiResource(type = "articles")
  record RawReference(@JsonApiRelationship ResourceReference author) {}

  @JsonApiResource(type = "articles")
  record MaterializedOnly(@JsonApiRelationship Materialized<Person, UUID> author) {}

  @JsonApiResource(type = "generic-people")
  record GenericPerson<I>(@JsonApiId I id) {}

  @JsonApiResource(type = "generic-articles")
  record GenericCreate<I extends Number>(
      @JsonApiRelationship ResourceReference<GenericPerson<I>, I> author) {}

  static final class EmployeeIdDeserializer extends ValueDeserializer<Long> {
    static final AtomicInteger calls = new AtomicInteger();

    @Override
    public Long deserialize(JsonParser parser, DeserializationContext context) {
      calls.incrementAndGet();
      String value = parser.getString();
      if (!value.startsWith("employee-")) {
        return context.reportInputMismatch(Long.class, "Expected an employee ID");
      }
      return Long.valueOf(value.substring("employee-".length()));
    }
  }
}
