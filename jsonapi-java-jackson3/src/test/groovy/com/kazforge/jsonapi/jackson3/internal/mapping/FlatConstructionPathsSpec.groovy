package com.kazforge.jsonapi.jackson3.internal.mapping

import static com.kazforge.jsonapi.jackson3.internal.mapping.MappingFakeReadResourceBackend.property
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.ATTRIBUTE
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.ID
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.LOCAL_ID
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RELATIONSHIP
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RELATIONSHIP_META
import static com.kazforge.jsonapi.jackson3.internal.mapping.PropertyRole.RESOURCE_META

import com.kazforge.jsonapi.core.model.ResourceObject
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

class FlatConstructionPathsSpec extends Specification {

  private final FlatConstructionPaths paths = new FlatConstructionPaths(JsonMapper.builder().build())

  def "translates the failing external name using the current resource's identity roles"() {
    given:
    def backend = new MappingFakeReadResourceBackend()
    backend.define('articles',
        property(ID, 'identifier', 'blog_id', 'id'),
        property(LOCAL_ID, 'localKey', 'wire_lid', 'lid'),
        property(ATTRIBUTE, 'title', 'a/b~c', 'a/b~c'),
        property(ATTRIBUTE, 'hidden', 'hidden', 'hidden', false),
        property(RELATIONSHIP, 'author', 'r/s', 'r/s'),
        property(RESOURCE_META, 'meta', 'meta', 'meta'),
        property(RELATIONSHIP_META, 'authorMeta', 'authorMeta', 'r/s'))
    def mapping = backend.definitionOrFail('articles')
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
}
