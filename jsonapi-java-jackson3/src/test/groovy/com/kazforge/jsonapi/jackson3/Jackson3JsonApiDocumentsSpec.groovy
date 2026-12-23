package com.kazforge.jsonapi.jackson3

import java.nio.charset.StandardCharsets

import com.kazforge.jsonapi.core.aggregate.ValidationContext
import com.kazforge.jsonapi.core.model.JsonApiDocument
import com.kazforge.jsonapi.core.model.Meta
import com.kazforge.jsonapi.core.validation.JsonApiValidationException
import com.kazforge.jsonapi.core.validation.PrimaryDataContext
import com.kazforge.jsonapi.core.validation.ValidationRuleCode
import com.kazforge.jsonapi.diagnostic.CodecFailureCategory
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException
import com.kazforge.jsonapi.document.DocumentReadContext
import com.kazforge.jsonapi.document.PrimaryDataKind
import com.kazforge.jsonapi.fixtures.domainwrite.Article
import com.kazforge.jsonapi.jackson3.CloseTrackingFixtures.TrackingInputStream
import com.kazforge.jsonapi.jackson3.CloseTrackingFixtures.TrackingOutputStream
import com.kazforge.jsonapi.mapping.MappedDocument
import com.kazforge.jsonapi.representation.RepresentationPolicy
import com.kazforge.jsonapi.representation.RepresentationSelection
import spock.lang.Shared
import spock.lang.Specification
import tools.jackson.core.StreamWriteConstraints
import tools.jackson.core.exc.StreamConstraintsException
import tools.jackson.core.io.IOContext
import tools.jackson.core.io.InputDecorator
import tools.jackson.core.json.JsonFactory
import tools.jackson.databind.json.JsonMapper

class Jackson3JsonApiDocumentsSpec extends Specification {

  @Shared
  JsonMapper mapper = JsonMapper.builder().build()

  @Shared
  Jackson3JsonApi jsonApi = JsonApiJackson3.jsonApi(mapper)

  def "writes a mapped document with its sparse-fieldset provenance"() {
    given:
    def mapper = JsonApiJackson3.resourceMapper(JsonMapper.builder().build())

    when:
    def mapped = mapper.toMappedDocument(
        new Article("1", "T", "B", List.of(), null),
        null,
        RepresentationSelection.none(),
        RepresentationPolicy.defaults())
    def written = jsonApi.documents().write(mapped)

    then:
    written.contains('"id":"1"')
    jsonApi.documents().read(written, DocumentReadContext.resourceDefaults()).meta() == mapped.document().meta()
  }

  def "context-aware writes round-trip #description with top-level links and meta"() {
    given:
    def relationshipContext = relationshipReadContext()
    def validationContext = relationshipValidationContext()
    def document = jsonApi.documents().read(json, relationshipContext)
    def out = new TrackingOutputStream(new ByteArrayOutputStream())

    when:
    def text = jsonApi.documents().write(document, validationContext)
    jsonApi.documents().write(document, validationContext, out)

    then:
    mapper.readTree(text) == mapper.readTree(json)
    mapper.readTree(out.bytes()) == mapper.readTree(json)
    jsonApi.documents().read(text, relationshipContext) == document
    jsonApi.documents().read(new ByteArrayInputStream(out.bytes()), relationshipContext) == document
    !out.closed

    where:
    description             | json
    'to-one linkage'        | '''{"data":{"type":"people","id":"p1"},"links":{"self":"/articles/1/relationships/author","related":"/articles/1/author"},"meta":{"version":1}}'''
    'explicit null linkage' | '''{"data":null,"links":{"self":"/articles/1/relationships/author","related":"/articles/1/author"},"meta":{"reason":"empty"}}'''
    'to-many linkage'       | '''{"data":[{"type":"people","id":"p1"},{"type":"people","id":"p2"}],"links":{"self":"/articles/1/relationships/authors","related":"/articles/1/authors"},"meta":{"version":1}}'''
  }

  def "resource context still rejects top-level related on every write overload"() {
    given:
    def json = '''{"data":{"type":"people","id":"p1"},"links":{"self":"/articles/1/relationships/author","related":"/articles/1/author"}}'''
    def document = jsonApi.documents().read(json, relationshipReadContext())
    def out = new TrackingOutputStream(new ByteArrayOutputStream())

    when:
    invokeWrite(mode, document, out)

    then:
    def ex = thrown(JsonApiValidationException)
    ex.ruleCode() == ValidationRuleCode.INVALID_LINKS_CONTEXT
    ex.jsonPointer() == '/links/related'
    !out.closed
    skipOutputCheck || out.bytes().length == 0

    where:
    mode                       | skipOutputCheck
    'defaultString'            | true
    'explicitResourceString'   | true
    'defaultStream'            | false
    'explicitResourceStream'   | false
  }

  private void invokeWrite(String mode, JsonApiDocument document, TrackingOutputStream out) {
    if (mode == 'defaultString') {
      jsonApi.documents().write(document)
    } else if (mode == 'explicitResourceString') {
      jsonApi.documents().write(document, ValidationContext.defaults())
    } else if (mode == 'defaultStream') {
      jsonApi.documents().write(document, out)
    } else if (mode == 'explicitResourceStream') {
      jsonApi.documents().write(document, ValidationContext.defaults(), out)
    } else {
      throw new IllegalArgumentException("Unknown mode: " + mode)
    }
  }

  private static ValidationContext relationshipValidationContext() {
    return ValidationContext.defaults()
        .withPrimaryDataContext(PrimaryDataContext.RELATIONSHIP)
  }

  private static DocumentReadContext relationshipReadContext() {
    return DocumentReadContext.of(
        relationshipValidationContext(), PrimaryDataKind.RESOURCE_IDENTIFIER)
  }

  def "stream sinks mirror string results without closing caller streams"() {
    given:
    def document = JsonApiDocument.withMeta(Meta.of([count: 2]))
    def out = new TrackingOutputStream(new ByteArrayOutputStream())
    def mappedOut = new TrackingOutputStream(new ByteArrayOutputStream())
    def mapper = JsonApiJackson3.resourceMapper(JsonMapper.builder().build())

    when:
    jsonApi.documents().write(document, out)
    def mapped = mapper.toMappedDocument(
        new Article("1", "T", "B", List.of(), null),
        null,
        RepresentationSelection.none(),
        RepresentationPolicy.defaults())
    jsonApi.documents().write(mapped, mappedOut)
    def documentInput = new TrackingInputStream(out.bytes())
    def mappedInput = new TrackingInputStream(mappedOut.bytes())

    then:
    jsonApi.documents().read(documentInput, DocumentReadContext.resourceDefaults()) == document
    jsonApi.documents().read(mappedInput, DocumentReadContext.resourceDefaults()) == mapped.document()
    !out.closed
    !mappedOut.closed
    !documentInput.closed
    !mappedInput.closed
  }

  def "stream read preserves the I/O failure #stage"() {
    given:
    def failure = new IOException('private transport detail')
    def brokenStream = new InputStream() {
          boolean closed

          @Override
          int read() throws IOException {
            throw failure
          }

          @Override
          void close() {
            closed = true
          }
        }
    def input = new SequenceInputStream(
        new ByteArrayInputStream(prefix.getBytes(StandardCharsets.UTF_8)), brokenStream)

    when:
    jsonApi.documents().read(input, DocumentReadContext.resourceDefaults())

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause.is(failure)
    !exception.message.contains('private')
    !brokenStream.closed

    where:
    stage                   | prefix
    'before the first byte' | ''
    'mid-document'          | '{"meta":{"value":"private'
    'while checking EOF'    | '{"meta":{"value":"private"}}'
  }

  def "a single-byte read by a Jackson input decorator preserves the I/O failure"() {
    given:
    def decorator = [decorate: { IOContext context, InputStream stream ->
        stream.read()
        return stream
      }] as InputDecorator
    def factory = JsonFactory.builder().inputDecorator(decorator).build()
    def api = JsonApiJackson3.jsonApi(JsonMapper.builder(factory).build())
    def input = InputStream.nullInputStream()
    input.close()

    when:
    api.documents().read(input, DocumentReadContext.resourceDefaults())

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause instanceof IOException
  }

  def "malformed stream input keeps payload-safe JSON diagnostics for #problem"() {
    given:
    def input = new TrackingInputStream(payload)

    when:
    jsonApi.documents().read(input, DocumentReadContext.resourceDefaults())

    then:
    def exception = thrown(JsonApiDocumentReadException)
    exception.category() == CodecFailureCategory.MALFORMED_JSON
    exception.jsonPointer() == pointer
    exception.ruleCode() == null
    exception.cause == null
    !exception.message.contains('private')
    !input.closed

    where:
    problem                | pointer       | payload
    'an unfinished string' | '/meta/value' | '{"meta":{"value":"private'.getBytes(StandardCharsets.UTF_8)
    'an invalid UCS-4 BOM' | ''            | [0, 0, 0xff, 0xfe] as byte[]
  }

  def "a failed output stream reports an I/O failure for #kind documents"() {
    given:
    def document = JsonApiDocument.withMeta(Meta.of([count: 2]))
    def out = OutputStream.nullOutputStream()
    out.close()

    when:
    jsonApi.documents().write(mapped ? new MappedDocument(document, Set.of()) : document, out)

    then:
    def failure = thrown(UncheckedIOException)
    failure.cause instanceof IOException

    where:
    kind     | mapped
    'plain'  | false
    'mapped' | true
  }

  def "exceeding a Jackson write constraint remains a serialization failure"() {
    given:
    def constraints = StreamWriteConstraints.builder().maxNestingDepth(1).build()
    def factory = JsonFactory.builder().streamWriteConstraints(constraints).build()
    def api = JsonApiJackson3.jsonApi(JsonMapper.builder(factory).build())
    def out = new TrackingOutputStream(new ByteArrayOutputStream())

    when:
    api.documents().write(JsonApiDocument.withMeta(Meta.of([count: 2])), out)

    then:
    thrown(StreamConstraintsException)
    !out.closed
  }
}
