package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.api.ResourceWriteOptions
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.AnnotatedArticle
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.AnnotatedArticlePatch
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Article
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.ArticlePatch
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.EmployeeCreate
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.EmployeeIdDeserializer
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.EmployeePatch
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.GenericCreate
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.MaterializedOnly
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Node
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.NodeArticle
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Person
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.RawReference
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.RefNode
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.ReferenceContainers
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.WrongIdCreate
import com.kazforge.jsonapi.mapping.IdentifierConverter
import com.kazforge.jsonapi.mapping.RelationshipLinkage
import com.kazforge.jsonapi.mapping.ResourceReference
import com.kazforge.jsonapi.mapping.ResourceReference.ById
import com.kazforge.jsonapi.mapping.ResourceReference.Materialized
import com.kazforge.jsonapi.patch.PatchPresence
import com.kazforge.jsonapi.representation.IncludePolicy
import com.kazforge.jsonapi.representation.RepresentationPolicy
import com.kazforge.jsonapi.representation.RepresentationSelection
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import spock.lang.Specification
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.exc.InvalidDefinitionException
import tools.jackson.databind.json.JsonMapper

import java.lang.reflect.Type
import java.util.concurrent.Callable
import java.util.concurrent.Executors

import static com.kazforge.jsonapi.mapping.BindingSource.Presence.*

class ResourceReferenceSpec extends Specification {
  private static final RepresentationPolicy ALLOW_INCLUDES =
  RepresentationPolicy.defaults().withIncludePolicy(IncludePolicy.allowAll())
  private static final UUID ADA = UUID.fromString("63c265ab-4019-498b-a697-c0af1c689cbc")
  private static final UUID BEA = UUID.fromString("63c265ab-4019-498b-a697-c0af1c689cbd")
  private final JsonMapper mapper = JsonMapper.builder().build()
  private final Jackson3JsonApi api =
  JsonApiJackson3.builder(mapper).representationPolicy(ALLOW_INCLUDES).build()

  def "reference factories produce non-null closed variants"() {
    expect:
    ResourceReference.ofId(ADA) == new ById(ADA)
    ResourceReference.ofResource(person(ADA, "Ada")) == new Materialized(person(ADA, "Ada"))

    when:
    factory.call(null)

    then:
    thrown(NullPointerException)

    where:
    factory << [
      ResourceReference.&ofId,
      ResourceReference.&ofResource
    ]
  }

  def "both variants use the same configured string linkage and mixed references retain order"() {
    given:
    def configured = JsonApiJackson3.builder(mapper).identifierConverter(prefixConverter()).build()
    def ada = person(ADA, "Ada")
    def author = byId(ADA)
    def reviewer = available(ada)
    def article = new Article("1", author, [
      reviewer,
      byId(BEA)
    ])

    when:
    def document = parse(configured.resources().writeOne(article))

    then:
    document.data.relationships.author.data == [type: "people", id: "wire:$ADA".toString()]
    document.data.relationships.reviewers.data == [
      document.data.relationships.author.data,
      [type: "people", id: "wire:$BEA".toString()]
    ]
    !document.containsKey("included")
  }

  def "null and empty references keep requested empty inclusion"() {
    when:
    def document = parse(api.resources().writeOne(
            new Article("1", null, []), options("author", "reviewers")))

    then:
    document.data.relationships.author.data == null
    document.data.relationships.reviewers.data == []
    document.included == []
  }

  def "typed references support Optional, Set and array with conservative source attribution"() {
    given:
    def author = byId(ADA)
    def reviewer = byId(BEA)
    def containers = new ReferenceContainers("1", Optional.of(author), [author, reviewer] as LinkedHashSet,
    [reviewer, author] as ResourceReference[])

    when:
    def json = api.resources().writeOne(containers)
    def bound = api.resources().readCreateWithSources(json, ReferenceContainers)

    then:
    bound.resource().author() == Optional.of(author)
    bound.resource().reviewers() == ([author, reviewer] as Set)
    bound.resource().alternates().toList() == [reviewer, author]
    bound.source(["author", "id"]).location().pointer() == "/data/relationships/author/data/id"
    bound.source(["reviewers", "0", "id"]).presence() == UNRESOLVED
    bound.source(["alternates", "1", "id"]).location().pointer() == "/data/relationships/alternates/data/1/id"
  }

  def "relationship and identifier meta compose and reads never hydrate included"() {
    given:
    def author = new RelationshipLinkage(ResourceReference.ofResource(person(ADA, "Ada")), [role: "writer"])
    def article = new AnnotatedArticle("1", [author], [visible: true])

    when:
    api.resources().validateRepresentation(AnnotatedArticle, RepresentationSelection.builder()
        .include("contributors.manager").fields("people", "name").build())
    def json = api.resources().writeOne(article, options("contributors"))
    def document = parse(json)
    def flat = api.resources().readOne(json, AnnotatedArticle)
    def bound = api.resources().readCreateWithSources(json, AnnotatedArticle)
    def patch = api.patches().readPatchWithSources(json, AnnotatedArticlePatch)

    then:
    document.included*.attributes == [[name: "Ada"]]
    document.data.relationships.contributors.meta == [visible: true]
    document.data.relationships.contributors.data == [
      [type: "people", id: ADA.toString(), meta: [role: "writer"]]
    ]
    flat.contributors() == [
      new RelationshipLinkage(new ById(ADA), [role: "writer"])
    ]
    bound.resource() == flat
    bound.source([
      "contributors",
      "0",
      "target",
      "id"
    ]).location().pointer() ==
    "/data/relationships/contributors/data/0/id"
    bound.source(["contributors", "0", "meta"]).location().pointer() ==
    "/data/relationships/contributors/data/0/meta"
    patch.resource().contributors() == PatchPresence.present(flat.contributors())
    patch.resource().contributionMeta() == PatchPresence.present([visible: true])
    patch.source([
      "contributors",
      "0",
      "target",
      "id"
    ]).location().pointer() ==
    "/data/relationships/contributors/data/0/id"
  }

  def "identifier-free create binds concrete ById and declared interface through contextual ID conversion once"() {
    given:
    EmployeeIdDeserializer.calls.set(0)
    def configured = JsonApiJackson3.builder(mapper).identifierConverter(prefixConverter()).build()
    def json = JsonOutput.toJson([data: [type: "articles", relationships: [
          author: [data: [type: "employees", id: "wire:employee-42"]],
          reviewers: [data: [
              [type: "employees", id: "wire:employee-43"]
            ]]
        ]]])

    when:
    def bound = configured.resources().readCreateWithSources(json, EmployeeCreate)

    then:
    bound.resource().author().id() == 42L
    bound.resource().reviewers() == [new ById(43L)]
    EmployeeIdDeserializer.calls.get() == 2
    bound.source(["author", "id"]).location().pointer() == "/data/relationships/author/data/id"
    bound.source(["reviewers", "0", "id"]).location().pointer() == "/data/relationships/reviewers/data/0/id"

    when:
    mapper.readValue('{"id":42}', ResourceReference)

    then:
    thrown(InvalidDefinitionException)
  }

  def "concurrent typed PATCH reads convert each referenced ID once without root wrapping"() {
    given:
    EmployeeIdDeserializer.calls.set(0)
    def wrapped = mapper.rebuild().enable(SerializationFeature.WRAP_ROOT_VALUE).build()
    def configured = JsonApiJackson3.builder(wrapped).identifierConverter(prefixConverter()).build()
    def pool = Executors.newFixedThreadPool(4)
    def ids = 1L..16L
    def reads = ids.collect { id ->
      def json = JsonOutput.toJson([data: [type: "articles", id: "wire:1", relationships: [
            author: [data: [type: "employees", id: "wire:employee-$id"]]
          ]]])
      return {
        -> configured.patches().readPatch(json, EmployeePatch).author()
      } as Callable
    }

    when:
    def authors = pool.invokeAll(reads)*.get()

    then:
    authors == ids.collect { PatchPresence.present(new ById(it)) }
    EmployeeIdDeserializer.calls.get() == ids.size()

    cleanup:
    pool.close()
  }

  def "typed PATCH keeps omission, null, empty and both identity target declarations"() {
    when:
    def set = api.patches().readPatchWithSources(update([
      "written-by": [data: identifier(ADA)], reviewers: [data: [identifier(BEA)]]
    ]), ArticlePatch)
    def clear = api.patches().readPatchWithSources(update([
      "written-by": [data: null], reviewers: [data: []]
    ]), ArticlePatch)
    def omitted = api.patches().readPatchWithSources(update([:]), ArticlePatch)

    then:
    set.resource().author() == PatchPresence.present(new ById(ADA))
    set.resource().reviewers() == PatchPresence.present([new ById(BEA)])
    set.source(["author", "id"]).location().pointer() == "/data/relationships/written-by/data/id"
    set.source(["reviewers", "0", "id"]).location().pointer() ==
    "/data/relationships/reviewers/data/0/id"
    clear.resource().author() == PatchPresence.present(null)
    clear.resource().reviewers() == PatchPresence.present([])
    clear.source(["author"]).presence() == PRESENT_NULL
    clear.source(["reviewers"]).presence() == PRESENT_VALUE
    omitted.resource().author() == PatchPresence.omitted()
    omitted.resource().reviewers() == PatchPresence.omitted()
    omitted.source(["author"]).presence() == OMITTED
  }

  def "#operation validates #member at the exact indexed identifier location"() {
    when:
    def json = update([reviewers: [data: [identifier(ADA), bad]]])
    if (operation == "patch") {
      api.patches().readPatch(json, ArticlePatch)
    } else {
      api.resources().readCreate(json, Article)
    }

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == diagnostic
    failure.propertyPath() == "/relationships/reviewers/data/1/$member".toString()

    where:
    operation | bad                                                | member | diagnostic
    "patch"   | [type: "users", id: "bad"]                          | "type" | MappingDiagnostic.RESOURCE_TYPE_MISMATCH
    "create"  | [type: "people", id: "bad"]                         | "id"   | MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED
    "create"  | [type: "people", id: BEA.toString(), lid: "local"]  | "lid"  | MappingDiagnostic.UNSUPPORTED_REFERENCE_LOCAL_ID
    "patch"   | [type: "people", id: BEA.toString(), meta: [:]]      | "meta" | MappingDiagnostic.UNSUPPORTED_REFERENCE_IDENTIFIER_META
  }

  def "typed declarations reject wrong ID types, unresolved types and write-only variants"(Class<?> target, MappingDiagnostic diagnostic) {
    when:
    api.resources().readCreate(update([author: [data: identifier(ADA)]]), (Type) target)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == diagnostic
    failure.propertyPath() == "/relationships/author/data"

    where:
    target            | diagnostic
    WrongIdCreate     | MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET
    RawReference      | MappingDiagnostic.UNRESOLVED_GENERIC_TYPE
    MaterializedOnly  | MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_TARGET
  }

  def "materialized local IDs are rejected even when a persistent ID is available"() {
    when:
    api.resources().writeOne(new Article("1",
        available(new Person(ADA, "local", "Ada", null)), []))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE
    failure.propertyPath() == "/relationships/author/data/lid"
  }

  def "sparse inclusion checks each materialized reference against the declared relationship"() {
    given:
    def article = new Article("1", null, [
      available(person(ADA, "Ada")),
      available(new Person(BEA, "local", "Bea", null))
    ])
    def selection = RepresentationSelection.builder().fields("articles").include("reviewers").build()

    when:
    api.resources().writeOne(article, ResourceWriteOptions.defaults().withSelection(selection))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE
    failure.propertyPath() == "/relationships/reviewers/data/lid"
  }

  def "nested requests use the declared resource type and deduplicate materialized resources"() {
    given:
    def bea = available(person(BEA, "Bea"))
    def ada = available(new Person(ADA, null, "Ada", bea))
    def article = new Article("1", ada, [bea, ada])

    when:
    def document = parse(api.resources().writeOne(article, options("author.manager", "reviewers")))

    then:
    document.included*.id == [
      ADA.toString(),
      BEA.toString()
    ]
    document.included*.attributes == [[name: "Ada"], [name: "Bea"]]
  }

  def "requested nonmaterialized occurrence fails despite another materialized occurrence or sparse fieldsets"() {
    given:
    def ada = available(person(ADA, "Ada"))
    def article = new Article("1", ada, [
      ada,
      byId(ADA)
    ])
    def selection = RepresentationSelection.builder().include("author").include("reviewers").fields("articles", "author").build()

    when:
    api.resources().validateRepresentation(Article, selection)
    api.resources().writeOne(article, ResourceWriteOptions.defaults().withSelection(selection))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED
    failure.propertyPath() == "/relationships/reviewers/data/1"
    failure.parameterName() == null
  }

  def "nested selection fails when an equivalent resource occurrence hides an identity-only relationship"() {
    given:
    def bea = available(person(BEA, "Bea"))
    def loaded = available(new Person(ADA, null, "Ada", bea))
    def unloaded = available(new Person(ADA, null, "Ada", byId(BEA)))
    assert loaded == unloaded // Domain equality must not hide a distinct occurrence.
    def article = new Article("1", null, [loaded, unloaded])
    def selection = RepresentationSelection.builder().include("reviewers.manager").fields("people", "name").build()

    when:
    api.resources().writeOne(article, ResourceWriteOptions.defaults().withSelection(selection))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED
    failure.propertyPath() == "/relationships/manager/data"
  }

  def "duplicate identity cannot hide an unloaded manager with a #getter getter"() {
    given:
    def manager = person(ADA, "Ada")
    List<Node> nodes = getter == "covariant"
        ? [
          new RefNode("n1", available(manager)),
          new RefNode("n1", byId(ADA))
        ]
        : [
          new Node("n1", manager),
          new Node("n1", byId(ADA))
        ]
    assert !nodes[0].is(nodes[1]) && nodes[1].getManager() == byId(ADA)
    def selection = RepresentationSelection.builder().include("nodes.manager")
        .fields("articles").fields("nodes").build()

    when:
    api.resources().writeOne(new NodeArticle("1", nodes),
        ResourceWriteOptions.defaults().withSelection(selection))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED
    failure.propertyPath() == "/relationships/manager/data"

    where:
    getter << ["covariant", "Object"]
  }

  def "a skipped legacy branch checks nested materialization without adding output"() {
    given:
    def selection = RepresentationSelection.builder().include("nodes.child.manager")
        .fields("articles").fields("nodes").build()
    def writeOptions = ResourceWriteOptions.defaults().withSelection(selection)
    def first = new Node("n1", null, new Node("n2", person(ADA, "Ada")))

    when:
    def duplicate = new Node("n1", null, new Node("n3", person(BEA, "Bea")))
    def document = parse(api.resources().writeOne(new NodeArticle("1", [first, duplicate]), writeOptions))

    then:
    document.included*.id == [
      "n1",
      first.getChild().getId(),
      ADA.toString()
    ]

    when:
    def unloaded = new Node("n1", null, new Node("n3", byId(BEA)))
    api.resources().writeOne(new NodeArticle("1", [first, unloaded]), writeOptions)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED
    failure.propertyPath() == "/relationships/manager/data"
  }

  def "a selected identity-only reference to the primary still fails"() {
    when:
    api.resources().writeOne(new Person(ADA, null, "Ada", byId(ADA)), options("manager"))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INCLUDED_RESOURCE_NOT_MATERIALIZED
  }

  def "typed includes retain conflict detection, policy and limits"() {
    given:
    def ada = available(person(ADA, "Ada"))
    def other = available(person(conflict ? ADA : BEA, "Other"))
    def configured = JsonApiJackson3.builder(mapper).representationPolicy(policy).build()

    when:
    configured.resources().writeOne(new Article("1", ada, [other]), options(*paths))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == diagnostic

    where:
    conflict | paths                     | policy                            | diagnostic
    true     | ["author", "reviewers"]   | ALLOW_INCLUDES   | MappingDiagnostic.CONFLICTING_INCLUDED_REPRESENTATION
    false    | ["author", "reviewers"]   | ALLOW_INCLUDES.withMaxIncludedResources(1) | MappingDiagnostic.INCLUDE_COUNT_EXCEEDED
    false    | ["author.manager"]        | ALLOW_INCLUDES.withMaxIncludeDepth(1) | MappingDiagnostic.INCLUDE_DEPTH_EXCEEDED
    false    | ["author"]                | RepresentationPolicy.defaults() | MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE
  }

  def "parameterized resource targets resolve the ID type and require bound generics"() {
    given:
    def json = '{"data":{"type":"generic-articles","relationships":{"author":{"data":{"type":"generic-people","id":"17"}}}}}'
    def type = new TypeReference<GenericCreate<Long>>() {}.getType()

    expect:
    api.resources().readCreate(json, type).author() == new ById(17L)

    when:
    api.resources().readCreate(json, GenericCreate)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNRESOLVED_GENERIC_TYPE
    failure.propertyPath() == "/relationships/author/data"
  }

  private static IdentifierConverter prefixConverter() {
    [
      convert: { Object id -> "wire:$id".toString() },
      parse: { String wire ->
        wire.substring("wire:".length())
      }
    ] as IdentifierConverter
  }

  private static Person person(UUID id, String name) {
    new Person(id, null, name, null)
  }

  private static ResourceReference<Person, UUID> byId(UUID id) {
    ResourceReference.ofId(id)
  }

  private static ResourceReference<Person, UUID> available(Person person) {
    ResourceReference.ofResource(person)
  }

  private static Map identifier(UUID id) {
    [type: "people", id: id.toString()]
  }

  private static String update(Map relationships) {
    JsonOutput.toJson([data: [type: "articles", id: "1", relationships: relationships]])
  }

  private static ResourceWriteOptions options(String... paths) {
    def selection = RepresentationSelection.builder()
    paths.each { selection.include(it) }
    ResourceWriteOptions.defaults().withSelection(selection.build())
  }

  private static Map parse(String json) {
    new JsonSlurper().parseText(json) as Map
  }
}
