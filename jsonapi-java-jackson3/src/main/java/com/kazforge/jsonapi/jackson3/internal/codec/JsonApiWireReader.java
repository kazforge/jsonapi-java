package com.kazforge.jsonapi.jackson3.internal.codec;

import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.document.PrimaryDataKind;
import tools.jackson.core.JsonParser;

/**
 * Decodes the JSON:API document at the current token into core model values. The public reader runs
 * aggregate validation after decoding. Structural readers apply the {@link ValidationContext} when
 * deciding which additional members to retain.
 */
public final class JsonApiWireReader {

  private JsonApiWireReader() {}

  public static JsonApiDocument readDocument(
      JsonParser parser,
      PrimaryDataKind primaryDataKind,
      ValidationContext validationContext,
      ReadLocationIndex locations) {
    return DocumentWireReader.readDocument(parser, primaryDataKind, validationContext, locations);
  }
}
