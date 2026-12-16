package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Address
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Bridge
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Details
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Hidden
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Initialized
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Mixed
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Plain
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Primitive
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Roles
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Synthesized
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Unsupported
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.Wrapped
import com.kazforge.jsonapi.jackson3.OrdinaryPatchFixtures.WrapperOnly
import com.kazforge.jsonapi.mapping.BindingSource.Presence
import com.kazforge.jsonapi.patch.PatchPresence
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

class OrdinaryPatchSpec extends Specification {
  private final patches = JsonApiJackson3.jsonApi(JsonMapper.builder().build()).patches()

  private static String update(String attributes) {
    """{"data":{"type":"items","id":"42","attributes":{${attributes}}}}"""
  }

  def "ordinary omission differs from false and zero"() {
    expect:
    patches.readPatch(update(''), Plain) == new Plain("42", null, null)
    patches.readPatch(update('"checked":false,"count":0'), Plain) == new Plain("42", false, 0)
  }

  def "mixed members recurse through wrapped objects and retain original sources"() {
    when:
    def bound = patches.readPatchWithSources(update('''
      "checked":false, "label":null, "details":{},
      "bridge":{"details":{"zone-id":0,"note":null,"address":{"city":null}}},
      "addresses":[{"city":"Bonn"}]
    '''), Mixed)
    def dto = bound.resource()

    then:
    dto.checked() == false
    dto.label() == PatchPresence.present(null)
    dto.details() == new Details(null, PatchPresence.omitted(), null)
    dto.bridge() == PatchPresence.present(new Bridge(
            PatchPresence.present(new Details(0, PatchPresence.present(null), new Address(null, null))),
            PatchPresence.omitted()))
    dto.addresses() == [new Address("Bonn", null)]
    bound.source(["details", "zone"]).presence() == Presence.OMITTED
    bound.source(["bridge", "details", "note"]).presence() == Presence.PRESENT_NULL
    bound.source(["bridge", "details", "zone"]).location().pointer() == "/data/attributes/bridge/details/zone-id"
  }

  def "an omitted nested wrapper cannot introduce an ordinary update"() {
    when:
    patches.readPatch(update(attrs), Synthesized)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    ex.propertyPath() == path

    where:
    attrs         | path
    ''            | '/attributes/parent'
    '"parent":{}' | '/attributes/parent/details'
  }

  def "recursive wrapper-only trees and replacements need no accessor reads"() {
    expect:
    patches.readPatch(update(attrs), WrapperOnly).reads() == 0

    where:
    attrs << [
      '',
      '"tree":null',
      '"tree":{"next":{},"address":{"street":null}}'
    ]
  }

  def "a supplied nested wrapper preserves explicit null and values"() {
    expect:
    patches.readPatch(update('"parent":{"details":null}'), Synthesized).parent().value().details() ==
        PatchPresence.present(null)
    patches.readPatch(update('"parent":{"details":{"zone-id":0}}'), Synthesized).parent().value().details() ==
        PatchPresence.present(new Details(0, PatchPresence.omitted(), null))
  }

  def "ordinary objects stay whole replacements inside wrappers"() {
    expect:
    patches.readPatch(update('"address":{"street":null}'), Wrapped) ==
        new Wrapped("42", PatchPresence.present(new Address(null, null)), PatchPresence.omitted())
    patches.readPatch(update('"address":null'), Wrapped) ==
        new Wrapped("42", PatchPresence.present(null), PatchPresence.omitted())
  }

  def "ordinary attribute support keeps relationship and meta rules separate"() {
    when:
    def dto = patches.readPatch('''
      {"data":{"type":"items","id":"42","attributes":{"checked":false},
               "relationships":{"owner":{"data":null}}}}
    ''', Roles)

    then:
    dto == new Roles("42", false, PatchPresence.present(null), PatchPresence.omitted())

    when:
    patches.readPatch('{"data":{"type":"items","id":"42","meta":{"zone-id":0}}}', Roles)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    ex.propertyPath() == "/meta"
  }

  def "unknown members in a mixed shape remain strict"() {
    when:
    patches.readPatch(update('"details":{"other":null}'), Mixed)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.UNKNOWN_PATCH_MEMBER
    ex.propertyPath() == "/attributes/details/other"
  }

  def "rejects an ordinary value lost at #path for #attrs"() {
    when:
    patches.readPatch(update(attrs), type)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.UNSUPPORTED_ATTRIBUTE_VALUE
    ex.propertyPath() == "/attributes/" + path

    where:
    type    | attrs                                         | path
    Plain   | '"checked":null'                              | 'checked'
    Plain   | '"count":""'                                  | 'count'
    Mixed   | '"details":null'                              | 'details'
    Mixed   | '"details":{"zone-id":null}'                  | 'details/zone-id'
    Mixed   | '"ordinary":{"details":{"zone-id":""}}'       | 'ordinary/details/zone-id'
    Wrapped | '"bridge":{"details":{"zone-id":""}}'         | 'bridge/details/zone-id'
    Wrapped | '"bridge":{"details":{"zone-id":null}}'       | 'bridge/details/zone-id'
  }

  def "rejects an unsafe declaration at #path for #attrs"() {
    when:
    patches.readPatchWithSources(update(attrs), type)

    then:
    def ex = thrown(JsonApiMappingException)
    ex.diagnostic() == MappingDiagnostic.INVALID_PATCH_PROPERTY_TYPE
    ex.propertyPath() == "/attributes/" + path

    where:
    type        | attrs                                               | path
    Primitive   | ''                                                  | 'checked'
    Primitive   | '"checked":false'                                   | 'checked'
    Unsupported | '"child":{}'                                        | 'child/count'
    Initialized | ''                                                  | 'title'
    Mixed       | '"ordinary":{"defaults":{}}'                        | 'ordinary/defaults/count'
    Wrapped     | '"bridge":{"defaults":{}}'                          | 'bridge/defaults/count'
    Mixed       | '"optional":{}'                                     | 'optional/count'
    Hidden      | '"value":{"child":{"zone-id":0}}'                    | 'value'
    Hidden      | '"value":{"child":{"note":{"present":true}}}'        | 'value'
    Hidden      | '"wrapped":{"child":{"note":{"present":true}}}'      | 'wrapped'
    Hidden      | '"values":[{}]'                                      | 'values'
  }
}
