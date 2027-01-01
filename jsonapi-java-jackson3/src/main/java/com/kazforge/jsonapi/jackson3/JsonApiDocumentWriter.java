package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.aggregate.JsonApiDocumentValidator;
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.mapping.MappedDocument;
import java.io.FilterOutputStream;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes JSON:API v1.1 documents with deterministic member order. Create a writer with {@link
 * JsonApiJackson3#writer(JsonMapper, ValidationContext)} to select validation rules.
 *
 * <p>The writer validates the whole document before writing any output. For a {@link
 * MappedDocument}, it adds the mapping's sparse-fieldset linkage exemptions to any already in the
 * validation context and preserves every other setting. An empty set of mapped exemptions uses the
 * bound context as supplied.
 *
 * <p>Stream and writer overloads close the generator they create and leave the sink open. The
 * caller manages the sink's buffering and flushing lifecycle. An {@link IOException} from the sink
 * becomes an {@link UncheckedIOException} with the original exception as its cause. Other Jackson
 * serialization failures propagate unchanged.
 */
public final class JsonApiDocumentWriter {

  private static final String DOCUMENT_PARAM = "document";
  private static final String MAPPED_PARAM = "mapped";
  private static final String STREAM_WRITE_FAILURE = "Failed to write JSON:API document";

  private final JsonMapper mapper;
  private final ValidationContext context;
  private final JsonApiDocumentValidator validator = new JsonApiDocumentValidator();

  JsonApiDocumentWriter(JsonMapper mapper, ValidationContext context) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.context = Objects.requireNonNull(context, "context");
  }

  /** Validation context bound to this writer (before mapped-document provenance composition). */
  public ValidationContext context() {
    return context;
  }

  /** Codec-configured mapper used for emission (derived; not the caller's original mapper). */
  JsonMapper mapper() {
    return mapper;
  }

  /** Validates a plain document against the bound context, then returns its JSON string. */
  public String writeValueAsString(JsonApiDocument document) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    validator.validate(document, context);
    return mapper.writeValueAsString(document);
  }

  /** Validates a plain document against the bound context, then returns its UTF-8 JSON bytes. */
  public byte[] writeValueAsBytes(JsonApiDocument document) {
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    validator.validate(document, context);
    return mapper.writeValueAsBytes(document);
  }

  /** Writes UTF-8 JSON to the given stream. */
  public void writeValue(OutputStream out, JsonApiDocument document) {
    Objects.requireNonNull(out, "out");
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    validator.validate(document, context);
    mapper.writeValue(nonClosing(out), document);
  }

  /** Writes JSON to the given writer. */
  public void writeValue(Writer out, JsonApiDocument document) {
    Objects.requireNonNull(out, "out");
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    validator.validate(document, context);
    mapper.writeValue(nonClosing(out), document);
  }

  /** Writes through the given generator, which the caller closes. */
  public void writeValue(JsonGenerator generator, JsonApiDocument document) {
    Objects.requireNonNull(generator, "generator");
    Objects.requireNonNull(document, DOCUMENT_PARAM);
    validator.validate(document, context);
    mapper.writeValue(generator, document);
  }

  /** Returns the mapped document as JSON text. */
  public String writeValueAsString(MappedDocument mapped) {
    return mapper.writeValueAsString(validatedDocument(mapped));
  }

  /** Returns the mapped document as UTF-8 JSON bytes. */
  public byte[] writeValueAsBytes(MappedDocument mapped) {
    return mapper.writeValueAsBytes(validatedDocument(mapped));
  }

  /**
   * Writes a mapped document. See {@link #writeValue(OutputStream, JsonApiDocument)} for the output
   * contract.
   */
  public void writeValue(OutputStream out, MappedDocument mapped) {
    Objects.requireNonNull(out, "out");
    mapper.writeValue(nonClosing(out), validatedDocument(mapped));
  }

  /**
   * Writes a mapped document. See {@link #writeValue(Writer, JsonApiDocument)} for the output
   * contract.
   */
  public void writeValue(Writer out, MappedDocument mapped) {
    Objects.requireNonNull(out, "out");
    mapper.writeValue(nonClosing(out), validatedDocument(mapped));
  }

  /**
   * Writes a mapped document. See {@link #writeValue(JsonGenerator, JsonApiDocument)} for the
   * output contract.
   */
  public void writeValue(JsonGenerator generator, MappedDocument mapped) {
    Objects.requireNonNull(generator, "generator");
    mapper.writeValue(generator, validatedDocument(mapped));
  }

  /** Merges the mapped exemptions with existing exemptions so neither source loses its entries. */
  private JsonApiDocument validatedDocument(MappedDocument mapped) {
    Objects.requireNonNull(mapped, MAPPED_PARAM);
    Set<ResourceIdentity> mappedExemptions = mapped.sparseFieldsetLinkageExemptions();
    ValidationContext effective =
        mappedExemptions.isEmpty() ? context : mergedContext(mappedExemptions);
    validator.validate(mapped.document(), effective);
    return mapped.document();
  }

  private ValidationContext mergedContext(Set<ResourceIdentity> mappedExemptions) {
    Set<ResourceIdentity> exemptions = new HashSet<>(context.sparseFieldsetLinkageExemptions());
    exemptions.addAll(mappedExemptions);
    return context.withSparseFieldsetLinkageExemptions(exemptions);
  }

  /**
   * Wraps a caller-owned stream so Jackson's generator close cannot propagate to it. Mirrors the
   * reader's non-closing input handling: the caller owns the underlying sink.
   */
  private static OutputStream nonClosing(OutputStream delegate) {
    return new FilterOutputStream(delegate) {
      private @Nullable UncheckedIOException writeFailure;

      @Override
      public void write(int value) {
        try {
          out.write(value);
          writeFailure = null;
        } catch (IOException ex) {
          writeFailure = new UncheckedIOException(STREAM_WRITE_FAILURE, ex);
          throw writeFailure;
        }
      }

      @Override
      public void write(byte[] source, int offset, int length) {
        try {
          out.write(source, offset, length);
          writeFailure = null;
        } catch (IOException ex) {
          writeFailure = new UncheckedIOException(STREAM_WRITE_FAILURE, ex);
          throw writeFailure;
        }
      }

      @Override
      public void flush() {
        flushSink(out, writeFailure);
      }

      @Override
      public void close() {
        // Caller owns the underlying stream.
      }
    };
  }

  /**
   * Wraps a caller-owned writer so Jackson's generator close cannot propagate to it. Mirrors the
   * reader's non-closing input handling: the caller owns the underlying sink.
   */
  private static Writer nonClosing(Writer delegate) {
    // Writer routes single characters and strings through the same bulk write.
    return new Writer(delegate) {
      private @Nullable UncheckedIOException writeFailure;

      @Override
      public void write(char[] source, int offset, int length) {
        try {
          delegate.write(source, offset, length);
          writeFailure = null;
        } catch (IOException ex) {
          writeFailure = new UncheckedIOException(STREAM_WRITE_FAILURE, ex);
          throw writeFailure;
        }
      }

      @Override
      public void flush() {
        flushSink(delegate, writeFailure);
      }

      @Override
      public void close() {
        // Caller owns the underlying writer.
      }
    };
  }

  private static void flushSink(Flushable sink, @Nullable UncheckedIOException writeFailure) {
    try {
      sink.flush();
    } catch (IOException ex) {
      UncheckedIOException flushFailure = new UncheckedIOException(STREAM_WRITE_FAILURE, ex);
      if (writeFailure == null) {
        throw flushFailure;
      }
      // Jackson can flush during close before it rethrows a failed buffered write.
      writeFailure.addSuppressed(flushFailure);
    }
  }
}
