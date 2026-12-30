package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.core.model.ResourceIdentifier
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.document.DocumentReadContext
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.CreatorOnly
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.DerivedAuthor
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.GetterOnlyApplicationPresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.GetterOnlyWildcardRelationship
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.IncludedView
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.LocalIdPresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.NestedSetterOnly
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadOnlyAuthor
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadOnlyLabel
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadOnlyMeta
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadOnlyTitle
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadablePresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadableViewAddress
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadableViewPresenceAddress
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ReadableVerificationWithSetterOnly
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.RefinedAttribute
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.SetterOnlyPresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.SetterOnlyTitle
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ViewExcludedIdentifier
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ViewExcludedNestedPresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.ViewExcludedSetterOnlyPresence
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.WholeDeserializedPatch
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.WriteOnlyPlainSecret
import com.kazforge.jsonapi.jackson3.InputOnlyPatchFixtures.WriteOnlySecret
import com.kazforge.jsonapi.jackson3.mapping.ResourceDescription
import com.kazforge.jsonapi.mapping.BindingSource.Presence
import com.kazforge.jsonapi.patch.PatchPresence
import groovy.json.JsonSlurper
import spock.lang.Specification
import spock.lang.Unroll
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper

import static com.kazforge.jsonapi.jackson3.mapping.ResourceDescription.Omission.TRACKED

class InputOnlyPatchDtoBindingSpec extends Specification {

  private final Jackson3JsonApi api = JsonApiJackson3.jsonApi(JsonMapper.builder().build())

  def "a setter-only ordinary attribute binds supplied values and leaves omission as null"() {
    expect:
    api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', SetterOnlyTitle).titleValue() == "T"
    api.patches().readPatch('{"data":{"type":"items","id":"1"}}', SetterOnlyTitle).titleValue() == null
  }

  def "a setter-only ordinary attribute rejects explicit null"() {
    when:
    api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"title":null}}}', SetterOnlyTitle)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE
    failure.propertyPath() == "/attributes/title"
  }

  @Unroll
  def "a setter-only presence attribute binds #state"() {
    when:
    def dto = api.patches().readPatch(body, SetterOnlyPresence)

    then:
    dto.titleValue() == expected

    where:
    state          | body                                                           | expected
    "a value"      | '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}' | PatchPresence.present("T")
    "explicit null"| '{"data":{"type":"items","id":"1","attributes":{"title":null}}}' | PatchPresence.present(null)
    "omission"     | '{"data":{"type":"items","id":"1"}}'                            | PatchPresence.omitted()
  }

  def "a setter-only presence relationship binds linkage, null linkage and omission"() {
    expect:
    api.patches().readPatch('{"data":{"type":"items","id":"1","relationships":{"author":{"data":{"type":"people","id":"p1"}}}}}', SetterOnlyPresence).authorValue() == PatchPresence.present(ResourceIdentifier.of("people", "p1"))
    api.patches().readPatch('{"data":{"type":"items","id":"1","relationships":{"author":{"data":null}}}}', SetterOnlyPresence).authorValue() == PatchPresence.present(null)
    api.patches().readPatch('{"data":{"type":"items","id":"1"}}', SetterOnlyPresence).authorValue() == PatchPresence.omitted()
  }

  def "a Jackson write-only presence attribute binds without being written back out"() {
    given:
    def dto = api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"secret":"S","label":"L"}}}', WriteOnlySecret)

    expect:
    dto.secret == PatchPresence.present("S")
    dto.label == PatchPresence.present("L")

    when:
    def document = new JsonSlurper().parseText(
        api.resources().writeOne(new WriteOnlySecret().seed("1", PatchPresence.present("S"), PatchPresence.present("L"))))

    then:
    document.data.attributes.keySet() == ["label"] as Set
    document.data.attributes.label.value == "L"
  }

  def "a Jackson write-only plain attribute binds without being written back out"() {
    given:
    def dto = api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"secret":"S","label":"L"}}}', WriteOnlyPlainSecret)

    expect:
    dto.secret == "S"
    dto.label == "L"
    api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"label":"L"}}}', WriteOnlyPlainSecret).secret == null

    when:
    def document = new JsonSlurper().parseText(
        api.resources().writeOne(new WriteOnlyPlainSecret().seed("1", "S", "L")))

    then:
    document.data.attributes.keySet() == ["label"] as Set
    document.data.attributes.label == "L"
  }

  @Unroll
  def "creator-only members bind #state"() {
    when:
    def dto = api.patches().readPatch(body, CreatorOnly)

    then:
    dto.idValue() == "1"
    dto.titleValue() == expectedTitle
    dto.labelValue() == expectedLabel

    where:
    state          | body                                                                      | expectedTitle            | expectedLabel
    "supplied"     | '{"data":{"type":"items","id":"1","attributes":{"title":"T","label":"L"}}}' | PatchPresence.present("T") | "L"
    "explicit null"| '{"data":{"type":"items","id":"1","attributes":{"title":null,"label":"L"}}}' | PatchPresence.present(null) | "L"
    "omission"     | '{"data":{"type":"items","id":"1"}}'                                       | PatchPresence.omitted()  | null
    "plain omitted"| '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}'     | PatchPresence.present("T") | null
  }

  @Unroll
  def "nested setter-only members bind #state"() {
    when:
    def dto = api.patches().readPatch(body, NestedSetterOnly)

    then:
    dto.address().isOmitted() == addressOmitted
    if (!addressOmitted) {
      def address = dto.address().value()
      assert address.streetValue() == expectedStreet
      assert address.labelValue() == expectedLabel
    }

    where:
    state             | body                                                                               | addressOmitted | expectedStreet           | expectedLabel
    "supplied values" | '{"data":{"type":"items","id":"1","attributes":{"address":{"street":"S","label":"L"}}}}' | false | PatchPresence.present("S") | "L"
    "explicit null"   | '{"data":{"type":"items","id":"1","attributes":{"address":{"street":null}}}}'         | false | PatchPresence.present(null) | null
    "empty object"    | '{"data":{"type":"items","id":"1","attributes":{"address":{}}}}'                    | false | PatchPresence.omitted()  | null
    "omitted address" | '{"data":{"type":"items","id":"1"}}'                                              | true  | null                     | null
  }

  def "the typed PATCH description lists input-only attributes"() {
    when:
    def description = api.describe(WriteOnlySecret, ResourceDescription.Use.TYPED_PATCH).orElseThrow()

    then:
    description.attributes()*.name() as Set == ["label", "secret"] as Set
    description.attributes().every {
      it == new ResourceDescription.Attribute(it.name(), it.logicalName(), String, TRACKED, ResourceDescription.ExplicitNull.ACCEPTED)
    }
    api.describe(CreatorOnly, ResourceDescription.Use.TYPED_PATCH).orElseThrow().identifier() ==
        new ResourceDescription.Identifier("id", String)
  }

  def "input-only attributes keep exact source attribution"() {
    given:
    def bound = api.patches().readPatchWithSources('{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', SetterOnlyPresence)

    expect:
    bound.source(["id"]).presence() == Presence.PRESENT_VALUE
    bound.source(["title"]).presence() == Presence.PRESENT_VALUE
    bound.source(["title"]).location().pointer() == "/data/attributes/title"
    bound.source(["author"]).presence() == Presence.OMITTED
  }

  def "readable members still undergo presence verification beside setter-only members"() {
    when:
    def dto = api.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"visible":"V","title":"T"}}}',
        ReadableVerificationWithSetterOnly)

    then:
    dto.idValue() == "1"
    dto.getVisible() == new ReadablePresence(true, "V")
    dto.titleValue() == PatchPresence.present("T")

    when:
    api.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}',
        ReadableVerificationWithSetterOnly)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    failure.propertyPath() == "/attributes/visible"
  }

  @Unroll
  def "a presence wrapper on a local-id role is rejected via #operation"() {
    when:
    if (operation == "binding") {
      api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', LocalIdPresence)
    } else if (operation == "sources") {
      api.patches().readPatchWithSources('{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', LocalIdPresence)
    } else {
      api.describe(LocalIdPresence, ResourceDescription.Use.TYPED_PATCH)
    }

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    failure.propertyPath() == "/lid"

    where:
    operation << [
      "binding",
      "sources",
      "describe"
    ]
  }

  @Unroll
  def "a read-only #type.simpleName declaration is valid but absent from the typed PATCH description"() {
    expect:
    api.describe(type, ResourceDescription.Use.TYPED_PATCH).orElseThrow().attributes().isEmpty()

    where:
    type << [
      ReadOnlyLabel,
      ReadOnlyTitle,
      GetterOnlyApplicationPresence
    ]
  }

  def "a property-level deserialization refinement on an ordinary attribute is rejected"() {
    when:
    api.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"profile":{"name":"N","email":"E"}}}}',
        RefinedAttribute)

    then:
    def bindFailure = thrown(JsonApiMappingException)
    bindFailure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    bindFailure.propertyPath() == "/attributes/profile"

    when:
    api.describe(RefinedAttribute, ResourceDescription.Use.TYPED_PATCH)

    then:
    def describeFailure = thrown(JsonApiMappingException)
    describeFailure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    describeFailure.propertyPath() == "/attributes/profile"
  }

  def "a setter-only identifier excluded by the active view is rejected"() {
    given:
    def mapper = JsonMapper.builder().defaultDeserializationView(IncludedView).build()
    def viewApi = JsonApiJackson3.jsonApi(mapper)

    when:
    viewApi.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', ViewExcludedIdentifier)

    then:
    def bindFailure = thrown(JsonApiMappingException)
    bindFailure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION
    bindFailure.propertyPath() == "/id"

    when:
    viewApi.describe(ViewExcludedIdentifier, ResourceDescription.Use.TYPED_PATCH)

    then:
    def describeFailure = thrown(JsonApiMappingException)
    describeFailure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION
    describeFailure.propertyPath() == "/id"
  }

  def "a setter-only identifier remains supported when visible"() {
    when:
    def dto = api.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', ViewExcludedIdentifier)

    then:
    dto.idValue() == "1"
    dto.titleValue() == PatchPresence.present("T")
  }

  def "a view-excluded setter-only presence is a declaration error for #body"() {
    given:
    def mapper = JsonMapper.builder().defaultDeserializationView(IncludedView).build()
    def viewApi = JsonApiJackson3.jsonApi(mapper)

    when:
    viewApi.patches().readPatch(body, ViewExcludedSetterOnlyPresence)

    then:
    def bindFailure = thrown(JsonApiMappingException)
    bindFailure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION
    bindFailure.propertyPath() == "/attributes/title"

    when:
    viewApi.describe(ViewExcludedSetterOnlyPresence, ResourceDescription.Use.TYPED_PATCH)

    then:
    def describeFailure = thrown(JsonApiMappingException)
    describeFailure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PATCH_DECLARATION
    describeFailure.propertyPath() == "/attributes/title"

    where:
    body << [
      '{"data":{"type":"items","id":"1"}}',
      '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}'
    ]
  }

  def "a getter-only wildcard relationship is rejected even when omitted"() {
    when:
    api.patches().readPatch('{"data":{"type":"items","id":"1"}}', GetterOnlyWildcardRelationship)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNRESOLVED_GENERIC_TYPE
    failure.propertyPath() == "/relationships/author/data"

    when:
    api.describe(GetterOnlyWildcardRelationship, ResourceDescription.Use.TYPED_PATCH)

    then:
    def describeFailure = thrown(JsonApiMappingException)
    describeFailure.diagnostic() == MappingDiagnostic.UNRESOLVED_GENERIC_TYPE
    describeFailure.propertyPath() == "/relationships/author/data"
  }

  def "a supplied nested presence excluded by the active view is rejected"() {
    given:
    def viewApi = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .defaultDeserializationView(IncludedView)
        .disable(DeserializationFeature.FAIL_ON_UNEXPECTED_VIEW_PROPERTIES)
        .build())

    when:
    viewApi.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"address":{"street":"S"}}}}',
        ViewExcludedNestedPresence)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY
    failure.propertyPath() == "/attributes/address/street"

    when:
    def dto = viewApi.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"address":{"city":"C"}}}}',
        ViewExcludedNestedPresence)

    then:
    dto.addressValue().value().city == PatchPresence.present("C")
    dto.addressValue().value().street == PatchPresence.omitted()
  }

  def "strict view handling still rejects an omitted nested presence outside the view"() {
    given:
    def viewApi = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .defaultDeserializationView(IncludedView)
        .enable(DeserializationFeature.FAIL_ON_UNEXPECTED_VIEW_PROPERTIES)
        .build())

    when:
    viewApi.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"address":{"city":"C"}}}}',
        ReadableViewPresenceAddress)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE
    failure.propertyPath() == "/attributes/address"
  }

  def "an omitted ordinary nested member outside the view must not retain a default"() {
    given:
    def viewApi = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .defaultDeserializationView(IncludedView)
        .disable(DeserializationFeature.FAIL_ON_UNEXPECTED_VIEW_PROPERTIES)
        .build())

    when:
    viewApi.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"address":{"city":"C"}}}}',
        ReadableViewAddress)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    failure.propertyPath() == "/attributes/address/label"
  }

  def "a whole-DTO custom deserializer keeps typed PATCH binding and description"() {
    when:
    def dto = api.patches().readPatch(
        '{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', WholeDeserializedPatch)

    then:
    dto.id() == "1"
    dto.title() == PatchPresence.present("custom:T")

    when:
    def omitted =
        api.patches().readPatch('{"data":{"type":"items","id":"1"}}', WholeDeserializedPatch)

    then:
    omitted.title() == PatchPresence.omitted()

    when:
    def description = api.describe(WholeDeserializedPatch, ResourceDescription.Use.TYPED_PATCH).orElseThrow()

    then:
    description.identifier() == new ResourceDescription.Identifier("id", String)
    description.attributes()*.name() == ["title"]
  }

  def "a supplied read-only PATCH member fails at #path for #member"() {
    given:
    def body = '{"data":{"type":"items","id":"1",' + member + '}}'

    when:
    api.patches().readPatch(body, type)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY
    failure.resourceClass() == type
    failure.location().pointer() == path

    when:
    api.patches().readPatchWithSources(body, type)

    then:
    def sourceFailure = thrown(JsonApiMappingException)
    sourceFailure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY
    sourceFailure.location().pointer() == path

    where:
    type           | path                         | member
    ReadOnlyAuthor | "/relationships/author/data" | '"relationships":{"author":{"data":null}}'
    ReadOnlyAuthor | "/relationships/author/data" | '"relationships":{"author":{"data":{"type":"people","id":"00000000-0000-0000-0000-000000000001"}}}'
    ReadOnlyMeta   | "/meta"                      | '"meta":{"source":"cms"}'
    ReadOnlyMeta   | "/meta"                      | '"meta":{}'
    ReadOnlyMeta   | "/relationships/author/meta" | '"relationships":{"author":{"data":null,"meta":{}}}'
    ReadOnlyMeta   | "/relationships/author/meta" | '"relationships":{"author":{"data":{"type":"people","id":"p1"},"meta":{"source":"cms"}}}'
  }

  def "omitted read-only members leave writable linkage and its source intact with strict ignored properties #strict"() {
    given:
    def patches = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .configure(DeserializationFeature.FAIL_ON_IGNORED_PROPERTIES, strict)
        .build()).patches()

    when:
    def dto = patches.readPatch('{"data":{"type":"items","id":"1","relationships":{"editor":{"data":null}}}}', ReadOnlyAuthor)
    def bound = patches.readPatchWithSources('{"data":{"type":"items","id":"1","relationships":{"author":{"data":null}}}}', ReadOnlyMeta)

    then:
    dto.writtenBy == PatchPresence.omitted()
    dto.editor == PatchPresence.present(null)
    bound.resource().details == PatchPresence.omitted()
    bound.resource().authorDetails == PatchPresence.omitted()
    bound.resource().writtenBy == PatchPresence.present(null)
    bound.source(["writtenBy"]).presence() == Presence.PRESENT_NULL
    bound.source(["writtenBy"]).location().pointer() == "/data/relationships/author/data"

    where:
    strict << [false, true]
  }

  def "a read-only application wrapper must preserve omission after construction"() {
    expect:
    api.patches().readPatch('{"data":{"type":"items","id":"1"}}', DerivedAuthor).author == new ReadablePresence(false, null)

    when:
    api.patches().readPatch('{"data":{"type":"items","id":"1","attributes":{"title":"T"}}}', DerivedAuthor)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    failure.propertyPath() == "/relationships/author/data"
  }

  def "relationship metadata without data stays outside typed PATCH binding"() {
    given:
    def document = api.documents().read(
        '{"data":{"type":"items","id":"1","relationships":{"author":{"meta":{"source":"cms"}}}}}',
        DocumentReadContext.resourceDefaults())

    when:
    def bound = api.patches().bindPatchWithSources(document, ReadOnlyMeta)

    then:
    bound.resource().writtenBy == PatchPresence.omitted()
    bound.resource().authorDetails == PatchPresence.omitted()
    bound.source(["writtenBy"]).presence() == Presence.OMITTED
    bound.source(["authorDetails"]).presence() == Presence.UNRESOLVED
  }

  def "the typed PATCH description lists only bindable linkage"() {
    expect:
    api.describe(ReadOnlyAuthor, ResourceDescription.Use.TYPED_PATCH).orElseThrow().relationships()*.name() == ["editor"]
  }

  @Unroll
  def "a supplied read-only #shape attribute (#payload) is rejected via #operation"() {
    given:
    def body = '{"data":{"type":"items","id":"1","attributes":{"' + name + '":' + payload + '}}}'

    when:
    if (operation == "sources") {
      api.patches().readPatchWithSources(body, type)
    } else {
      api.patches().readPatch(body, type)
    }

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.NON_DESERIALIZABLE_PROPERTY
    failure.propertyPath() == path

    where:
    shape     | name    | payload | type          | path                | operation
    "plain"   | "label" | '"x"'   | ReadOnlyLabel | "/attributes/label" | "binding"
    "plain"   | "label" | "null"  | ReadOnlyLabel | "/attributes/label" | "binding"
    "wrapped" | "title" | '"x"'   | ReadOnlyTitle | "/attributes/title" | "binding"
    "wrapped" | "title" | "null"  | ReadOnlyTitle | "/attributes/title" | "binding"
    "plain"   | "label" | '"x"'   | ReadOnlyLabel | "/attributes/label" | "sources"
    "wrapped" | "title" | '"x"'   | ReadOnlyTitle | "/attributes/title" | "sources"
    "plain"   | "label" | "null"  | ReadOnlyLabel | "/attributes/label" | "sources"
    "wrapped" | "title" | "null"  | ReadOnlyTitle | "/attributes/title" | "sources"
  }

  @Unroll
  def "omitting a read-only attribute stays valid with strict ignored properties #strict"() {
    given:
    def configuredApi = JsonApiJackson3.jsonApi(JsonMapper.builder()
        .configure(DeserializationFeature.FAIL_ON_IGNORED_PROPERTIES, strict)
        .build())

    when:
    def plain = configuredApi.patches().readPatch('{"data":{"type":"items","id":"1"}}', ReadOnlyLabel)
    def wrapped = configuredApi.patches().readPatchWithSources('{"data":{"type":"items","id":"1"}}', ReadOnlyTitle)

    then:
    plain.id == "1"
    plain.label == "derived"
    wrapped.resource().id == "1"
    wrapped.resource().title == PatchPresence.omitted()

    where:
    strict << [false, true]
  }
}
