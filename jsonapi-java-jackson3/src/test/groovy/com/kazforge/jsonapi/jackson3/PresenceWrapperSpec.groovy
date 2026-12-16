package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Bounded
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Conflicting
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Delegating
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Fixed
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Generic
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Inherited
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Lossy
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.MixedClasses
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Mutable
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Specialized
import com.kazforge.jsonapi.jackson3.PresenceClassFixtures.Unmatched
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Address
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Ambiguous
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Boxed
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Converted
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Defaulting
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Defaults
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Details
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Extra
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Field
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Hidden
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Info
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Item
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Label
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Lookalike
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Missing
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Mixed
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Nested
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Node
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.NotARecord
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Ordinary
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Parent
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Property
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Recursive
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Replacements
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Restricted
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Reversed
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Roles
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.Wildcard
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.WrappedId
import com.kazforge.jsonapi.jackson3.PresenceRecordFixtures.WrongType
import com.kazforge.jsonapi.mapping.BindingSource.Presence
import com.kazforge.jsonapi.patch.PatchPresence
import spock.lang.Specification
import tools.jackson.core.JsonParser
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.module.SimpleModule

class PresenceWrapperSpec extends Specification {
  private final mapper = JsonMapper.builder().build()
  private final patches = JsonApiJackson3.jsonApi(mapper).patches()

  private static String update(String attributes) {
    """{"data":{"type":"items","id":"42","attributes":{${attributes}}}}"""
  }

  def "custom wrappers distinguish all three states for a resolved generic DTO"() {
    given:
    def type = new TypeReference<Item<List<Integer>>>() {}.type

    expect:
    patches.readPatch(update(''), type).note() == new Field(false, null)
    patches.readPatch(update('"note":null'), type).note() == new Field(true, null)
    patches.readPatch(update('"note":["0","1"]'), type).note() == new Field(true, [0, 1])
  }

  def "property constructors and generic static factories preserve all three states"() {
    given:
    def type = new TypeReference<Generic<List<Integer>>>() {}.type

    when:
    def result = patches.readPatchWithSources(update(attrs), type)
    def dto = result.resource()

    then:
    dto.left().included() == supplied
    dto.left().read() == value
    dto.right().changed == supplied
    dto.right().payload == value
    result.source(["right"]).presence() == source

    where:
    attrs | supplied | value | source
    '' | false | null | Presence.OMITTED
    '"left":null,"right":null' | true | null | Presence.PRESENT_NULL
    '"left":["0"],"right":["0"]' | true | [0] | Presence.PRESENT_VALUE
  }

  def "an inherited value getter follows the wrapper type parameter"() {
    given:
    def type = new TypeReference<Property<Inherited<List<Integer>>>>() {}.type

    expect:
    !patches.readPatch(update(''), type).slot().set
    def cleared = patches.readPatch(update('"slot":null'), type).slot()
    cleared.set
    cleared.getPayload() == null
    patches.readPatch(update('"slot":["0"]'), type).slot().getPayload() == [0]
  }

  def "a factory type variable can have the same recursive bound under a different name"() {
    given:
    def type = new TypeReference<Property<Bounded<Integer>>>() {}.type

    expect:
    patches.readPatch(update('"slot":"0"'), type).slot().payload == 0
  }

  def "classes mix with ordinary, record and built-in members through the configured mapper"() {
    given:
    def reader = new LabelReader()
    def api = JsonApiJackson3.jsonApi(JsonMapper.builder().addModule(new SimpleModule().addDeserializer(Label, reader)).build())

    when:
    def result = api.patches().readPatchWithSources(update(
            '"details":{"numbers":["2"],"label":null,"enabled":false},"title":"X","count":0'), MixedClasses)
    def details = result.resource().details().read()

    then:
    details.numbers().payload == [2]
    details.enabled() == false
    details.note() == new Field(false, null)
    details.label() == PatchPresence.present(null)
    result.resource().title().payload == new Label("X!")
    result.resource().count() == 0
    reader.calls == 1
    result.source(["details", "numbers", "0"]).location().pointer() == "/data/attributes/details/numbers/0"
    result.source(["details", "note"]).presence() == Presence.OMITTED
  }

  def "rejects classes without a matching generic property creator or faithful accessors"() {
    when:
    patches.readPatch(update(attrs), type)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    ex.propertyPath() == "/attributes/slot"

    where:
    type | attrs
    new TypeReference<Property<Conflicting<String>>>() {}.type | ''
    new TypeReference<Property<Fixed<String>>>() {}.type | ''
    new TypeReference<Property<Specialized<String>>>() {}.type | ''
    new TypeReference<Property<Unmatched<String>>>() {}.type | ''
    new TypeReference<Property<Delegating<String>>>() {}.type | ''
    new TypeReference<Property<Mutable<String>>>() {}.type | ''
    new TypeReference<Property<Lossy<String>>>() {}.type | '"slot":null'
  }

  def "mixed wrappers recurse and expose wire sources without wrapper components"() {
    when:
    def result = patches.readPatchWithSources(update('''
      "enabled":false, "details":{"note":null},
      "parent":{"details":{"zone-id":0,"label":null,"note":"x"}}
    '''), Mixed)

    then:
    result.resource() == new Mixed("42", false,
        PatchPresence.present(new Parent(new Field(true, new Details(0, new Reversed("x", true), PatchPresence.present(null))))),
        new Field(true, new Details(null, new Reversed(null, true), PatchPresence.omitted())))
    result.source(["details", "note"]).presence() == Presence.PRESENT_NULL
    result.source(["details", "note"]).location().pointer() == "/data/attributes/details/note"
    result.source(["details", "zone"]).presence() == Presence.OMITTED
    result.source(["parent", "details", "zone"]).location().pointer() == "/data/attributes/parent/details/zone-id"
    result.source(["details", "content"]).presence() == Presence.UNRESOLVED
  }

  def "an unmarked record with conventional names stays an ordinary replacement"() {
    expect:
    patches.readPatch(update(''), Lookalike).note() == null
    patches.readPatch(update('"note":{"present":true,"value":"x"}'), Lookalike).note() == new Ordinary(true,"x")
  }

  def "self-referential records terminate at omitted and null edges"() {
    expect:
    patches.readPatch(update(''), Recursive).node() == new Field(false, null)
    patches.readPatch(update('"node":{"next":{"message":null}}'), Recursive).node().content().next() ==
        new Field(true, new Node(new Field(false, null), new Field(true, null)))
  }

  def "objects and containers stay replacements"() {
    when:
    def dto = patches.readPatch(update('''
      "addresses":[{"city":null}], "numbers":[0,0], "array":[],
      "map":{"home":{"city":"Bonn"}}, "address":{"city":null}
    '''), Replacements)

    then:
    dto.addresses() == new Field(true, [new Address(null)])
    dto.numbers() == new Field(true, [0] as Set)
    dto.array().content().length == 0
    dto.map() == new Field(true, [home: new Address("Bonn")])
    dto.address() == new Field(true, new Address(null))
  }

  def "relationship linkage and recursive meta use the same wrapper and sources"() {
    when:
    def bound = patches.readPatchWithSources('''{"data":{"type":"items","id":"42",
      "relationships":{"owner":{"data":null,"meta":{"source":"local"}}},
      "meta":{"source":null}}}''', Roles)

    then:
    bound.resource() == new Roles("42", new Field(true,null), new Field(true, new Info(new Field(true,null))),
        new Reversed(new Info(new Field(true,"local")),true))
    bound.source(["owner"]).presence() == Presence.PRESENT_NULL
    bound.source(["ownerMeta", "source"]).location().pointer() == "/data/relationships/owner/meta/source"
    bound.source(["meta", "source"]).location().pointer() == "/data/meta/source"
  }

  def "custom to-one linkage binds the identifier and preserves the data location"() {
    when:
    def bound = patches.readPatchWithSources('''{"data":{"type":"items","id":"42",
      "relationships":{"owner":{"data":{"type":"people","id":"7"}}}}}''', Roles)

    then:
    bound.resource().owner().content().id() == "7"
    bound.resource().ownerMeta() == new Reversed(null,false)
    bound.source(["owner"]).location().pointer() == "/data/relationships/owner/data"
  }

  def "configured deserializer converts the payload once and caller mapper stays ordinary"() {
    given:
    def reader = new LabelReader()
    def base = JsonMapper.builder().addModule(new SimpleModule().addDeserializer(Label, reader)).build()

    when:
    def bound = JsonApiJackson3.jsonApi(base).patches().readPatchWithSources(update('"label":"x"'), Converted)

    then:
    bound.resource().label() == new Field(true,new Label("x!"))
    reader.calls == 1
    base.readValue('{"supplied":true,"content":"ok"}', Field) == new Field(true,"ok")
  }

  def "configured null providers determine the payload while sources describe the wire"() {
    given:
    def reader = new LabelReader()
    def base = JsonMapper.builder().addModule(new SimpleModule().addDeserializer(Label, reader)).build()

    when:
    def api = JsonApiJackson3.jsonApi(base)
    def omitted = api.patches().readPatch(update(''), Converted)
    def bound = api.patches().readPatchWithSources(update('"label":null'), Converted)

    then:
    omitted.label() == new Field(false, null)
    bound.resource().label() == new Field(true, new Label("null sentinel"))
    bound.source(["label"]).presence() == Presence.PRESENT_NULL
    reader.calls == 1
  }

  def "invalid and ambiguous wrappers fail even when absent"() {
    given:
    def slot = mapper.getTypeFactory().constructParametricType(Property, mapper.constructType(type))

    when:
    patches.readPatch(update(''), slot)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    ex.propertyPath() == "/attributes/slot"

    where:
    type << [
      Field,
      new TypeReference<Field<List>>() {}.type,
      new TypeReference<NotARecord<String>>() {}.type,
      new TypeReference<Extra<String>>() {}.type,
      new TypeReference<Ambiguous<String>>() {}.type,
      new TypeReference<WrongType<String>>() {}.type,
      new TypeReference<Boxed<String>>() {}.type,
      new TypeReference<Missing<String>>() {}.type,
      new TypeReference<Defaulting<String>>() {}.type,
      new TypeReference<Field<PatchPresence<String>>>() {}.type
    ]
  }

  def "invalid declarations, constructor defaults and input failures retain exact paths"() {
    when:
    patches.readPatch(update(attrs), type)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == diagnostic
    ex.propertyPath() == path

    where:
    type      | attrs                                      | diagnostic                                   | path
    Hidden    | '"entries":[{"source":{"present":true}}]'   | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/entries'
    Hidden    | '"labels":{"x":{"present":true}}'           | MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE | '/attributes/labels'
    Nested    | '"parent":{}'                              | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/parent/bad-name'
    Item      | ''                                         | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/note'
    Wildcard  | ''                                         | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/slot'
    Restricted | '"note":null' | MappingDiagnostic.MISSING_CREATOR_INPUT | '/attributes/note'
    WrappedId | ''                                         | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/id'
    Defaults  | ''                                         | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/parent'
    Defaults  | '"parent":{}'                              | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/parent/note'
    Defaults  | '"parent":{"note":null}'                   | MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE | '/attributes/parent/note'
    Mixed     | '"details":{"extra":1}'                    | MappingDiagnostic.UNKNOWN_PATCH_MEMBER        | '/attributes/details/extra'
    Mixed     | '"details":{"zone-id":null}'               | MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE | '/attributes/details/zone-id'
    Mixed     | '"parent":{"details":{"zone-id":"bad"}}'   | MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE | '/attributes/parent/details/zone-id'
  }

  private static class LabelReader extends ValueDeserializer<Label> {
    int calls

    @Override
    Label getNullValue(DeserializationContext context) {
      calls++
      new Label("null sentinel")
    }

    @Override
    Label deserialize(JsonParser parser, DeserializationContext context) {
      calls++
      new Label(parser.getValueAsString() + "!")
    }
  }
}
