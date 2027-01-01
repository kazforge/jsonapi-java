package com.kazforge.jsonapi.api;

import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.mapping.BoundResource;
import com.kazforge.jsonapi.patch.PatchCommand;
import java.io.InputStream;
import java.lang.reflect.Type;

/**
 * Binds resource update requests to PATCH DTOs or {@link PatchCommand} values.
 *
 * <p>{@code read} methods decode and validate the input as an update request before binding. Supply
 * an already validated update document to the {@code bind} methods, which skip parsing and
 * validation. Both paths use the supplied type without a registry and bind without resolving {@code
 * included}.
 *
 * <p>Use {@code readPatch} or {@code bindPatch} for typed DTOs. Java null denotes omission for
 * ordinary reference attributes, which reject explicit JSON null. Use {@link
 * com.kazforge.jsonapi.patch.PatchPresence} or a supported presence wrapper to accept explicit null
 * and distinguish it from omission. Relationships and meta require presence wrappers. Use {@code
 * readCommand} or {@code bindCommand} to get an explicit list of supplied changes. The application
 * decides whether and how to apply the requested changes.
 *
 * <p>The optional {@code WithSources} methods return the same DTO with request-local {@linkplain
 * BoundResource source lookup}. Atomic replacement and recursive presence rules are the same as for
 * DTO-only binding. The defaults throw {@link UnsupportedOperationException}.
 */
public interface JsonApiPatches {

  /** Reads an update request into the given PATCH DTO type. */
  <T> T readPatch(String json, Class<T> dtoType);

  /** Reads an update request into a PATCH DTO from a caller-owned stream. */
  <T> T readPatch(InputStream json, Class<T> dtoType);

  /** Reads an update request into a PATCH DTO using its full generic type. */
  Object readPatch(String json, Type dtoType);

  /** Reads an update request into a generic PATCH DTO from a caller-owned stream. */
  Object readPatch(InputStream json, Type dtoType);

  /** Reads a PATCH DTO with source lookup. */
  default <T> BoundResource<T> readPatchWithSources(String json, Class<T> dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Reads a PATCH DTO with source lookup from a caller-owned stream. */
  default <T> BoundResource<T> readPatchWithSources(InputStream json, Class<T> dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Reads a PATCH DTO with source lookup using its full generic type. */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readPatchWithSources(String json, Type dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Reads a generic PATCH DTO with source lookup from a caller-owned stream. */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> readPatchWithSources(InputStream json, Type dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Reads an update request as a command containing only supplied changes. */
  <T> PatchCommand<T> readCommand(String json, Class<T> resourceType);

  /** Reads a PATCH command from a caller-owned stream. */
  <T> PatchCommand<T> readCommand(InputStream json, Class<T> resourceType);

  /** Reads a PATCH command using the full generic resource type. */
  @SuppressWarnings("java:S1452")
  PatchCommand<?> readCommand(String json, Type resourceType);

  /** Reads a generic PATCH command from a caller-owned stream. */
  @SuppressWarnings("java:S1452")
  PatchCommand<?> readCommand(InputStream json, Type resourceType);

  /** Binds an already validated update document to a PATCH DTO. */
  <T> T bindPatch(JsonApiDocument document, Class<T> dtoType);

  /** Binds an already validated update document to a PATCH DTO using its full generic type. */
  Object bindPatch(JsonApiDocument document, Type dtoType);

  /** Binds an already validated update document to a PATCH DTO with source lookup. */
  default <T> BoundResource<T> bindPatchWithSources(JsonApiDocument document, Class<T> dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Binds an already validated update document to a generic PATCH DTO with source lookup. */
  @SuppressWarnings("java:S1452")
  default BoundResource<?> bindPatchWithSources(JsonApiDocument document, Type dtoType) {
    throw new UnsupportedOperationException("PATCH binding source attribution is not supported");
  }

  /** Binds an already validated update document to a PATCH command. */
  <T> PatchCommand<T> bindCommand(JsonApiDocument document, Class<T> resourceType);

  /**
   * Binds an already validated update document to a PATCH command using the full generic resource
   * type.
   */
  @SuppressWarnings("java:S1452")
  PatchCommand<?> bindCommand(JsonApiDocument document, Type resourceType);
}
