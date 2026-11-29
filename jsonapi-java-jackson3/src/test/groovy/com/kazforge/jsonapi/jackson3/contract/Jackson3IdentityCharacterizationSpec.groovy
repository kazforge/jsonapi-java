package com.kazforge.jsonapi.jackson3.contract

import com.kazforge.jsonapi.api.JsonApi
import com.kazforge.jsonapi.core.aggregate.ValidationContext
import com.kazforge.jsonapi.core.validation.DocumentUsage
import com.kazforge.jsonapi.core.validation.EndpointIdentity
import com.kazforge.jsonapi.core.validation.ValidationRuleCode
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.document.DocumentReadContext
import com.kazforge.jsonapi.document.PrimaryDataKind
import com.kazforge.jsonapi.fixtures.contract.RenamedKeyArticle
import com.kazforge.jsonapi.fixtures.contract.RenamedLidArticle
import com.kazforge.jsonapi.fixtures.contract.UuidArticle
import com.kazforge.jsonapi.fixtures.domainwrite.BlogWithJsonProperty
import com.kazforge.jsonapi.fixtures.domainwrite.ConventionalId
import com.kazforge.jsonapi.fixtures.localid.LocalIdentityArticle
import com.kazforge.jsonapi.jackson3.JsonApiJackson3
import groovy.json.JsonSlurper
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

/**
 * Identity characterization contract observed through the Level-1 {@code JsonApi} contract:
 * {@code id} and {@code lid} are independent identity roles that map only to their own JSON:API
 * members, the conventional external name {@code id} supplies the identifier without an explicit
 * annotation, backend renames of identifier properties never move the wire members, and
 * create-request authoring keeps lid-only and identity-less primaries absent rather than inventing
 * an {@code id}.
 */
class Jackson3IdentityCharacterizationSpec extends Specification {

  private static final UUID ARTICLE_ID = UUID.fromString("a34fb602-42da-4c16-bc3e-4fb9c8fbd410")

  private JsonApi api() {
    JsonApiJackson3.jsonApi(JsonMapper.builder().build())
  }

  private static Map<String, Object> parse(String json) {
    new JsonSlurper().parseText(json) as Map<String, Object>
  }

  def "a UUID resource id is a JSON string and binds back to the declared type"() {
    given:
    def resources = api().resources()
    def article = new UuidArticle(ARTICLE_ID, "Draft")

    when:
    def json = resources.writeOne(article)

    then:
    parse(json).data.id == ARTICLE_ID.toString()
    resources.readOne(json, UuidArticle) == article
    resources.readCreate(json, UuidArticle) == article
    resources.readCreate('{"data":{"type":"articles","attributes":{"title":"Draft"}}}', UuidArticle) ==
        new UuidArticle(null, "Draft")
  }

  def "PATCH compares the endpoint spelling before binding the id to UUID"() {
    given:
    def runtime = api()
    String upper = ARTICLE_ID.toString().toUpperCase(Locale.ROOT)
    String json = """{"data":{"type":"articles","id":"$upper"}}"""
    def update = ValidationContext.defaults().withDocumentUsage(DocumentUsage.UPDATE_REQUEST)
    def target = new EndpointIdentity("articles", upper)
    def matching = DocumentReadContext.of(
        update.withExpectedEndpointIdentity(target), PrimaryDataKind.RESOURCE)

    when:
    def document = runtime.documents().read(json, matching)
    def patch = runtime.patches().bindPatch(document, UuidArticle.Patch)

    then:
    patch.id() == ARTICLE_ID
    patch.title().isOmitted()

    when: "the route uses lowercase for the same UUID"
    def lower = new EndpointIdentity("articles", ARTICLE_ID.toString())
    def mismatching = DocumentReadContext.of(
        update.withExpectedEndpointIdentity(lower), PrimaryDataKind.RESOURCE)
    runtime.documents().read(json, mismatching)

    then:
    def mismatch = thrown(JsonApiDocumentReadException)
    mismatch.ruleCode() == ValidationRuleCode.ENDPOINT_IDENTITY_MISMATCH
    mismatch.jsonPointer() == "/data/id"
  }

  def "a malformed UUID in #operation fails conversion at the resource-relative id"() {
    given:
    def runtime = api()
    String json = '{"data":{"type":"articles","id":"not-a-uuid","attributes":{"title":"Draft"}}}'

    when:
    if (operation == "create") {
      runtime.resources().readCreate(json, UuidArticle)
    } else {
      runtime.patches().readPatch(json, UuidArticle.Patch)
    }

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.IDENTIFIER_CONVERSION_FAILED
    failure.propertyPath() == "/id"

    where:
    operation << ["create", "PATCH"]
  }

  def "writes both identity members from the independent id and lid roles"() {
    given:
    def json = api().resources().writeOne(new LocalIdentityArticle("123", "tmp-1", "Title"))
    def document = parse(json)

    expect:
    document.data.type == "articles"
    document.data.id == "123"
    document.data.lid == "tmp-1"

    and:
    def bound = api().resources().readOne(json, LocalIdentityArticle)
    bound == new LocalIdentityArticle("123", "tmp-1", "Title")
  }

  def "omits the lid member when the lid role carries no value"() {
    given:
    def json = api().resources().writeOne(new LocalIdentityArticle("123", null, "Title"))
    def document = parse(json)

    expect:
    document.data.id == "123"
    !document.data.containsKey("lid")

    and:
    api().resources().readOne(json, LocalIdentityArticle) == new LocalIdentityArticle("123", null, "Title")
  }

  def "treats the conventional id external name as the identifier without an explicit annotation"() {
    given:
    def json = api().resources().writeOne(new ConventionalId("42", "Name"))
    def document = parse(json)

    expect:
    document.data.type == "conventionals"
    document.data.id == "42"

    and:
    document.data.attributes == ["name": "Name"]

    and:
    api().resources().readOne(json, ConventionalId) == new ConventionalId("42", "Name")
  }

  def "keeps the wire member id when the identifier property is backend-renamed"() {
    given:
    def json = api().resources().writeOne(new BlogWithJsonProperty("b1", "Title"))
    def document = parse(json)

    expect:
    document.data.type == "blogs"
    document.data.id == "b1"
    !document.data.containsKey("blog_id")

    and:
    document.data.attributes == ["blog_title": "Title"]

    and:
    api().resources().readOne(json, BlogWithJsonProperty) == new BlogWithJsonProperty("b1", "Title")
  }

  def "keeps the wire member lid when the local identifier property is backend-renamed"() {
    given:
    def json = api().resources().writeOne(new RenamedLidArticle("1", "local-1", "T"))
    def document = parse(json)

    expect:
    document.data.type == "articles"
    document.data.lid == "local-1"
    !document.data.containsKey("wire-local-id")

    and:
    document.data.attributes == ["title": "T"]

    and:
    api().resources().readOne(json, RenamedLidArticle) == new RenamedLidArticle("1", "local-1", "T")
  }

  def "keeps the three property naming concepts distinct at once"() {
    given:
    def json = api().resources().writeOne(new RenamedKeyArticle("k1", "Headline"))
    def document = parse(json)

    expect:
    document.data.type == "articles"
    document.data.id == "k1"
    !document.data.containsKey("key")

    and:
    document.data.attributes == ["wire-headline": "Headline"]

    and:
    api().resources().readOne(json, RenamedKeyArticle) == new RenamedKeyArticle("k1", "Headline")
  }

  def "authors a lid-only create document without promoting lid to id"() {
    when:
    def json = api().resources().writeCreateDocument(new LocalIdentityArticle(null, "tmp-1", "Title"))
    def document = parse(json)

    then:
    document.data.type == "articles"
    !document.data.containsKey("id")
    document.data.lid == "tmp-1"
  }

  def "authors an identity-less create document with absent id and lid"() {
    when:
    def json = api().resources().writeCreateDocument(new LocalIdentityArticle(null, null, "Title"))
    def document = parse(json)

    then:
    document.data.type == "articles"
    !document.data.containsKey("id")
    !document.data.containsKey("lid")
    document.data.attributes == ["title": "Title"]
  }

  def "binds wire id and lid members back into their independent roles on read"() {
    given:
    def json = '{"data":{"type":"articles","id":"123","lid":"tmp-1","attributes":{"title":"Title"}}}'

    expect:
    api().resources().readOne(json, LocalIdentityArticle) == new LocalIdentityArticle("123", "tmp-1", "Title")
  }
}
