package com.kazforge.jsonapi.jackson3;

import com.kazforge.jsonapi.core.aggregate.JsonApiDocumentValidator;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.validation.JsonApiValidationException;
import com.kazforge.jsonapi.diagnostic.CodecFailureCategory;
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException;
import com.kazforge.jsonapi.diagnostic.SourceLocation;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.jackson3.internal.codec.JsonApiWireReader;
import com.kazforge.jsonapi.jackson3.internal.codec.ReadLocationIndex;
import com.kazforge.jsonapi.jackson3.internal.codec.ReadLocations;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads and validates a JSON:API document using a {@link DocumentReadContext}. Use {@link
 * JsonApiJackson3#reader(JsonMapper, DocumentReadContext)} to choose how to interpret primary data
 * and which validation rules apply.
 *
 * <p>The reader checks individual values as it decodes them and validates the whole document before
 * returning it. It skips unknown structural members according to the validation policy. Standard
 * members, recognized extensions, allowed profile members, and {@code @} members are still decoded
 * and validated. This read policy leaves validation of directly constructed models and writer
 * output strict.
 *
 * <p>Malformed JSON, unexpected tokens, and validation failures raise {@link
 * JsonApiDocumentReadException}. The string, byte array, and stream overloads require end-of-input
 * after the document and close the parser they create.
 */
public final class JsonApiDocumentReader {

  private static final String STREAM_READ_FAILURE = "Failed to read JSON:API input stream";

  private final JsonMapper mapper;
  private final DocumentReadContext context;
  private final JsonApiDocumentValidator validator = new JsonApiDocumentValidator();

  JsonApiDocumentReader(JsonMapper mapper, DocumentReadContext context) {
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.context = Objects.requireNonNull(context, "context");
  }

  /** Read context bound to this reader. */
  public DocumentReadContext context() {
    return context;
  }

  /** Configured mapper supplied to this reader for token-driven parsing. */
  JsonMapper mapper() {
    return mapper;
  }

  /** Reads and validates one JSON:API document from JSON text. */
  public JsonApiDocument readValue(String json) {
    Objects.requireNonNull(json, "json");
    try (JsonParser parser = mapper.createParser(json)) {
      return readAndValidate(parser, true);
    } catch (JacksonException ex) {
      throw wrapJackson(ex);
    }
  }

  /** Reads and validates one JSON:API document from UTF-8 JSON bytes. */
  public JsonApiDocument readValue(byte[] utf8Json) {
    Objects.requireNonNull(utf8Json, "utf8Json");
    try (JsonParser parser = mapper.createParser(utf8Json)) {
      return readAndValidate(parser, true);
    } catch (JacksonException ex) {
      throw wrapJackson(ex);
    }
  }

  /**
   * Reads a document from a UTF-8 stream and leaves the stream open.
   *
   * @throws UncheckedIOException if the stream throws an {@link IOException}, including while
   *     checking for trailing content
   */
  public JsonApiDocument readValue(InputStream utf8Stream) {
    Objects.requireNonNull(utf8Stream, "utf8Stream");
    try (JsonParser parser = mapper.createParser(nonClosing(utf8Stream))) {
      return readAndValidate(parser, true);
    } catch (JacksonException ex) {
      throw wrapJackson(ex);
    }
  }

  /**
   * Reads one document from a caller-owned parser. Starts at the current object or array start
   * token, or advances once if the parser is elsewhere, including before the first token or at the
   * end of a previous document. On success the parser is left at the document's end token. The
   * parser stays open so the caller can read subsequent root values.
   */
  public JsonApiDocument readValue(JsonParser parser) {
    Objects.requireNonNull(parser, "parser");
    try {
      return readAndValidate(parser, false);
    } catch (JacksonException ex) {
      throw wrapJackson(ex);
    }
  }

  private JsonApiDocument readAndValidate(JsonParser parser, boolean requireEof) {
    ReadLocationIndex locations = new ReadLocationIndex();
    JsonApiDocument document;
    try {
      ensureCurrentToken(parser);
      document =
          JsonApiWireReader.readDocument(
              parser, context.primaryDataKind(), context.validationContext(), locations);
    } catch (JsonApiValidationException ex) {
      throw wrapValidation(CodecFailureCategory.LOCAL_VALIDATION, ex, locations, parser);
    } catch (JacksonException ex) {
      throw wrapJackson(ex, parser);
    }
    try {
      validator.validate(document, context.validationContext());
    } catch (JsonApiValidationException ex) {
      throw wrapValidation(CodecFailureCategory.AGGREGATE_VALIDATION, ex, locations, parser);
    }
    if (requireEof) {
      try {
        requireEndOfInput(parser);
      } catch (JacksonException ex) {
        throw wrapJackson(ex, parser);
      }
    }
    return document;
  }

  private static void ensureCurrentToken(JsonParser parser) {
    JsonToken token = parser.currentToken();
    // After a prior root value, the parser rests on that value's last token.
    if (token != JsonToken.START_OBJECT && token != JsonToken.START_ARRAY) {
      token = parser.nextToken();
      if (token == null) {
        throw new JsonApiDocumentReadException(
            CodecFailureCategory.MALFORMED_JSON,
            "",
            ReadLocations.current(parser),
            "Expected a JSON:API document object");
      }
    }
  }

  private static void requireEndOfInput(JsonParser parser) {
    JsonToken trailing = parser.nextToken();
    if (trailing != null) {
      throw new JsonApiDocumentReadException(
          CodecFailureCategory.UNEXPECTED_TOKEN,
          "",
          ReadLocations.token(parser),
          "Trailing content after JSON:API document");
    }
  }

  private static JsonApiDocumentReadException wrapValidation(
      CodecFailureCategory category,
      JsonApiValidationException ex,
      ReadLocationIndex locations,
      JsonParser parser) {
    SourceLocation location = locations.resolve(ex.jsonPointer());
    if (!location.isKnown() && category == CodecFailureCategory.LOCAL_VALIDATION) {
      location = ReadLocations.current(parser);
    }
    String message =
        category == CodecFailureCategory.AGGREGATE_VALIDATION
            ? "Aggregate validation failed"
            : "Local validation failed";
    // Do not attach the raw cause: core/Jackson messages may contain payload-derived values.
    return new JsonApiDocumentReadException(
        category, ex.jsonPointer(), location, ex.ruleCode(), message);
  }

  private static JsonApiDocumentReadException wrapJackson(JacksonException ex) {
    return new JsonApiDocumentReadException(
        CodecFailureCategory.MALFORMED_JSON,
        "",
        ReadLocations.from(ex.getLocation()),
        "Malformed JSON");
  }

  private static JsonApiDocumentReadException wrapJackson(JacksonException ex, JsonParser parser) {
    return new JsonApiDocumentReadException(
        CodecFailureCategory.MALFORMED_JSON,
        "",
        ReadLocations.fromOrCurrent(ex.getLocation(), parser),
        "Malformed JSON");
  }

  private static InputStream nonClosing(InputStream delegate) {
    // Jackson also wraps some encoding errors as I/O failures. Translate only failures from the
    // stream.
    return new FilterInputStream(delegate) {
      @Override
      public int read() {
        try {
          return super.read();
        } catch (IOException ex) {
          throw new UncheckedIOException(STREAM_READ_FAILURE, ex);
        }
      }

      @Override
      public int read(byte[] buffer, int offset, int length) {
        try {
          return super.read(buffer, offset, length);
        } catch (IOException ex) {
          throw new UncheckedIOException(STREAM_READ_FAILURE, ex);
        }
      }

      @Override
      public void close() {
        // Caller owns the underlying stream.
      }
    };
  }
}
