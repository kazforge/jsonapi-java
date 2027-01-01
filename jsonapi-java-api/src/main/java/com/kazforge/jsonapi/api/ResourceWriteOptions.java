package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.document.DocumentEnvelope;
import com.kazforge.jsonapi.representation.RepresentationSelection;
import java.util.Objects;

/**
 * Top-level document members and representation selection for one resource write.
 *
 * <p>A supplied {@code jsonapi} object in the {@link DocumentEnvelope} overrides the runtime's
 * document default. A null {@code jsonapi} component leaves that default in effect.
 *
 * <p>All writes inherit the runtime's representation policy. Pass a {@link RepresentationSelection}
 * to request inclusion or sparse fieldsets. Per-call policy overrides are available through the
 * advanced adapter API.
 */
public record ResourceWriteOptions(DocumentEnvelope envelope, RepresentationSelection selection) {

  public ResourceWriteOptions {
    Objects.requireNonNull(envelope, "envelope");
    Objects.requireNonNull(selection, "selection");
  }

  /** Returns options with no envelope members and no selection. */
  public static ResourceWriteOptions defaults() {
    return new ResourceWriteOptions(DocumentEnvelope.empty(), RepresentationSelection.none());
  }

  /** Returns options with the given envelope and this selection. */
  public ResourceWriteOptions withEnvelope(DocumentEnvelope envelope) {
    return new ResourceWriteOptions(envelope, selection);
  }

  /** Returns options with the given selection and this envelope. */
  public ResourceWriteOptions withSelection(RepresentationSelection selection) {
    return new ResourceWriteOptions(envelope, selection);
  }
}
