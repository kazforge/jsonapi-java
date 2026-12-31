package com.kazforge.jsonapi.jackson3.internal.mapping

import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.ATTRIBUTE
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.ID
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.LOCAL_ID
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RELATIONSHIP
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RELATIONSHIP_META
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RESOURCE_META

import com.kazforge.jsonapi.core.model.ResourceObject
import com.kazforge.jsonapi.fixtures.domainread.FlatArticle
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

class FlatConstructionPathsSpec extends Specification {

  private final JsonMapper mapper = JsonMapper.builder().build()

  private final ReadMappingProperty attribute = new MappingDefinitionCache(mapper).resolveRead(mapper.constructType(FlatArticle)).attributes().first()

  def "translates the failing external name using the current resource's identity roles"() {
    given:
    def paths = new FlatConstructionPaths(mapper)
    // Synthetic names exercise pointer escaping even for characters forbidden in declarations.
    def mapping = new ReadResourceMapping('articles',
        property(ID, 'identifier', 'blog_id', 'id'),
        property(LOCAL_ID, 'localKey', 'wire_lid', 'lid'),
        [
          property(ATTRIBUTE, 'title', 'a/b~c', 'a/b~c'),
          property(ATTRIBUTE, 'hidden', 'hidden', 'hidden', false)
        ],
        [
          property(RELATIONSHIP, 'author', 'r/s', 'r/s')
        ],
        property(RESOURCE_META, 'meta', 'meta', 'meta'),
        [
          property(RELATIONSHIP_META, 'authorMeta', 'authorMeta', 'r/s')
        ], Set.of(), Set.of(), true)
    def byId = new ResourceObject('articles', '1', null, null, null, null, null, Map.of())
    def byLid = new ResourceObject('articles', null, 'local', null, null, null, null, Map.of())

    expect:
    paths.translateConstructionPath(['blog_id'], mapping, byId).pointer() == '/id'
    paths.translateConstructionPath(['wire_lid'], mapping, byId) == null
    paths.translateConstructionPath(['blog_id'], mapping, byLid) == null
    paths.translateConstructionPath(['wire_lid'], mapping, byLid).pointer() == '/lid'
    paths.translateConstructionPath(['a/b~c'], mapping, byId).pointer() == '/attributes/a~1b~0c'
    paths.translateConstructionPath(['r/s'], mapping, byId).pointer() == '/relationships/r~1s/data'
    paths.translateConstructionPath(['meta'], mapping, byId).pointer() == '/meta'
    paths.translateConstructionPath(['authorMeta'], mapping, byId).pointer() == '/relationships/r~1s/meta'
    paths.translateConstructionPath(['hidden'], mapping, byId) == null
    paths.translateConstructionPath(['unknown'], mapping, byId) == null
  }

  private ReadMappingProperty property(PropertyRole role, String logical, String external, String wire, boolean bindable = true) {
    new ReadMappingProperty(attribute.definition(), null, bindable ? attribute.effectiveProperty() : null,
        new SemanticProperty(role, logical, external, wire))
  }
}
