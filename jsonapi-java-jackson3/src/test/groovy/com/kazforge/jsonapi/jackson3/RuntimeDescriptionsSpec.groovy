package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.annotation.JsonApiResource
import com.kazforge.jsonapi.api.JsonApi
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.fixtures.domainpatch.ConventionalIdPatch
import com.kazforge.jsonapi.fixtures.domainread.ArticleCreateRequest
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericPatch
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericValue
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Article
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.ArticlePatch
import com.kazforge.jsonapi.jackson3.ResourceReferenceFixtures.Person
import com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription.Linkage
import com.kazforge.jsonapi.mapping.ResourceReference
import com.kazforge.jsonapi.patch.PatchPresence
import spock.lang.Specification
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper

import static com.kazforge.jsonapi.jackson3.RuntimeDescriptions.describe
import static com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription.Use.*
import static com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription.ExplicitNull.*
import static com.kazforge.jsonapi.jackson3.internal.mapping.ResourceDescription.Omission.*

class RuntimeDescriptionsSpec extends Specification {
  private final JsonApi api = JsonApiJackson3.jsonApi(JsonMapper.builder().build())

  @JsonApiResource(type = "writers")
  interface Writers {}

  def "create can describe and bind a DTO without a mapped identifier"() {
    given:
    def create = describe(api, ArticleCreateRequest, CREATE_READ).orElseThrow()
    def body = '{"data":{"type":"articles","attributes":{"title":"News"}}}'

    expect:
    create.resourceType() == "articles"
    create.attributes()*.name() == ["title"]
    create.attributes().first().logicalName() == "title"
    create.attributes().first().explicitNull() == UNKNOWN
    api.resources().readCreate(body, ArticleCreateRequest).title() == "News"
  }

  def "the same configured target type drives both descriptions, binding and writing"() {
    given:
    def configured = JsonApiJackson3.jsonApi(JsonMapper.builder().addMixIn(Person, Writers).build())
    def uuid = UUID.fromString("11111111-1111-4111-8111-111111111111")
    def article = new Article("1", ResourceReference.ofId(uuid), [])
    def before = configured.resources().writeOne(article)

    when:
    def create = describe(configured, Article, CREATE_READ).orElseThrow()
    def created = configured.resources().readCreate(before, Article)
    def patch = describe(configured, ArticlePatch, TYPED_PATCH).orElseThrow()
    def write = describe(configured, Article, RESOURCE_WRITE).orElseThrow()
    def input = '{"data":{"type":"articles","id":"1","relationships":{"written-by":{"data":{"type":"writers","id":"' + uuid + '"}}}}}'
    def dto = configured.patches().readPatch(input, ArticlePatch)

    then:
    create.relationships() == [
      new Linkage("author", "writers", false, null),
      new Linkage("reviewers", "writers", true, null)
    ]
    created.author().id() == uuid
    describe(api, Article, CREATE_READ).orElseThrow().relationships().first().targetType() == "people"
    patch.relationships() == [
      new Linkage("written-by", "writers", false, null),
      new Linkage("reviewers", "writers", true, null)
    ]
    write.relationships() == [
      new Linkage("author", "writers", false, Person),
      new Linkage("reviewers", "writers", true, Person)
    ]
    describe(api, Article, RESOURCE_WRITE).orElseThrow().relationships().first().targetType() == "people"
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
    def attrs = describe(api, mixed, TYPED_PATCH).orElseThrow().attributes().collectEntries {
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
    def write = describe(api, new TypeReference<GenericValue<Integer>>() {}.type, RESOURCE_WRITE).orElseThrow()
    def patch = describe(api, new TypeReference<GenericPatch<Long>>() {}.type, TYPED_PATCH).orElseThrow()

    expect:
    write.attributes().first().javaHint() == Integer
    write.attributes().first().explicitNull() == UNKNOWN
    patch.attributes().first().javaHint() == Long
    describe(api, ConventionalIdPatch, TYPED_PATCH).isPresent()
  }

  def "unsupported mappings and runtime do not manufacture facts"() {
    given:
    JsonApi other = Mock()

    expect:
    describe(other, ArticlePatch, TYPED_PATCH).isEmpty()
    describe(api, OrdinaryPatchFixtures.Roles, TYPED_PATCH).isEmpty()
    describe(api, Person, RESOURCE_WRITE).isEmpty()
    describe(api, ResourceReferenceFixtures.NodeArticle, RESOURCE_WRITE).isEmpty()
  }

  def "invalid declarations retain the original diagnostic"() {
    when:
    describe(api, Article, TYPED_PATCH)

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
