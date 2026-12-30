package com.kazforge.jsonapi.jackson3.internal.mapping

import com.fasterxml.jackson.annotation.JsonIgnore
import com.kazforge.jsonapi.annotation.JsonApiId
import com.kazforge.jsonapi.annotation.JsonApiLocalId
import com.kazforge.jsonapi.annotation.JsonApiRelationship
import com.kazforge.jsonapi.annotation.JsonApiResource
import com.kazforge.jsonapi.core.model.ResourceIdentifier
import com.kazforge.jsonapi.core.model.ResourceIdentity
import com.kazforge.jsonapi.core.model.ResourceObject
import com.kazforge.jsonapi.diagnostic.JsonApiMappingException
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic
import com.kazforge.jsonapi.fixtures.compoundwrite.BaseComment
import com.kazforge.jsonapi.fixtures.compoundwrite.ModeratedComment
import com.kazforge.jsonapi.fixtures.compoundwrite.PolymorphicArticle
import com.kazforge.jsonapi.fixtures.domainwrite.Article
import com.kazforge.jsonapi.fixtures.domainwrite.Comment
import com.kazforge.jsonapi.fixtures.domainwrite.Person
import com.kazforge.jsonapi.mapping.IdentifierConverter
import com.kazforge.jsonapi.mapping.RelationshipLinkage
import com.kazforge.jsonapi.mapping.ResourceDecoratorRegistry
import com.kazforge.jsonapi.representation.IncludePolicy
import com.kazforge.jsonapi.representation.RelationshipAllowance
import com.kazforge.jsonapi.representation.RepresentationPolicy
import com.kazforge.jsonapi.representation.RepresentationSelection
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

class MappingCompoundInclusionEngineSpec extends Specification {

  private final JsonMapper mapper = JsonMapper.builder().addModule(new MetaBindingModule()).build()
  private final DomainResourceWriter writer = new DomainResourceWriter(mapper,
  IdentifierConverter.defaults(), new MappingDefinitionCache(mapper), ResourceDecoratorRegistry.empty())
  private final CompoundInclusionEngine engine = new CompoundInclusionEngine(writer)

  def "absent include request returns a null included list"() {
    when:
    def result = engine.collectIncluded([], [], [], null,
    new EffectiveRepresentation(RepresentationSelection.none(), RepresentationPolicy.defaults()))

    then:
    result.included() == null
    result.sparseFieldsetLinkageExemptions() == [] as Set
  }

  def "explicit empty include request returns an empty included list"() {
    given:
    def selection = RepresentationSelection.builder().includeRequested().build()

    when:
    def result = engine.collectIncluded([], [], [], null,
    new EffectiveRepresentation(selection, RepresentationPolicy.defaults()))

    then:
    result.included() == []
  }

  def "rejects a missing resource writer"() {
    when:
    new CompoundInclusionEngine(null)

    then:
    thrown(NullPointerException)
  }

  def "rejects mismatched primary snapshot sizes"() {
    when:
    engine.collectIncluded(['a'], [], [], null,
    new EffectiveRepresentation(RepresentationSelection.none(), RepresentationPolicy.defaults()))

    then:
    thrown(IllegalArgumentException)
  }

  def "validates include paths against the supplied empty-collection type"() {
    when:
    engine.collectIncluded([], [], [], mapper.constructType(Person), representation(['author']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INVALID_INCLUDE_PATH
    exception.resourceClass() == Person
  }

  def "validates each distinct primary type and reports the failing owner"() {
    when:
    collect([
      article(),
      new Person('p1', null)
    ], representation(['author']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INVALID_INCLUDE_PATH
    exception.resourceClass() == Person
    exception.message.contains("Unknown relationship 'author' on people")
  }

  def "reports a depth failure with the first distinct primary type"() {
    when:
    collect([article()], representation(['author'], IncludePolicy.allowAll(), [:], 0))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INCLUDE_DEPTH_EXCEEDED
    exception.resourceClass() == Article
    exception.propertyPath() == null
    exception.message.contains('maxIncludeDepth 0: author')
  }

  def "reports a depth failure without a resource class when no primary type is available"() {
    when:
    engine.collectIncluded([], [], [], null,
    representation(['author'], IncludePolicy.allowAll(), [:], 0))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INCLUDE_DEPTH_EXCEEDED
    exception.resourceClass() == null
  }

  def "reports an unknown relationship with the owner raw class and include path"() {
    when:
    collect([article()], representation(['reviewer']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INVALID_INCLUDE_PATH
    exception.resourceClass() == Article
    exception.propertyPath() == null
    exception.message == "Unknown relationship 'reviewer' on articles in include path 'reviewer'"
  }

  def "prefers an unknown-relationship failure over an include policy denial"() {
    when:
    collect([article()], representation(['reviewer'], IncludePolicy.denyAll()))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INVALID_INCLUDE_PATH
  }

  def "reports a denied relationship with the owner raw class"() {
    when:
    collect([article()], representation(['author'], IncludePolicy.denyAll()))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE
    exception.resourceClass() == Article
    exception.message == "Include denied for articles.author in include path 'author'"
  }

  def "surfaces native related-type failures with the dotted include path"() {
    when:
    engine.validateDeclaredPaths(mapper.constructType(IterableOwner), representation(['comments']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_COLLECTION_TYPE
    exception.message.contains("include path 'comments'")
  }

  def "decides policy before native related-type resolution"() {
    when:
    engine.validateDeclaredPaths(mapper.constructType(IterableOwner),
        representation(['comments'], IncludePolicy.denyAll()))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE
  }

  def "rejects an unsupported to-many relationship value before related-type resolution"() {
    given:
    def type = mapper.constructType(ArrayOwner)
    def primary = ResourceObject.of('articles', '1')

    when:
    engine.collectIncluded([new ArrayOwner()], [type], [primary], null, representation(['comments']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.UNSUPPORTED_RELATIONSHIP_VALUE
    exception.resourceClass() == int[].class
    exception.propertyPath() == null
    exception.message == 'To-many relationship value is not a supported collection type: [I'
  }

  def "normalizes optional, linkage, and identifier relationship values"() {
    given:
    def author = new RelationshipLinkage(new Person('p1', null), null)
    def comments = [
      ResourceIdentifier.of('comments', 'c1'),
      new Comment('c2', null, null)
    ]
    def owner = new WrappedOwner(author: Optional.of(author), comments: comments)
    def type = writer.inferredType(owner)
    def primary = ResourceObject.of('articles', '1')
    def selection = representation(['author', 'comments'])

    when:
    def result = engine.collectIncluded([owner], [type], [primary], null, selection)

    then:
    result.included()*.id() == ['p1', 'c2']
  }

  def "emits intermediate resources before resources reached through them"() {
    when:
    def result = collect([article()], representation(['comments.author']))

    then:
    result.included()*.type() == [
      'comments',
      'comments',
      'people',
      'people'
    ]
    result.included()*.id() == ['c1', 'c2', 'p1', 'p2']
    result.sparseFieldsetLinkageExemptions().isEmpty()
  }

  def "discovers included resources primary by primary before the next primary's paths"() {
    given:
    def articles = ['1', '2'].collect { id ->
      def comment = new Comment("c$id", null, null)
      new Article(id, 'Title', 'Text', [comment], new Person("p$id", null))
    }

    when:
    def result = collect(articles, representation(['author', 'comments']))

    then:
    result.included()*.type() == [
      'people',
      'comments',
      'people',
      'comments'
    ]
    result.included()*.id() == ['p1', 'c1', 'p2', 'c2']
  }

  def "prefix-overlapping include paths emit each identity once"() {
    when:
    def result = collect([article()], representation(['comments', 'comments.author']))

    then:
    result.included()*.id() == ['c1', 'c2', 'p1', 'p2']
  }

  def "suppresses a related occurrence matching the primary id alias and keeps traversing"() {
    given:
    def root = new Node(id: '1', child: new Node(id: '1', child: new Node(id: 'c1')))

    when:
    def result = collect([root], representation(['child.child']))

    then:
    result.included()*.id() == ['c1']
  }

  def "suppresses a related occurrence matching the primary local-id alias"() {
    given:
    def root = new Node(id: '1', lid: 'l1', child: new Node(lid: 'l1'))

    when:
    def result = collect([root], representation(['child']))

    then:
    result.included() == []
  }

  def "includes a lid-only related occurrence with its local identity"() {
    when:
    def result = collect([
      new Node(id: '1', child: new Node(lid: 'local-c1'))
    ], representation(['child']))

    then:
    result.included()*.id() == [null]
    result.included()*.lid() == ['local-c1']
  }

  def "visits a shared intermediate occurrence at the same traversal position once"() {
    given:
    def shared = new Node(id: 'p1', child: new Node(id: 'p2'))
    def children = [
      new Node(id: 'c1', child: shared),
      new Node(id: 'c2', child: shared)
    ]
    def root = new Node(id: '1', children: children)

    when:
    def result = collect([root], representation(['children.child.child'], IncludePolicy.allowAll(), ['nodes': []]))

    then:
    result.included()*.id() == ['c1', 'c2', 'p1', 'p2']
    shared.childReads == 1
  }

  def "stops a cyclic path at the primary-suppressed owner"() {
    given:
    def root = new Node(id: '1')
    root.child = new Node(id: '2', child: root)

    when:
    def result = collect([root], representation(['child.child.child']))

    then:
    result.included()*.id() == ['2']
  }

  def "traverses create-request roots with and without identity"() {
    given:
    def root = new Node(id: id, child: new Node(id: 'p1', child: new Node(id: 'p2')))
    def type = writer.inferredType(root)
    def selection = representation(['child.child'])
    def primary = writer.toCreateResource(root, type, selection)

    when:
    def result = engine.collectIncluded([root], [type], [primary], null, selection, true)

    then:
    result.included()*.id() == ['p1', 'p2']

    where:
    id << [null, '1']
  }

  def "rejects a runtime relationship unknown on the effective owner type"() {
    given:
    def owner = new PolymorphicArticle('1', 'Title', [
      new HiddenAuthorComment(id: '5')
    ])

    when:
    collect([owner], representation(['comments.author']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INVALID_INCLUDE_PATH
    exception.resourceClass() == HiddenAuthorComment
    exception.message.contains("Unknown relationship 'author' on moderated-comments")
  }

  def "denies an include for the runtime effective owner type"() {
    given:
    def owner = new PolymorphicArticle('1', 'Title', [
      new ModeratedComment('5', null, null)
    ])
    def policy = IncludePolicy.allowing([
      RelationshipAllowance.of('articles', 'comments'),
      RelationshipAllowance.of('comments', 'author')
    ] as Set)

    when:
    collect([owner], representation(['comments.author'], policy))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.DENIED_RELATIONSHIP_INCLUDE
    exception.resourceClass() == ModeratedComment
    exception.message.contains('Include denied for moderated-comments.author')
  }

  def "records a linkage exemption for a fieldset-omitted relationship"() {
    given:
    def root = new Node(id: '1', child: new Node(id: 'p1', lid: 'pl1'))

    when:
    def result = collect([root], representation(['child'], IncludePolicy.allowAll(), ['nodes': []]))

    then:
    result.included()*.id() == ['p1']
    result.sparseFieldsetLinkageExemptions() == [
      ResourceIdentity.ofId('nodes', 'p1')
    ] as Set
  }

  def "nested inclusion records exemptions for linkage omitted by the included type's fieldset"() {
    when:
    def result = collect([article()], representation(['comments.author'], IncludePolicy.allowAll(), ['comments': ['body']]))

    then:
    result.included()*.id() == ['c1', 'c2', 'p1', 'p2']
    result.sparseFieldsetLinkageExemptions() == [
      ResourceIdentity.ofId('people', 'p1'),
      ResourceIdentity.ofId('people', 'p2')
    ] as Set
  }

  def "records no exemption when the fieldset keeps the relationship"() {
    when:
    def result = collect([article()], representation(['author'], IncludePolicy.allowAll(), ['articles': ['author']]))

    then:
    result.included()*.id() == ['p1']
    result.sparseFieldsetLinkageExemptions().isEmpty()
  }

  def "reports conflicting included representations with the reaching include path"() {
    given:
    def comment = new Comment('c1', null, new Person('1', 'Bea'))
    def owner = new Article('1', 'Title', 'Text', [comment], new Person('1', 'Ada'))

    when:
    collect([owner], representation(['author', 'comments.author']))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.CONFLICTING_INCLUDED_REPRESENTATION
    exception.propertyPath() == null
    exception.message.contains("include path 'comments.author'")
  }

  def "enforces the included-resource count limit"() {
    when:
    collect([article()], representation(['comments'], IncludePolicy.allowAll(), [:], 10, 1))

    then:
    def exception = thrown(JsonApiMappingException)
    exception.diagnostic() == MappingDiagnostic.INCLUDE_COUNT_EXCEEDED
    exception.propertyPath() == null
    exception.message.contains("maxIncludedResources 1 via include path 'comments'")
  }

  private IncludedResourcesResult collect(List<?> roots, EffectiveRepresentation representation) {
    def types = roots.collect { writer.inferredType(it) }
    def primary = roots.indexed().collect { index, root ->
      writer.toResource(root, types[index], representation)
    }
    engine.collectIncluded(roots, types, primary, null, representation)
  }

  private static Article article() {
    new Article('1', 'Title', 'Text', [
      new Comment('c1', null, new Person('p1', null)),
      new Comment('c2', null, new Person('p2', null))
    ], new Person('p1', null))
  }

  @JsonApiResource(type = 'nodes')
  static class Node {
    @JsonApiId String id
    @JsonApiLocalId String lid
    @JsonApiRelationship List<Node> children = []
    int childReads
    Node child

    @JsonApiRelationship
    Node getChild() {
      childReads++
      child
    }
  }

  @JsonApiResource(type = 'moderated-comments')
  static class HiddenAuthorComment extends BaseComment {
    @Override
    @JsonIgnore
    Person getAuthor() {
      null
    }
  }

  static interface Comments extends Iterable<Comment> {}

  @JsonApiResource(type = 'articles')
  static class IterableOwner {
    @JsonApiId String id
    @JsonApiRelationship Comments comments
  }

  @JsonApiResource(type = 'articles')
  static class ArrayOwner {
    @JsonApiId String id = '1'
    @JsonApiRelationship int[] comments = [1]
  }

  @JsonApiResource(type = 'articles')
  static class WrappedOwner {
    @JsonApiId String id = '1'
    @JsonApiRelationship Optional<RelationshipLinkage<Person, String>> author
    @JsonApiRelationship List<Comment> comments
  }

  private static EffectiveRepresentation representation(
      List<String> includes,
      IncludePolicy includePolicy = IncludePolicy.allowAll(),
      Map<String, List<String>> fieldsets = [:],
      int maxDepth = 10,
      int maxIncluded = 100) {
    def builder = RepresentationSelection.builder()
    includes.each { String path -> builder.include(path) }
    fieldsets.each { String type, List<String> fields ->
      builder.fields(type, fields)
    }
    def policy = RepresentationPolicy.defaults()
        .withIncludePolicy(includePolicy)
        .withMaxIncludeDepth(maxDepth)
        .withMaxIncludedResources(maxIncluded)
    new EffectiveRepresentation(builder.build(), policy)
  }
}
