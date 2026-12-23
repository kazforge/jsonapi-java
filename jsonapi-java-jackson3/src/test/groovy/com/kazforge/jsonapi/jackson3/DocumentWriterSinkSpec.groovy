package com.kazforge.jsonapi.jackson3

import java.io.IOException
import java.io.OutputStream
import java.io.Writer
import java.nio.charset.StandardCharsets

import tools.jackson.core.JsonGenerator
import tools.jackson.core.StreamWriteFeature
import tools.jackson.core.exc.JacksonIOException
import tools.jackson.core.io.IOContext
import tools.jackson.core.io.OutputDecorator
import tools.jackson.core.json.JsonFactory
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.ValueSerializer
import tools.jackson.databind.annotation.JsonSerialize
import tools.jackson.databind.json.JsonMapper

import com.kazforge.jsonapi.core.model.Attributes
import com.kazforge.jsonapi.core.model.DocumentData
import com.kazforge.jsonapi.core.model.JsonApiDocument
import com.kazforge.jsonapi.core.model.Link
import com.kazforge.jsonapi.core.model.Links
import com.kazforge.jsonapi.core.model.Meta
import com.kazforge.jsonapi.core.model.Relationship
import com.kazforge.jsonapi.core.model.RelationshipData
import com.kazforge.jsonapi.core.model.Relationships
import com.kazforge.jsonapi.core.model.ResourceIdentifier
import com.kazforge.jsonapi.core.model.ResourceIdentity
import com.kazforge.jsonapi.core.model.ResourceObject
import com.kazforge.jsonapi.core.validation.JsonApiValidationException
import com.kazforge.jsonapi.core.aggregate.ValidationContext
import com.kazforge.jsonapi.core.validation.ValidationRuleCode
import com.kazforge.jsonapi.mapping.MappedDocument

import spock.lang.Specification

class DocumentWriterSinkSpec extends Specification {

  def "all write sinks emit structurally identical JSON for a representative document and expose the bound context"() {
    given:
    def mapper = JsonMapper.builder().build()
    def context = ValidationContext.defaults()
    def resource = new ResourceObject(
        'articles',
        '1',
        null,
        Attributes.ofAttributes(['title': 'JSON:API paints my bikeshed!']),
        Relationships.ofRelationships([
          'author': Relationship.withData(
              new RelationshipData.SingleLinkage(ResourceIdentifier.of('people', '9')))
        ]),
        null,
        null,
        [:])
    def document = new JsonApiDocument(
        new DocumentData.SingleResource(resource),
        null,
        Meta.of(['count': '1']),
        null,
        Links.ofLinks(['self': new Link.StringLink('http://example.com/articles/1')]),
        null,
        [:])
    def writer = JsonApiJackson3.writer(mapper, context)
    def expected = mapper.readTree(
        '{"data":{"type":"articles","id":"1","attributes":{"title":"JSON:API paints my bikeshed!"},' +
        '"relationships":{"author":{"data":{"type":"people","id":"9"}}}},' +
        '"links":{"self":"http://example.com/articles/1"},"meta":{"count":"1"}}')

    def bytesOut = new ByteArrayOutputStream()
    def charsOut = new StringWriter()
    def generatorOut = new ByteArrayOutputStream()

    when:
    def asString = writer.writeValueAsString(document)
    def asBytes = writer.writeValueAsBytes(document)
    writer.writeValue(bytesOut, document)
    writer.writeValue(charsOut, document)
    def generator = writer.mapper().createGenerator(generatorOut)
    try {
      writer.writeValue(generator, document)
    } finally {
      generator.close()
    }

    then:
    writer.context().is(context)
    mapper.readTree(asString) == expected
    mapper.readTree(asBytes) == expected
    mapper.readTree(bytesOut.toByteArray()) == expected
    mapper.readTree(charsOut.toString()) == expected
    mapper.readTree(generatorOut.toByteArray()) == expected
    new String(asBytes, StandardCharsets.UTF_8) ==
        new String(bytesOut.toByteArray(), StandardCharsets.UTF_8)
    new String(bytesOut.toByteArray(), StandardCharsets.UTF_8) == charsOut.toString()
  }

  def "mapped documents use every write sink and compose provenance before validation"() {
    given:
    def mapper = JsonMapper.builder().build()
    def article = ResourceObject.of('articles', '1')
    def unlinkedAuthor = ResourceObject.of('people', '9')
    def document = new JsonApiDocument(
        new DocumentData.SingleResource(article),
        null,
        null,
        null,
        null,
        List.of(unlinkedAuthor),
        Map.of())
    def mapped = new MappedDocument(document, Set.of(ResourceIdentity.ofId('people', '9')))
    def unexempted = new MappedDocument(document, Set.of())
    def writer = JsonApiJackson3.writer(mapper, ValidationContext.defaults())
    def bytesOut = new ByteArrayOutputStream()
    def charsOut = new StringWriter()
    def generatorOut = new ByteArrayOutputStream()

    when: 'the mapped exemptions are genuinely required for the document to validate'
    writer.writeValueAsString(mapped.document())

    then:
    def exception = thrown(JsonApiValidationException)
    exception.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION

    when: 'every mapped sink composes the provenance exemptions before validation'
    def stringValue = writer.writeValueAsString(mapped)
    def byteValue = writer.writeValueAsBytes(mapped)
    writer.writeValue(bytesOut, mapped)
    writer.writeValue(charsOut, mapped)
    def generator = writer.mapper().createGenerator(generatorOut)
    try {
      writer.writeValue(generator, mapped)
    } finally {
      generator.close()
    }

    then:
    mapper.readTree(stringValue) == mapper.readTree(byteValue)
    mapper.readTree(stringValue) == mapper.readTree(bytesOut.toByteArray())
    mapper.readTree(stringValue) == mapper.readTree(charsOut.toString())
    mapper.readTree(stringValue) == mapper.readTree(generatorOut.toByteArray())

    when: 'every mapped sink validates before output (unexempted document)'
    writer.writeValueAsString(unexempted)

    then:
    def stringMappedFailure = thrown(JsonApiValidationException)
    stringMappedFailure.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION

    when:
    writer.writeValueAsBytes(unexempted)

    then:
    def bytesMappedFailure = thrown(JsonApiValidationException)
    bytesMappedFailure.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION

    when:
    writer.writeValue(new ByteArrayOutputStream(), unexempted)

    then:
    def streamMappedFailure = thrown(JsonApiValidationException)
    streamMappedFailure.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION

    when:
    writer.writeValue(new StringWriter(), unexempted)

    then:
    def charsMappedFailure = thrown(JsonApiValidationException)
    charsMappedFailure.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION

    when:
    def failingGenerator = writer.mapper().createGenerator(new ByteArrayOutputStream())
    try {
      writer.writeValue(failingGenerator, unexempted)
    } finally {
      failingGenerator.close()
    }

    then:
    def generatorMappedFailure = thrown(JsonApiValidationException)
    generatorMappedFailure.ruleCode() == ValidationRuleCode.FULL_LINKAGE_VIOLATION
  }

  def "output is fully visible in caller OutputStream and Writer immediately after writing without an explicit flush"() {
    given:
    def mapper = JsonMapper.builder().build()
    def resource = new ResourceObject(
        'articles',
        '1',
        null,
        Attributes.ofAttributes(['title': 'JSON:API paints my bikeshed!']),
        null,
        null,
        null,
        [:])
    def document = JsonApiDocument.withData(new DocumentData.SingleResource(resource))
    def writer = JsonApiJackson3.writer(mapper, ValidationContext.defaults())
    def expected = mapper.readTree(
        '{"data":{"type":"articles","id":"1","attributes":{"title":"JSON:API paints my bikeshed!"}}}')
    def bytesOut = new ByteArrayOutputStream()
    def charsOut = new StringWriter()

    when:
    writer.writeValue(bytesOut, document)
    writer.writeValue(charsOut, document)

    then:
    mapper.readTree(bytesOut.toByteArray()) == expected
    mapper.readTree(charsOut.toString()) == expected
  }

  def "non-closing OutputStream delegates bulk writes to the caller sink"() {
    given:
    def mapper = JsonMapper.builder().build()
    def writer = JsonApiJackson3.writer(mapper, ValidationContext.defaults())
    def out = new BulkOnlyOutputStream()

    when:
    writer.writeValue(out, JsonApiDocument.withMeta(Meta.of([count: 2])))

    then:
    out.bulkWriteCount() > 0
    mapper.readTree(out.bytes()) == mapper.readTree('{"meta":{"count":2}}')
  }

  def "writer preserves the I/O cause and leaves caller-owned sinks open"() {
    given:
    def writer = JsonApiJackson3.writer(JsonMapper.builder().build(), ValidationContext.defaults())
    def document = JsonApiDocument.withMeta(Meta.of([count: 1]))
    def stream = new FailingCloseTrackingOutputStream()
    def chars = new FailingCloseTrackingWriter()

    when:
    writer.writeValue(stream, document)

    then:
    def streamFailure = thrown(UncheckedIOException)
    streamFailure.cause.is(stream.failure)
    !streamFailure.message.contains('private')
    !stream.closed

    when:
    writer.writeValue(chars, document)

    then:
    def charsFailure = thrown(UncheckedIOException)
    charsFailure.cause.is(chars.failure)
    !charsFailure.message.contains('private')
    !chars.closed
  }

  def "writes from a Jackson output decorator follow the same I/O contract"() {
    given:
    def decorator = [decorate: { IOContext context, sink ->
        sink.write(prefix)
        return sink
      }] as OutputDecorator
    def factory = JsonFactory.builder().outputDecorator(decorator).build()
    def mapper = JsonMapper.builder(factory).disable(StreamWriteFeature.AUTO_CLOSE_TARGET).build()
    def writer = JsonApiJackson3.writer(mapper)
    def document = JsonApiDocument.withMeta(Meta.of([count: 1]))

    when:
    writer.writeValue(healthy, document)

    then:
    healthy.toString() == ' {"meta":{"count":1}}'

    when:
    writer.writeValue(failing, document)

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause.is(failing.failure)
    !failing.closed

    where:
    prefix | healthy                     | failing
    32     | new ByteArrayOutputStream() | new FailingCloseTrackingOutputStream()
    32     | new StringWriter()          | new FailingCloseTrackingWriter()
    ' '    | new StringWriter()          | new FailingCloseTrackingWriter()
  }

  def "a successful decorator retry leaves a later flush failure visible to the caller"() {
    given:
    UncheckedIOException recovered
    def decorator = [decorate: { IOContext context, output ->
        try {
          output.write(32)
        } catch (UncheckedIOException failure) {
          recovered = failure
          sink.failWrite = false
          output.write(32)
        }
        return output
      }] as OutputDecorator
    def factory = JsonFactory.builder().outputDecorator(decorator).build()
    def writer = flushingWriter(JsonMapper.builder(factory))
    def document = JsonApiDocument.withMeta(Meta.of([count: 1]))

    when:
    writer.writeValue(sink, document)

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause.is(sink.flushFailure)
    recovered.cause.is(sink.failure)
    recovered.suppressed.length == 0
    !sink.closed

    where:
    sink << [
      new FailingCloseTrackingOutputStream(),
      new FailingCloseTrackingWriter()
    ]
  }

  def "a serializer's own I/O failure propagates unchanged when the output stream is healthy"() {
    given:
    def mapper = JsonMapper.builder().addMixIn(JsonApiDocument, DocumentMixIn).build()
    def api = JsonApiJackson3.jsonApi(mapper)
    def document = JsonApiDocument.withMeta(Meta.of([count: 1]))

    when:
    api.documents().write(document, new ByteArrayOutputStream())

    then:
    def exception = thrown(JacksonIOException)
    exception.cause.message == 'serializer failure'
  }

  def "a flush failure during generator cleanup is suppressed on the original write failure"() {
    given:
    def writer = flushingWriter()
    // Small documents stay buffered until close. Large ones fail during serialization.
    def document = JsonApiDocument.withMeta(Meta.of([title: 'x' * titleLength]))

    when:
    writer.writeValue(sink, document)

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause.is(sink.failure)
    exception.suppressed.length == 1
    exception.suppressed[0] instanceof UncheckedIOException
    exception.suppressed[0].cause.is(sink.flushFailure)
    !sink.closed

    where:
    titleLength | sink
    1           | new FailingCloseTrackingOutputStream()
    1           | new FailingCloseTrackingWriter()
    100_000     | new FailingCloseTrackingOutputStream()
    100_000     | new FailingCloseTrackingWriter()
  }

  def "a flush failure after a successful write keeps its original cause"() {
    given:
    def document = JsonApiDocument.withMeta(Meta.of([count: 1]))

    when:
    flushingWriter().writeValue(sink, document)

    then:
    def exception = thrown(UncheckedIOException)
    exception.cause.is(sink.flushFailure)
    !exception.message.contains('private')
    !sink.closed

    where:
    sink << [
      new FailingCloseTrackingOutputStream(failWrite: false),
      new FailingCloseTrackingWriter(failWrite: false)
    ]
  }

  def "writer leaves a caller-created JsonGenerator open for the caller to close"() {
    given:
    def mapper = JsonMapper.builder().build()
    def resource = new ResourceObject(
        'articles',
        '1',
        null,
        Attributes.ofAttributes(['title': 'JSON:API paints my bikeshed!']),
        null,
        null,
        null,
        [:])
    def document = JsonApiDocument.withData(new DocumentData.SingleResource(resource))
    def writer = JsonApiJackson3.writer(mapper, ValidationContext.defaults())
    def sink = new ByteArrayOutputStream()
    def generator = writer.mapper().createGenerator(sink)

    when:
    writer.writeValue(generator, document)

    then:
    !generator.isClosed()

    when:
    generator.close()

    then:
    mapper.readTree(sink.toByteArray()) == mapper.readTree(
        '{"data":{"type":"articles","id":"1","attributes":{"title":"JSON:API paints my bikeshed!"}}}')
  }

  private static JsonApiDocumentWriter flushingWriter(JsonMapper.Builder builder = JsonMapper.builder()) {
    def mapper = builder
        .disable(StreamWriteFeature.AUTO_CLOSE_TARGET)
        .enable(StreamWriteFeature.FLUSH_PASSED_TO_STREAM)
        .build()
    return JsonApiJackson3.writer(mapper)
  }

  @JsonSerialize(using = FailingDocumentSerializer)
  private abstract static class DocumentMixIn {}

  static class FailingDocumentSerializer extends ValueSerializer<JsonApiDocument> {
    @Override
    void serialize(JsonApiDocument document, JsonGenerator generator, SerializationContext context) {
      throw JacksonIOException.construct(new IOException('serializer failure'))
    }
  }

  private static final class BulkOnlyOutputStream extends OutputStream {
    private final ByteArrayOutputStream delegate = new ByteArrayOutputStream()
    private int bulkWriteCount

    @Override
    void write(int value) {
      throw new AssertionError('Expected bulk write delegation')
    }

    @Override
    void write(byte[] source, int offset, int length) {
      bulkWriteCount++
      delegate.write(source, offset, length)
    }

    int bulkWriteCount() {
      return bulkWriteCount
    }

    byte[] bytes() {
      return delegate.toByteArray()
    }
  }

  private static final class FailingCloseTrackingOutputStream extends OutputStream {
    final IOException failure = new IOException('private sink detail')
    final IOException flushFailure = new IOException('private flush detail')
    boolean failWrite = true
    boolean closed

    @Override
    void write(int value) throws IOException {
      if (failWrite) {
        throw failure
      }
    }

    @Override
    void write(byte[] source, int offset, int length) throws IOException {
      if (failWrite) {
        throw failure
      }
    }

    @Override
    void flush() throws IOException {
      throw flushFailure
    }

    @Override
    void close() {
      closed = true
    }
  }

  private static final class FailingCloseTrackingWriter extends Writer {
    final IOException failure = new IOException('private sink detail')
    final IOException flushFailure = new IOException('private flush detail')
    boolean failWrite = true
    boolean closed

    @Override
    void write(char[] source, int offset, int length) throws IOException {
      if (failWrite) {
        throw failure
      }
    }

    @Override
    void flush() throws IOException {
      throw flushFailure
    }

    @Override
    void close() {
      closed = true
    }
  }
}
