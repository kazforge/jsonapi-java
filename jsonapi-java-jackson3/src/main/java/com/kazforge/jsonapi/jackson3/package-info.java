/**
 * Jackson 3 implementation of the major-neutral Level-1 JSON:API application contract and its
 * advanced document, mapping, typed-envelope, and PATCH capabilities.
 *
 * <p>Ordinary applications obtain an immutable, thread-safe {@link Jackson3JsonApi} from {@link
 * JsonApiJackson3#jsonApi(tools.jackson.databind.json.JsonMapper)}, or from {@link
 * JsonApiJackson3#builder} to configure application-lifetime identifier conversion, {@link
 * com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper linkage mapping}, representation
 * policy, decoration, or a resource-write {@code jsonapi.version} default. {@link JsonApiJackson3}
 * also creates the lower-level readers, writers, mappers, binders, typed-envelope readers, and
 * PATCH readers for advanced control.
 *
 * <p>Every entry point starts from a caller-configured {@link
 * tools.jackson.databind.json.JsonMapper} and never mutates it. Configured Jackson remains
 * authoritative for property discovery, external names, and value conversion; JSON:API annotations
 * assign semantic roles.
 *
 * <p>Overloads that accept an {@link java.io.InputStream}, {@link java.io.OutputStream}, or {@link
 * java.io.Writer} leave it open. If the stream or writer throws an {@link java.io.IOException}, the
 * adapter throws {@link java.io.UncheckedIOException} with the original exception as its cause.
 * This translation does not apply to caller-supplied parsers or generators. Malformed JSON raises
 * {@link com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException}.
 *
 * <p>Shared document, mapping, representation, PATCH, and diagnostic contracts live in {@link
 * com.kazforge.jsonapi}.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3;

import org.jspecify.annotations.NullMarked;
