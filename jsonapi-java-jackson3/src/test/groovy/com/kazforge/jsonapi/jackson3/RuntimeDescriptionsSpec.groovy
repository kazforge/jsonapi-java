package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.annotation.JsonApiResource
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.fixtures.contract.RenamedKeyArticle
import com.kazforge.jsonapi.fixtures.contract.UuidArticle
import com.kazforge.jsonapi.fixtures.domainpatch.ConventionalIdPatch
import com.kazforge.jsonapi.fixtures.domainread.ArticleCreateRequest
import com.kazforge.jsonapi.fixtures.domainread.FlatDefaultedArticle
import com.kazforge.jsonapi.fixtures.domainwrite.RelationshipContainerFixtures.ArticleWithOptionalId
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericPatch
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericValue
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Article
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.ArticlePatch
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Person
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Identifier
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Linkage
import com.kazforge.jsonapi.mapping.IdentifierConverter
import com.kazforge.jsonapi.mapping.ResourceReference
import com.kazforge.jsonapi.patch.PatchPresence
import spock.lang.Specification
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper

import static com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Use.*
import static com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.ExplicitNull.*
import static com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Omission.*

class RuntimeDescriptionsSpec extends Specification {
  private final Jackson3JsonApi api = JsonApiJackson3.jsonApi(JsonMapper.builder().build())

  @JsonApiResource(type = "writers")
  interface Writers {}

  def "create can describe and bind a DTO without a mapped identifier"() {
    given:
    def create = api.describe(ArticleCreateRequest, CREATE_READ).orElseThrow()
    def body = '{"data":{"type":"articles","attributes":{"title":"News"}}}'

    expect:
    create.resourceType() == "articles"
    create.identifier() == null
    create.attributes()*.name() == ["title"]
    create.attributes().first().logicalName() == "title"
    create.attributes().first().explicitNull() == UNKNOWN
    api.resources().readCreate(body, ArticleCreateRequest).title() == "News"
  }

  def "descriptions expose identifier identity across records and ordinary DTOs"() {
    given:
    def create = api.describe(RenamedKeyArticle, CREATE_READ).orElseThrow()
    def patch = api.describe(RenamedKeyArticle, TYPED_PATCH).orElseThrow()
    def write = api.describe(RenamedKeyArticle, RESOURCE_WRITE).orElseThrow()
    def ordinary = api.describe(FlatDefaultedArticle, RESOURCE_WRITE).orElseThrow()

    expect:
    create.identifier() == new Identifier("articleKey", String)
    patch.identifier() == new Identifier("articleKey", String)
    write.identifier() == new Identifier("articleKey", String)
    ordinary.identifier() == new Identifier("id", String)
  }

  def "identifier hints preserve Java types under custom identifier conversion"() {
    given:
    def id = UUID.fromString("63c265ab-4019-498b-a697-c0af1c689cbc")
    def converter = [
      convert: { UUID value -> value == null ? null : "id-" + value },
      parse: { String wire ->
        wire == null ? null : UUID.fromString(wire.substring(3))
      }
    ] as IdentifierConverter
    def configured = JsonApiJackson3.builder(JsonMapper.builder().build())
        .identifierConverter(converter)
        .build()

    when:
    def create = configured.describe(UuidArticle, CREATE_READ).orElseThrow()
    def patch = configured.describe(UuidArticle.Patch, TYPED_PATCH).orElseThrow()
    def write = configured.describe(UuidArticle, RESOURCE_WRITE).orElseThrow()

    then:
    create.identifier() == new Identifier("id", UUID)
    patch.identifier() == new Identifier("id", UUID)
    write.identifier() == new Identifier("id", UUID)
    configured.resources().writeOne(new UuidArticle(id, "T")).contains('"id":"id-' + id + '"')
  }

  def "optional identifiers expose the raw Optional Java hint"() {
    expect:
    api.describe(ArticleWithOptionalId, CREATE_READ).orElseThrow().identifier() ==
        new Identifier("id", Optional)
    api.describe(ArticleWithOptionalId, TYPED_PATCH).orElseThrow().identifier() ==
        new Identifier("id", Optional)
    api.describe(ArticleWithOptionalId, RESOURCE_WRITE).orElseThrow().identifier() ==
        new Identifier("id", Optional)
  }

  def "the same configured target type drives both descriptions, binding and writing"() {
    given:
    def configured = JsonApiJackson3.jsonApi(JsonMapper.builder().addMixIn(Person, Writers).build())
    def uuid = UUID.fromString("11111111-1111-4111-8111-111111111111")
    def article = new Article("1", ResourceReference.ofId(uuid), [])
    def before = configured.resources().writeOne(article)

    when:
    def create = configured.describe(Article, CREATE_READ).orElseThrow()
    def created = configured.resources().readCreate(before, Article)
    def patch = configured.describe(ArticlePatch, TYPED_PATCH).orElseThrow()
    def write = configured.describe(Article, RESOURCE_WRITE).orElseThrow()
    def input = '{"data":{"type":"articles","id":"1","relationships":{"written-by":{"data":{"type":"writers","id":"' + uuid + '"}}}}}'
    def dto = configured.patches().readPatch(input, ArticlePatch)

    then:
    create.identifier() == new Identifier("id", String)
    create.relationships() == [
      new Linkage("author", "writers", false, null, Person),
      new Linkage("reviewers", "writers", true, null, Person)
    ]
    created.author().id() == uuid
    api.describe(Article, CREATE_READ).orElseThrow().relationships().first().targetType() == "people"
    patch.identifier() == new Identifier("id", String)
    patch.relationships() == [
      new Linkage("written-by", "writers", false, null, Person),
      new Linkage("reviewers", "writers", true, null, Person)
    ]
    write.identifier() == new Identifier("id", String)
    write.relationships() == [
      new Linkage("author", "writers", false, Person, Person),
      new Linkage("reviewers", "writers", true, Person, Person)
    ]
    api.describe(Article, RESOURCE_WRITE).orElseThrow().relationships().first().targetType() == "people"
    dto.author().value().id() == uuid
    dto.reviewers().isOmitted()
    before.contains('"type":"writers"')
    configured.resources().writeOne(article) == before

    when:
    patch.relationships().clear()

    then:
    thrown(UnsupportedOperationException)
  }

  def "the typed PATCH gate distinguishes missing members from explicit null"() {
    given:
    def mixed = OrdinaryPatchFixtures.Mixed
    def attrs = api.describe(mixed, TYPED_PATCH).orElseThrow().attributes().collectEntries {
      [it.name(), it]
    }
    def dto = api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"label":null}}}', mixed)

    expect:
    attrs.checked.omission() == JAVA_NULL
    dto.checked() == null
    attrs.label.omission() == TRACKED
    attrs.label.explicitNull() == ACCEPTED
    attrs.label.javaHint() == String
    dto.label() == PatchPresence.present(null)
    dto.bridge().isOmitted()

    when:
    api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"checked":null}}}', mixed)

    then:
    attrs.checked.explicitNull() == REJECTED
    thrown(JsonApiMappingException)
  }

  def "generic payload classes are hints and output null handling stays unknown"() {
    given:
    def write = api.describe(new TypeReference<GenericValue<Integer>>() {}.type, RESOURCE_WRITE).orElseThrow()
    def patch = api.describe(new TypeReference<GenericPatch<Long>>() {}.type, TYPED_PATCH).orElseThrow()

    expect:
    write.attributes().first().javaHint() == Integer
    write.attributes().first().explicitNull() == UNKNOWN
    patch.attributes().first().javaHint() == Long
    api.describe(ConventionalIdPatch, TYPED_PATCH).isPresent()
  }

  def "unsupported mappings return empty instead of a partial description"() {
    expect:
    api.describe(OrdinaryPatchFixtures.Roles, TYPED_PATCH).isEmpty()
    api.describe(Person, RESOURCE_WRITE).isEmpty()
    api.describe(ResourceReferenceFixtures.NodeArticle, RESOURCE_WRITE).isEmpty()
  }

  def "invalid declarations retain the original diagnostic"() {
    when:
    api.describe(Article, TYPED_PATCH)

    then:
    def failure = thrown(JsonApiMappingException)

    when:
    api.patches().readPatch('{"data":{"type":"articles","id":"1"}}', Article)

    then:
    def bound = thrown(JsonApiMappingException)
    failure.diagnostic() == bound.diagnostic()
    failure.location() == bound.location()
  }
}
