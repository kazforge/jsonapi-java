package com.kazforge.jsonapi.jackson3

import com.kazforge.jsonapi.annotation.JsonApiId
import com.kazforge.jsonapi.annotation.JsonApiRelationship
import com.kazforge.jsonapi.annotation.JsonApiResource
import com.kazforge.jsonapi.api.JsonApi
import com.kazforge.jsonapi.core.model.RelationshipData
import com.kazforge.jsonapi.core.model.ResourceIdentifier
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.fixtures.domainpatch.CommentIdMeta
import com.kazforge.jsonapi.fixtures.domainread.FlatArticle
import com.kazforge.jsonapi.fixtures.domainread.FlatMappedTargetArticle
import com.kazforge.jsonapi.fixtures.domainread.FlatRelationshipLinkageArticle
import com.kazforge.jsonapi.fixtures.domainread.FlatWrappedMappedTargetArticle
import com.kazforge.jsonapi.fixtures.domainread.MappedReadTarget
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper
import com.kazforge.jsonapi.mapping.RelationshipLinkage
import com.kazforge.jsonapi.patch.PatchPresence
import spock.lang.Specification
import tools.jackson.databind.JavaType
import tools.jackson.databind.json.JsonMapper

class RelationshipLinkageBindingSpec extends Specification {

  private static JsonApi configured(RelationshipLinkageMapper mapper) {
    JsonApiJackson3.builder(JsonMapper.builder().build())
        .linkageMappers([(MappedReadTarget): mapper])
        .build()
  }

  def "flat reads validate #name cardinality against the declared property"() {
    when:
    JsonApiJackson3.jsonApi(JsonMapper.builder().build()).resources().readOne(
        """{"data":{"type":"articles","id":"1","relationships":{"$name":{"data":$data}}}}""", FlatArticle)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.RELATIONSHIP_CARDINALITY_MISMATCH
    failure.propertyPath() == "/relationships/$name/data"
    failure.resourceClass() == declaredType

    where:
    name       | data                             | declaredType
    'author'   | '[{"type":"people","id":"1"}]'   | ResourceIdentifier
    'author'   | '[]'                             | ResourceIdentifier
    'comments' | 'null'                           | List
    'comments' | '{"type":"comments","id":"1"}'   | List
  }

  def "flat reads skip missing data and never invoke mappers for null or empty linkage"() {
    given:
    def mapper = Mock(RelationshipLinkageMapper)
    def json = '''{"data":{"type":"articles","id":"1","relationships":{
      "author":{"data":null},"contributors":{"data":[]}}}}'''

    when:
    def omitted = JsonApiJackson3.jsonApi(JsonMapper.builder().build()).resources().readOne(
        '{"data":{"type":"articles","id":"1","relationships":{"author":{"meta":{}}}}}', FlatMappedTargetArticle)
    def cleared = configured(mapper).resources().readOne(json, FlatMappedTargetArticle)
    def wrapped = configured(mapper).resources().readOne(json.replace('contributors', 'comments'), FlatWrappedMappedTargetArticle)

    then:
    omitted.author() == null
    cleared.author() == null
    cleared.contributors() == []
    wrapped.author() == null
    wrapped.comments() == []
    0 * mapper._
  }

  def "to-one identifier meta fails before relationship meta at its own location"() {
    given:
    def json = '''{"data":{"type":"articles","id":"1","relationships":{"author":{
      "data":{"type":"people","id":"1","meta":{"role":{}}},"meta":{"displayName":{}}}}}}'''

    when:
    JsonApiJackson3.jsonApi(JsonMapper.builder().build()).resources().readOne(json, FlatRelationshipLinkageArticle)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_META_TARGET
    failure.propertyPath() == '/relationships/author/data/meta'
    failure.resourceClass() == RelationshipLinkage
  }

  def "typed PATCH maps each wrapped occurrence once with the inner target and its own meta"() {
    given:
    def calls = []
    def api = configured({ RelationshipData.SingleLinkage data, JavaType target ->
      def id = data.identifier().id()
      calls.add([id, target.rawClass])
      new MappedReadTarget('comments', id)
    } as RelationshipLinkageMapper)

    when:
    def patch = api.patches().readPatch('''{"data":{"type":"articles","id":"1","relationships":{
      "comments":{"data":[{"type":"comments","id":"1","meta":{"pinned":true}},
        {"type":"comments","id":"2"}]}}}}''', WrappedPatch)

    then:
    calls == [
      ['1', MappedReadTarget],
      ['2', MappedReadTarget]
    ]
    patch.comments.value() == [
      new RelationshipLinkage(new MappedReadTarget('comments', '1'), new CommentIdMeta(true)),
      new RelationshipLinkage(new MappedReadTarget('comments', '2'), null)
    ]
  }

  def "#operation reports the declared type and location when the second occurrence fails on #problem"() {
    given:
    def calls = []
    def cause = new IllegalArgumentException('mapper failure')
    def api = configured({ RelationshipData.SingleLinkage data, JavaType target ->
      def id = data.identifier().id()
      calls.add(id)
      if (id == '2' && problem == 'mapper') {
        throw cause
      }
      if (id == '2' && problem == 'null') {
        return null
      }
      new MappedReadTarget('comments', id)
    } as RelationshipLinkageMapper)
    def json = '''{"data":{"type":"articles","id":"1","relationships":{
      "comments":{"data":[{"type":"comments","id":"1"},
        {"type":"comments","id":"2","meta":{"pinned":{}}}]}}}}'''

    when:
    switch (operation) {
      case 'flat':
        api.resources().readOne(json, FlatWrappedMappedTargetArticle)
        break
      case 'command':
        api.patches().readCommand(json, FlatWrappedMappedTargetArticle)
        break
      case 'typed':
        api.patches().readPatch(json, WrappedPatch)
        break
    }

    then:
    def failure = thrown(JsonApiMappingException)
    calls == ['1', '2']
    failure.diagnostic() == diagnostic
    failure.propertyPath() == "/relationships/comments/data$suffix"
    failure.resourceClass() == (operation == 'typed' ? PatchPresence : List)
    problem != 'mapper' || failure.cause.is(cause)

    where:
    operation << ['flat', 'command', 'typed']
    combined:
    problem  | diagnostic                              | suffix
    'mapper' | MappingDiagnostic.LINKAGE_MAPPING_FAILED | ''
    'null'   | MappingDiagnostic.LINKAGE_MAPPING_FAILED | '/1'
    'meta'   | MappingDiagnostic.INVALID_META_TARGET    | '/1/meta'
  }

  @JsonApiResource(type = 'articles')
  static class WrappedPatch {
    @JsonApiId String id
    @JsonApiRelationship PatchPresence<List<RelationshipLinkage<MappedReadTarget, CommentIdMeta>>> comments
  }
}
