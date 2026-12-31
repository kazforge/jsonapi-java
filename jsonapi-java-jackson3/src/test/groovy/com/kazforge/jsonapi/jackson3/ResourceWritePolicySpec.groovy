package com.kazforge.jsonapi.jackson3

import com.fasterxml.jackson.annotation.JsonInclude
import com.kazforge.jsonapi.annotation.JsonApiId
import com.kazforge.jsonapi.annotation.JsonApiMeta
import com.kazforge.jsonapi.annotation.JsonApiResource
import com.kazforge.jsonapi.core.model.Meta
import com.kazforge.jsonapi.core.model.RelationshipData
import com.kazforge.jsonapi.core.model.ResourceIdentifier
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.fixtures.domainpatch.ArticleWithMapMeta
import com.kazforge.jsonapi.fixtures.domainpatch.ArticleWithRelationshipLinkage
import com.kazforge.jsonapi.fixtures.domainwrite.RelationshipLinkageContainerFixtures.MapRelationshipLinkageArticle
import com.kazforge.jsonapi.fixtures.domainwrite.RelationshipLinkageContainerFixtures.OptionalRelationshipLinkageArticle
import com.kazforge.jsonapi.fixtures.domainwrite.WriteDiagnosticsFixtures.ObjectElementListRelEntity
import com.kazforge.jsonapi.fixtures.localid.IdentifiedComment
import com.kazforge.jsonapi.fixtures.localid.LocalIdOnlyComment
import com.kazforge.jsonapi.mapping.IdentifierConverter
import com.kazforge.jsonapi.mapping.RelationshipLinkage
import spock.lang.Specification
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.module.SimpleModule

class ResourceWritePolicySpec extends Specification {

  private static final ResourceIdentifier COMMENT =
  new ResourceIdentifier("comments", "1", "tmp", Meta.of([old: true]), [custom: "kept"])

  private final JsonMapper jackson = JsonMapper.builder().build()
  private final JsonApiResourceMapper mapper = JsonApiJackson3.resourceMapper(jackson)

  def "a present identity that converts to null fails at #path"() {
    given:
    def converter = { value ->
      value == rejected ? null : value
    } as IdentifierConverter

    when:
    JsonApiJackson3.resourceMapper(jackson, converter).toResource(new IdentifiedComment("1", "tmp", null))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.MISSING_IDENTIFIER
    failure.propertyPath() == path
    failure.message == message

    where:
    rejected | path   | message
    "1"      | "/id"  | "Identifier converter returned null for property 'id'"
    "tmp"    | "/lid" | "Local-id converter returned null for property 'localId'"
  }

  def "strict identity reports a missing local-only value at lid"() {
    when:
    mapper.toResource(new LocalIdOnlyComment(null, null))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.MISSING_IDENTIFIER
    failure.propertyPath() == "/lid"
    failure.message == "Local-id property 'localId' is null"
  }

  def "identifier conversion propagates the original exception"() {
    given:
    def cause = new IllegalArgumentException("bad id")
    def converter = { value -> throw cause } as IdentifierConverter

    when:
    JsonApiJackson3.resourceMapper(jackson, converter).toResource(new IdentifiedComment("1", "tmp", null))

    then:
    def failure = thrown(IllegalArgumentException)
    failure.is(cause)
  }

  def "empty linkage and supplied identifiers skip ordinary target validation"() {
    when:
    def resource = mapper.toResource(new ObjectElementListRelEntity("1", items))

    then:
    resource.relationships().relationships().items.data().identifiers() == expected

    where:
    items | expected
    null | []
    [] | []
    [null, null] | []
    [null, COMMENT] | [COMMENT]
  }

  def "occurrence meta replaces existing meta without losing identity, extensions or order"() {
    given:
    def second = ResourceIdentifier.of("comments", "2")
    def article = new MapRelationshipLinkageArticle("1", [
      new RelationshipLinkage(COMMENT, [pinned: true]),
      null,
      new RelationshipLinkage(second, null)
    ])

    when:
    def identifiers = mapper.toResource(article).relationships().relationships().comments.data().identifiers()

    then:
    identifiers == [
      new ResourceIdentifier("comments", "1", "tmp", Meta.of([pinned: true]), [custom: "kept"]),
      second
    ]
  }

  def "wrapper targets must produce a single identifier even without occurrence meta"() {
    given:
    def article = new ArticleWithRelationshipLinkage(
        "1", null, new RelationshipLinkage(target, null), null, null, null)

    when:
    mapper.toResource(article)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_IDENTIFIER_META_TARGET
    failure.propertyPath() == "/relationships/author/data/meta"
    failure.message == "RelationshipLinkage requires a mappable target for relationship 'author'"

    where:
    target << [
      Optional.empty(),
      RelationshipData.IdentifierCollectionLinkage.empty()
    ]
  }

  def "malformed wrapper values fail at the relationship data member"() {
    when:
    mapper.toResource(article)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE
    failure.propertyPath() == path
    failure.message == message

    where:
    article | path | message
    new MapRelationshipLinkageArticle("1", ["wrong"]) | "/relationships/comments/data" | "To-many RelationshipLinkage collection contains java.lang.String"
    new OptionalRelationshipLinkageArticle("1", Optional.of("wrong")) | "/relationships/author/data" | "Relationship 'author' requires RelationshipLinkage values, got java.lang.String"
  }

  def "serialization failures retain the meta location and count only emitted occurrences"() {
    when:
    mapper.toResource(article)

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_META_TARGET
    failure.propertyPath() == path
    failure.cause != null

    where:
    article | path
    new ArticleWithMapMeta("1", null, COMMENT, [problem: new FailingValue()], null) | "/meta"
    new ArticleWithMapMeta("1", null, COMMENT, null, [problem: new FailingValue()]) | "/relationships/author/meta"
    new MapRelationshipLinkageArticle("1", [
      null,
      new RelationshipLinkage(COMMENT, null),
      new RelationshipLinkage(COMMENT, [problem: new FailingValue()])
    ]) | "/relationships/comments/data/1/meta"
  }

  def "whole meta suppressed by Jackson stays absent"() {
    expect:
    mapper.toResource(new SuppressedMeta(id: "1", meta: [:])).meta() == null
  }

  def "a configured untyped conversion returning non-string keys fails at resource meta"() {
    given:
    def module = new SimpleModule().addDeserializer(Object, new ValueDeserializer<Object>() {
          @Override
          Object deserialize(JsonParser parser, DeserializationContext context) {
            parser.skipChildren()
            [(1): "invalid"]
          }
        })
    def configured = JsonApiJackson3.resourceMapper(JsonMapper.builder().addModule(module).build())

    when:
    configured.toResource(new SuppressedMeta(id: "1", meta: [source: "cms"]))

    then:
    def failure = thrown(JsonApiMappingException)
    failure.diagnostic() == MappingDiagnostic.INVALID_META_TARGET
    failure.propertyPath() == "/meta"
    failure.message == "Meta object key is not a string: 1"
  }

  @JsonApiResource(type = "articles")
  static class SuppressedMeta {
    @JsonApiId String id
    @JsonApiMeta @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, Object> meta
  }

  static class FailingValue {
    String getValue() {
      throw new IllegalStateException("cannot serialize")
    }
  }
}
