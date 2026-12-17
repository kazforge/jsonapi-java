package com.kazforge.jsonapi.jackson3.contract

import com.kazforge.jsonapi.api.JsonApi
import com.kazforge.jsonapi.core.model.ResourceObject
import com.kazforge.jsonapi.core.validation.ValidationRuleCode
import com.kazforge.jsonapi.diagnostic.CodecFailureCategory
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.fixtures.contract.UuidArticle
import com.kazforge.jsonapi.fixtures.domainpatch.WholeMetaTargetFixtures.DuplicateMetaNoIdArticle
import com.kazforge.jsonapi.fixtures.domainpatch.WholeMetaTargetFixtures.ScalarMetaArticle
import com.kazforge.jsonapi.fixtures.domainread.ArticleCreateRequest
import com.kazforge.jsonapi.fixtures.domainread.FlatArticle
import com.kazforge.jsonapi.fixtures.domainwrite.WriteDiagnosticsFixtures.DuplicateIdEntity
import com.kazforge.jsonapi.fixtures.domainwrite.WriteDiagnosticsFixtures.DuplicateLidEntity
import com.kazforge.jsonapi.fixtures.domainwrite.WriteDiagnosticsFixtures.InvalidAttrNameEntity
import com.kazforge.jsonapi.fixtures.domainwrite.WriteDiagnosticsFixtures.InvalidTypeEntity
import com.kazforge.jsonapi.fixtures.enveloperead.FlatThrowingArticle
import com.kazforge.jsonapi.fixtures.generic.ParameterizedBindingFixtures.GenericCreateValue
import com.kazforge.jsonapi.fixtures.localid.LocalIdentityArticle
import com.kazforge.jsonapi.fixtures.localid.LocalIdOnlyComment
import com.kazforge.jsonapi.jackson3.CloseTrackingFixtures.TrackingInputStream
import com.kazforge.jsonapi.jackson3.JsonApiJackson3
import com.kazforge.jsonapi.mapping.IdentifierConverter
import spock.lang.Specification
import tools.jackson.core.JsonParser
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.module.SimpleModule
import tools.jackson.databind.PropertyNamingStrategies

import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

import static com.kazforge.jsonapi.api.CreateIdPolicy.ALLOW
import static com.kazforge.jsonapi.api.CreateIdPolicy.REJECT

class Jackson3CreateReadCharacterizationSpec extends Specification {

  private final JsonApi api = JsonApiJackson3.jsonApi(JsonMapper.builder().build())

  def "create reads use the configured mapper property names"() {
    given:
    JsonApi configured = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .propertyNamingStrategy(PropertyNamingStrategies.UPPER_CAMEL_CASE).build())

    when:
    def result = configured.resources().readCreate(
        '{"data":{"type":"articles","attributes":{"Title":"Draft"}}}', ArticleCreateRequest)

    then:
    result.title() == "Draft"
  }

  def "create reads keep identity roles independent across all overloads"() {
    given:
    def json = '{"data":{"type":"articles",' + identity + '"attributes":{"title":"Draft"}}}'
    def input = new TrackingInputStream(json.getBytes(StandardCharsets.UTF_8))
    def typeInput = new TrackingInputStream(json.getBytes(StandardCharsets.UTF_8))
    Type target = LocalIdentityArticle
    def expected = new LocalIdentityArticle(id, lid, "Draft")

    expect:
    api.resources().readCreate(json, LocalIdentityArticle) == expected
    api.resources().readCreate(input, LocalIdentityArticle) == expected
    api.resources().readCreate(json, target) == expected
    api.resources().readCreate(typeInput, target) == expected
    !input.closed
    !typeInput.closed

    where:
    identity | id | lid
    '' | null | null
    '"id":"1",' | "1" | null
    '"lid":"draft-1",' | null | "draft-1"
    '"id":"1","lid":"draft-1",' | "1" | "draft-1"
  }

  def "identifier-free generic create reads preserve nested attribute type"() {
    given:
    def target = new TypeReference<GenericCreateValue<List<URI>>>() {}.getType()
    def json = '{"data":{"type":"things","attributes":{"value":["/draft"]}}}'
    def input = new TrackingInputStream(json.getBytes(StandardCharsets.UTF_8))
    def expected = new GenericCreateValue([URI.create("/draft")])

    expect:
    api.resources().readCreate(json, target) == expected
    api.resources().readCreate(input, target) == expected
    !input.closed
  }

  def "create and response mappings stay isolated when #firstOperation comes first"() {
    given:
    def resources = api.resources()
    def create = '{"data":{"type":"articles","attributes":{"title":"Draft"}}}'
    def response = '{"data":{"type":"articles","id":"1","attributes":{"title":"Draft"}}}'
    def input = new TrackingInputStream(create.bytes)

    when:
    if (firstOperation == "create") {
      assert resources.readCreate(input, ArticleCreateRequest) == new ArticleCreateRequest("Draft")
      assert !input.closed
    }
    resources.readOne(response, ArticleCreateRequest)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.MISSING_IDENTIFIER
    failure.location() == null

    and:
    resources.readCreate(create, ArticleCreateRequest) == new ArticleCreateRequest("Draft")

    where:
    firstOperation << ["create", "response"]
  }

  def "identifier-free resource declarations are still rejected by #operation"() {
    given:
    def json = '{"data":{"type":"articles","id":"1"}}'
    def dto = new ArticleCreateRequest("Draft")

    when:
    switch (operation) {
      case "response write": api.resources().writeOne(dto); break
      case "create write": api.resources().writeCreateDocument(dto); break
      case "typed PATCH": api.patches().readPatch(json, ArticleCreateRequest); break
      case "command PATCH": api.patches().readCommand(json, ArticleCreateRequest); break
      case "advanced read":
        JsonApiJackson3.resourceBinder(JsonMapper.builder().build())
            .fromResource(ResourceObject.of("articles", "1"), ArticleCreateRequest)
        break
    }

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.MISSING_IDENTIFIER
    failure.resourceClass() == ArticleCreateRequest

    where:
    operation << [
      "response write",
      "create write",
      "typed PATCH",
      "command PATCH",
      "advanced read"
    ]
  }

  def "create reads accept matching self linkage and ordinary null or empty linkage"() {
    given:
    def json = '{"data":{"type":"articles","lid":"draft-1","relationships":{' +
        '"author":{"data":' + author + '},"comments":{"data":' + comments + '}}}}'

    when:
    def result = api.resources().readCreate(json, FlatArticle)

    then:
    result.id() == null
    result.author()?.lid() == expectedLid
    result.comments().size() == count

    where:
    author | comments | expectedLid | count
    '{"type":"articles","lid":"draft-1"}' | '[{"type":"articles","lid":"draft-1"}]' | "draft-1" | 1
    'null' | '[]' | null | 0
  }

  def "create validation reports stable diagnostics before binding for every overload"(String overload, List<Object> invalid) {
    given:
    String json = invalid[0] as String
    ValidationRuleCode code = invalid[1] as ValidationRuleCode
    String pointer = invalid[2] as String
    def input = new TrackingInputStream(json.getBytes(StandardCharsets.UTF_8))
    Type target = LocalIdentityArticle

    when:
    switch (overload) {
      case "text-class": api.resources().readCreate(json, LocalIdentityArticle); break
      case "stream-class": api.resources().readCreate(input, LocalIdentityArticle); break
      case "text-type": api.resources().readCreate(json, target); break
      case "stream-type": api.resources().readCreate(input, target); break
    }

    then:
    def failure = thrown(JsonApiDocumentReadException)
    failure.category() == CodecFailureCategory.AGGREGATE_VALIDATION
    failure.ruleCode() == code
    failure.jsonPointer() == pointer
    !input.closed

    where:
    [overload, invalid] << [
      [
        "text-class",
        "stream-class",
        "text-type",
        "stream-type"
      ],
      [
        [
          '{"meta":{}}',
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          '/data'
        ],
        [
          '{"errors":[{"title":"Failed"}]}',
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          '/data'
        ],
        [
          '{"data":null}',
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          '/data'
        ],
        [
          '{"data":[]}',
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          '/data'
        ],
        [
          '{"data":[{"type":"articles","id":"1"}]}',
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          '/data'
        ],
        [
          '{"data":{"type":"articles","relationships":{"author":{"meta":{}}}}}',
          ValidationRuleCode.RELATIONSHIP_DATA_REQUIRED,
          '/data/relationships/author/data'
        ],
        [
          '{"data":{"type":"articles","lid":"a","relationships":{"author":{"data":{"type":"articles","lid":"b"}}}}}',
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          '/data/relationships/author/data/id'
        ],
        [
          '{"data":{"type":"articles","lid":"a","relationships":{"author":{"data":{"type":"people","lid":"a"}}}}}',
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          '/data/relationships/author/data/id'
        ],
        [
          '{"data":{"type":"articles","relationships":{"author":{"data":{"type":"articles","lid":"a"}}}}}',
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          '/data/relationships/author/data/id'
        ],
        [
          '{"data":{"type":"articles"},"included":[{"type":"people","lid":"a"}]}',
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          '/included/0/id'
        ],
        [
          '{"data":{"type":"articles"},"included":[{"type":"people","id":"1"}]}',
          ValidationRuleCode.FULL_LINKAGE_VIOLATION,
          '/included'
        ]
      ]
    ].combinations()
  }

  def "included resources validate without DTO hydration"() {
    given:
    def json = '{"data":{"type":"articles","relationships":{"author":{"data":{"type":"people","id":"p1"}}}},' +
        '"included":[{"type":"people","id":"p1","attributes":{"name":"Ada"},"relationships":{"avatar":{"links":{"related":"/avatar"}}}}]}'

    when:
    def result = api.resources().readCreate(json, FlatArticle)

    then:
    result.author().id() == "p1"
  }

  def "response reads still require primary ids"() {
    when:
    api.resources().readOne('{"data":{"type":"articles","lid":"a"}}', LocalIdentityArticle)

    then:
    def failure = thrown(JsonApiDocumentReadException)
    failure.category() == CodecFailureCategory.AGGREGATE_VALIDATION
    failure.ruleCode() == ValidationRuleCode.RESOURCE_ID_REQUIRED
    failure.jsonPointer() == '/data/id'
  }

  def "create reads retain mapping failures"() {
    when:
    api.resources().readCreate('{"data":{"type":"people"}}', LocalIdentityArticle)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.RESOURCE_TYPE_MISMATCH
    failure.location().pointer() == '/type'
  }

  def "reject supplied primary ID before identifier parsing or DTO creation"() {
    given:
    def converter = Mock(IdentifierConverter)
    def resources = JsonApiJackson3.builder(JsonMapper.builder().build())
        .identifierConverter(converter).build().resources()
    def json = '{"data":{"type":"' + wireType + '","id":"' + id + '","attributes":{"title":"boom"}}}'
    def input = new TrackingInputStream(json.bytes)

    when:
    resources.readCreateWithSources(input, target, REJECT)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.CLIENT_GENERATED_ID_NOT_ALLOWED
    failure.resourceClass() == target
    failure.location().pointer() == '/id'
    0 * converter._
    !input.closed

    where:
    wireType            | target              | id
    "articles"          | UuidArticle         | "not-a-uuid"
    "throwing-articles" | FlatThrowingArticle | "1"
    "comments"          | LocalIdOnlyComment  | ""
  }

  def "reject supplied primary ID before deserializing or constructing an identifier-free DTO"() {
    given:
    def converter = Mock(IdentifierConverter)
    def conversions = new AtomicInteger()
    def module = new SimpleModule().addDeserializer(String, new ValueDeserializer<String>() {
          @Override
          String deserialize(JsonParser parser, DeserializationContext context) {
            conversions.incrementAndGet()
            parser.getString()
          }
        })
    def resources = JsonApiJackson3.builder(JsonMapper.builder().addModule(module).build())
        .identifierConverter(converter).build().resources()
    def json = '{"data":{"type":"articles","id":"not-a-uuid","attributes":{"title":"boom"}}}'

    when:
    resources.readCreateWithSources(json, ArticleCreateRequest, REJECT)

    then:
    def rejected = thrown(JsonApiMappingException)
    rejected.diagnostic() == MappingDiagnostic.CLIENT_GENERATED_ID_NOT_ALLOWED
    rejected.propertyPath() == '/id'
    conversions.get() == 0
    0 * converter._

    when:
    resources.readCreateWithSources(json, ArticleCreateRequest, ALLOW)

    then:
    def binding = thrown(JsonApiMappingException)
    binding.cause?.cause?.message == "creator rejected value"
    conversions.get() == 1
  }

  def "unmapped identities never fall back to the other mapped role"() {
    expect:
    api.resources().readCreate('{"data":{"type":"comments","id":"1"}}', LocalIdOnlyComment).localId() == null
    api.resources().readCreate('{"data":{"type":"articles","lid":"local"}}', FlatArticle).id() == null
  }

  def "ID policy preserves create document failures"() {
    when:
    api.resources().readCreateWithSources(json, ArticleCreateRequest, REJECT)

    then:
    def failure = thrown(JsonApiDocumentReadException)
    failure.category() == category
    failure.ruleCode() == rule
    failure.jsonPointer() == pointer

    where:
    json                                                                             | category                                  | rule                                              | pointer
    '{"data":{"type":"articles","id":null}}'                                         | CodecFailureCategory.UNEXPECTED_TOKEN     | null                                              | '/data/id'
    '{"data":{"type":"articles","id":42}}'                                           | CodecFailureCategory.UNEXPECTED_TOKEN     | null                                              | '/data/id'
    '{"data":{"type":"articles","id":"1","lid":42}}'                                 | CodecFailureCategory.UNEXPECTED_TOKEN     | null                                              | '/data/lid'
    '{"data":{"type":42,"id":"1"}}'                                                  | CodecFailureCategory.UNEXPECTED_TOKEN     | null                                              | '/data/type'
    '{"data":[{"type":"articles","id":"1"}]}'                                        | CodecFailureCategory.AGGREGATE_VALIDATION | ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE | '/data'
    '{"data":{"type":"articles","id":"1"},"included":[{"type":"people","id":"p1"}]}' | CodecFailureCategory.AGGREGATE_VALIDATION | ValidationRuleCode.FULL_LINKAGE_VIOLATION         | '/included'
  }

  def "ID policy preserves mapping configuration and resource type diagnostics"() {
    when:
    api.resources().readCreateWithSources('{"data":{"type":"' + wireType + '","id":"1"}}', target, REJECT)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == code
    failure.location()?.pointer() == pointer

    where:
    wireType   | target                   | code                                      | pointer
    "people"   | ArticleCreateRequest     | MappingDiagnostic.RESOURCE_TYPE_MISMATCH  | '/type'
    "articles" | ScalarMetaArticle        | MappingDiagnostic.INVALID_META_TARGET    | '/meta'
    "articles" | DuplicateMetaNoIdArticle | MappingDiagnostic.DUPLICATE_ROLE          | '/meta'
    "dup-ids"  | DuplicateIdEntity        | MappingDiagnostic.DUPLICATE_ROLE          | null
    "dup-lids" | DuplicateLidEntity       | MappingDiagnostic.DUPLICATE_ROLE          | null
    "articles" | InvalidTypeEntity        | MappingDiagnostic.INVALID_RESOURCE_TYPE  | null
    "invalid"  | InvalidAttrNameEntity    | MappingDiagnostic.INVALID_ATTRIBUTE_NAME  | null
  }

  def "null create ID policy fails before reading the stream"() {
    given:
    def input = new TrackingInputStream('{}'.bytes)

    when:
    api.resources().readCreateWithSources(input, LocalIdentityArticle, null)

    then:
    thrown(NullPointerException)
    input.available() == 2
    !input.closed
  }

  def "malformed create input preserves diagnostics and caller stream ownership"() {
    given:
    def input = new TrackingInputStream('{'.getBytes(StandardCharsets.UTF_8))

    when:
    api.resources().readCreate(input, LocalIdentityArticle)

    then:
    def failure = thrown(JsonApiDocumentReadException)
    failure.category() == CodecFailureCategory.MALFORMED_JSON
    !input.closed
  }
}
