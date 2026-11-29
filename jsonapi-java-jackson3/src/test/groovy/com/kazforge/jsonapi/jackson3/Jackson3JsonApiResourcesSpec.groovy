package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper

import com.kazforge.jsonapi.api.ResourceWriteOptions
import com.kazforge.jsonapi.core.aggregate.ValidationContext
import com.kazforge.jsonapi.core.model.JsonApiObject
import com.kazforge.jsonapi.core.model.Links
import com.kazforge.jsonapi.core.model.Meta
import com.kazforge.jsonapi.core.model.RelationshipData
import com.kazforge.jsonapi.core.model.ResourceIdentity
import com.kazforge.jsonapi.core.validation.EndpointIdentity
import com.kazforge.jsonapi.core.validation.JsonApiValidationException
import com.kazforge.jsonapi.document.DocumentEnvelope
import com.kazforge.jsonapi.document.DocumentReadContext
import com.kazforge.jsonapi.document.PrimaryDataKind
import com.kazforge.jsonapi.fixtures.contract.UuidArticle
import com.kazforge.jsonapi.fixtures.domainread.FlatArticle
import com.kazforge.jsonapi.fixtures.domainwrite.Article
import com.kazforge.jsonapi.fixtures.domainwrite.Comment
import com.kazforge.jsonapi.fixtures.localid.LocalIdentityArticle
import com.kazforge.jsonapi.jackson3.CloseTrackingFixtures.TrackingInputStream
import com.kazforge.jsonapi.jackson3.CloseTrackingFixtures.TrackingOutputStream
import com.kazforge.jsonapi.jackson3.LinkageMapperFixtures.FlatAuthor
import com.kazforge.jsonapi.jackson3.LinkageMapperFixtures.FlatMappedArticle
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericValue
import com.kazforge.jsonapi.mapping.IdentifierConverter
import com.kazforge.jsonapi.representation.IncludePath
import com.kazforge.jsonapi.representation.IncludePolicy
import com.kazforge.jsonapi.representation.RepresentationPolicy
import com.kazforge.jsonapi.representation.RepresentationSelection
import spock.lang.Shared
import spock.lang.Specification
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.JavaType
import tools.jackson.databind.json.JsonMapper

class Jackson3JsonApiResourcesSpec extends Specification {

  @Shared
  Jackson3JsonApi jsonApi = JsonApiJackson3.jsonApi(JsonMapper.builder().build())

  def "jsonapi version configuration rejects null"() {
    when:
    JsonApiJackson3.builder(JsonMapper.builder().build()).jsonApiVersion(null)

    then:
    thrown(NullPointerException)
  }

  def "configured jsonapi version reaches resource output streams"() {
    given:
    def runtime = JsonApiJackson3.builder(JsonMapper.builder().build())
        .jsonApiVersion("1.1")
        .build()
    def out = new TrackingOutputStream(new ByteArrayOutputStream())

    when:
    runtime.resources().writeOne(new Article("1", "T", "B", List.of(), null), out)

    then:
    runtime.documents().read(
        new ByteArrayInputStream(out.bytes()),
        DocumentReadContext.resourceDefaults()).jsonapi() == JsonApiObject.ofVersion("1.1")
    !out.closed
  }

  def "builder identifier conversion applies in both directions"() {
    given:
    def id = UUID.fromString("63c265ab-4019-498b-a697-c0af1c689cbc")
    def converter = [
      convert: { UUID value -> value == null ? null : "id-" + value },
      parse: { String wire ->
        wire == null ? null : wire.substring(3)
      }
    ] as IdentifierConverter
    def runtime = JsonApiJackson3.builder(JsonMapper.builder().build())
        .identifierConverter(converter)
        .build()

    when:
    def json = runtime.resources().writeOne(new UuidArticle(id, "T"))

    then:
    json.contains('"id":"id-' + id + '"')

    when:
    def actual = runtime.resources()."$operation"(json, UuidArticle)

    then:
    actual.id() == id

    where:
    operation << ["readOne", "readCreate"]
  }

  def "compiled configuration example overrides jsonapi defaults with a present-empty object"() {
    given:
    def runtime = JsonApiJackson3.builder(JsonMapper.builder().build()).jsonApiVersion("1.1").build()
    def article = new Article("1", "T", "B", List.of(), null)

    when:
    def explicit = runtime.resources().writeOne(article, RecordConstructionExamples.explicitEmptyJsonApiOptions())
    def inherited = runtime.resources().writeOne(article, RecordConstructionExamples.metadataOptions())
    def cleared = runtime.resources().writeOne(article, ResourceWriteOptions.defaults().withEnvelope(
        DocumentEnvelope.ofJsonApi(JsonApiObject.empty()).withJsonApi(null)))

    then:
    runtime.documents().read(explicit, DocumentReadContext.resourceDefaults()).jsonapi() == JsonApiObject.empty()
    explicit.contains('"jsonapi":{}')
    runtime.documents().read(inherited, DocumentReadContext.resourceDefaults()).jsonapi() == JsonApiObject.ofVersion("1.1")
    runtime.documents().read(inherited, DocumentReadContext.resourceDefaults()).meta() == Meta.of([request: "req-7"])
    runtime.documents().read(cleared, DocumentReadContext.resourceDefaults()).jsonapi() == JsonApiObject.ofVersion("1.1")
  }

  def "envelope helpers preserve absent empty and explicit-null wire states"() {
    given:
    def mapper = JsonMapper.builder().build()
    def article = new Article("1", "T", "B", List.of(), null)

    when:
    def absent = mapper.readTree(jsonApi.resources().writeOne(article,
        ResourceWriteOptions.defaults().withEnvelope(DocumentEnvelope.empty())))
    def empty = mapper.readTree(jsonApi.resources().writeOne(article,
        ResourceWriteOptions.defaults().withEnvelope(DocumentEnvelope.ofLinks(Links.empty())
        .withMeta(Meta.empty()).withJsonApi(JsonApiObject.empty()))))
    def explicitNull = mapper.readTree(jsonApi.resources().writeOne(article,
        ResourceWriteOptions.defaults().withEnvelope(DocumentEnvelope.ofLinks(Links.ofLinks([self: null]))
        .withMeta(Meta.of([missing: null])))))

    then:
    !absent.has("links")
    !absent.has("meta")
    !absent.has("jsonapi")
    empty.path("links") == mapper.readTree('{}')
    empty.path("meta") == mapper.readTree('{}')
    empty.path("jsonapi") == mapper.readTree('{}')
    explicitNull.path("links").has("self")
    explicitNull.path("links").path("self").isNull()
    explicitNull.path("meta").has("missing")
    explicitNull.path("meta").path("missing").isNull()
  }

  def "compiled relationships example writes a links-only relationship"() {
    when:
    def json = jsonApi.documents().write(RecordConstructionExamples.linksOnlyDocument())
    def tree = JsonMapper.builder().build().readTree(json)

    then:
    tree.path("data").path("relationships").path("author").path("links").path("related").asString() == "/articles/1/author"
    !tree.path("data").path("relationships").path("author").has("data")
  }

  def "builder linkage mappers serve custom relationship targets"() {
    given:
    def mapper = { RelationshipData data, JavaType target ->
      if (data instanceof RelationshipData.SingleLinkage) {
        def identifier = ((RelationshipData.SingleLinkage) data).identifier()
        return new FlatAuthor(identifier.type(), identifier.id())
      }
      ((RelationshipData.IdentifierCollectionLinkage) data).identifiers().collect {
        new FlatAuthor(it.type(), it.id())
      }
    } as RelationshipLinkageMapper
    def runtime = JsonApiJackson3.builder(JsonMapper.builder().build())
        .linkageMappers([(FlatAuthor): mapper])
        .build()
    def json = '{"data":{"type":"articles","id":"1","attributes":{"title":"T"},' +
        '"relationships":{"author":{"data":{"type":"people","id":"p1"}},' +
        '"contributors":{"data":[{"type":"people","id":"p2"}]}}}}'

    when:
    def article = runtime.resources()."$operation"(json, FlatMappedArticle)

    then:
    article.author() == new FlatAuthor("people", "p1")
    article.contributors() == [
      new FlatAuthor("people", "p2")
    ]

    where:
    operation << ["readOne", "readCreate"]
  }

  def "generic Type overloads retain full type fidelity"() {
    given:
    def valueType = new TypeReference<GenericValue<String>>() {}.getType()
    def one = '{"data":{"type":"things","id":"1","attributes":{"value":"v"}}}'
    def many = '{"data":[{"type":"things","id":"1","attributes":{"value":"v"}}]}'

    when:
    def single = jsonApi.resources().readOne(one, valueType)
    def collection = jsonApi.resources().readMany(many, valueType)
    def streamSingle = jsonApi.resources().readOne(new ByteArrayInputStream(one.bytes), valueType)
    def streamMany = jsonApi.resources().readMany(new ByteArrayInputStream(many.bytes), valueType)

    then:
    single == new GenericValue("1", "v")
    collection == [new GenericValue("1", "v")]
    streamSingle == single
    streamMany == collection
  }

  def "resource stream overloads preserve results and caller ownership"() {
    given:
    def article = new Article("1", "Hello", "B", List.of(), null)
    def one = jsonApi.resources().writeOne(article)
    def many = jsonApi.resources().writeMany([article])
    def options = ResourceWriteOptions.defaults()
    def manyInput = new TrackingInputStream(many.bytes)
    def oneTypeInput = new TrackingInputStream(one.bytes)
    def manyTypeInput = new TrackingInputStream(many.bytes)
    def oneDocumentInput = new TrackingInputStream(one.bytes)
    def manyDocumentInput = new TrackingInputStream(many.bytes)
    def oneOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def oneOptionsOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def manyOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def manyOptionsOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def createOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def createOptionsOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def updateOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def updateOptionsOut = new TrackingOutputStream(new ByteArrayOutputStream())

    when:
    def readMany = jsonApi.resources().readMany(manyInput, FlatArticle)
    def readOneType = jsonApi.resources().readOne(oneTypeInput, FlatArticle)
    def readManyType = jsonApi.resources().readMany(manyTypeInput, FlatArticle)
    def oneDocument = jsonApi.resources().readOneDocument(oneDocumentInput, FlatArticle)
    def manyDocument = jsonApi.resources().readManyDocument(manyDocumentInput, FlatArticle)
    jsonApi.resources().writeOne(article, oneOut)
    jsonApi.resources().writeOne(article, options, oneOptionsOut)
    jsonApi.resources().writeMany([article], manyOut)
    jsonApi.resources().writeMany([article], options, manyOptionsOut)
    jsonApi.resources().writeCreateDocument(article, createOut)
    jsonApi.resources().writeCreateDocument(article, options, createOptionsOut)
    jsonApi.resources().writeUpdateDocument(article, null, updateOut)
    jsonApi.resources().writeUpdateDocument(article, null, options, updateOptionsOut)

    then:
    readMany*.id() == ["1"]
    readOneType.id() == "1"
    readManyType*.id() == ["1"]
    oneDocument.resource().id() == "1"
    manyDocument.resources()*.id() == ["1"]
    jsonApi.resources().readOne(new ByteArrayInputStream(oneOut.bytes()), FlatArticle).id() == "1"
    jsonApi.resources().readOne(new ByteArrayInputStream(oneOptionsOut.bytes()), FlatArticle).id() == "1"
    jsonApi.resources().readMany(new ByteArrayInputStream(manyOut.bytes()), FlatArticle)*.id() == ["1"]
    jsonApi.resources().readMany(new ByteArrayInputStream(manyOptionsOut.bytes()), FlatArticle)*.id() == ["1"]
    jsonApi.resources().readOne(new ByteArrayInputStream(createOut.bytes()), FlatArticle).id() == "1"
    jsonApi.resources().readOne(new ByteArrayInputStream(createOptionsOut.bytes()), FlatArticle).id() == "1"
    jsonApi.resources().readOne(new ByteArrayInputStream(updateOut.bytes()), FlatArticle).id() == "1"
    jsonApi.resources().readOne(new ByteArrayInputStream(updateOptionsOut.bytes()), FlatArticle).id() == "1"
    !manyInput.closed
    !oneTypeInput.closed
    !manyTypeInput.closed
    !oneDocumentInput.closed
    !manyDocumentInput.closed
    !oneOut.closed
    !oneOptionsOut.closed
    !manyOut.closed
    !manyOptionsOut.closed
    !createOut.closed
    !createOptionsOut.closed
    !updateOut.closed
    !updateOptionsOut.closed
  }

  def "create and update authoring select core validation usage"() {
    given:
    def article = new Article("1", "T", "B", List.of(), null)
    def local = new LocalIdentityArticle(null, "lid-1", "Draft")

    when:
    def createJson = jsonApi.resources().writeCreateDocument(local)

    then:
    createJson.contains('"lid":"lid-1"')
    !createJson.contains('"id"')

    when:
    jsonApi.resources().writeOne(local)

    then:
    thrown(JsonApiValidationException)

    when:
    def updateJson = jsonApi.resources().writeUpdateDocument(
        article, new EndpointIdentity("articles", "1"))

    then:
    updateJson.contains('"id":"1"')

    when:
    jsonApi.resources().writeUpdateDocument(article, new EndpointIdentity("articles", "other"))

    then:
    thrown(JsonApiValidationException)
  }

  def "sparse-fieldset write provenance reads back with configured exemptions"() {
    given:
    def options = new ResourceWriteOptions(
        DocumentEnvelope.empty(),
        RepresentationSelection.builder()
        .include(IncludePath.of("comments"))
        .fields("articles", "title")
        .build())
    def policy = RepresentationPolicy.defaults().withIncludePolicy(IncludePolicy.allowAll())
    def runtime = JsonApiJackson3.builder(JsonMapper.builder().build())
        .representationPolicy(policy)
        .build()
    def article = new Article("1", "Hello", "Body text", [
      new Comment("c1", "Nice", null)
    ], null)
    def readContext = DocumentReadContext.of(
        ValidationContext.defaults().withSparseFieldsetLinkageExemptions(
        Set.of(ResourceIdentity.ofId("comments", "c1"))),
        PrimaryDataKind.RESOURCE)

    when:
    def json = runtime.resources().writeOne(article, options)
    def roundTrip = runtime.documents().read(json, readContext)

    then:
    roundTrip.included() != null
    roundTrip.included().size() == 1
    roundTrip.included()[0].type() == "comments"
    !json.contains("Body text")
    json.contains("Hello")
  }
}
