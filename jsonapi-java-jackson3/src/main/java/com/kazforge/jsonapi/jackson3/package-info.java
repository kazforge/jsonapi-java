/**
 * Jackson 3 support for JSON:API documents, resources, relationships, and PATCH requests. Start
 * with {@link JsonApiJackson3} to configure the application runtime or use its individual readers,
 * writers, and mappers.
 *
 * <p>Configured Jackson determines which properties are visible, their external names, and how
 * values are converted, including the effects of mix-ins, creators, and modules. JSON:API
 * annotations assign roles to those properties. Unannotated properties are skipped except for the
 * conventional identifier with the Jackson external name {@code id}. The {@code id} and {@code lid}
 * roles are independent and never substitute for each other.
 *
 * <p>Stream and writer overloads leave the supplied input or output open. An {@link
 * java.io.IOException} from the stream or writer becomes an {@link java.io.UncheckedIOException}
 * with the original exception as its cause. Caller-supplied parsers and generators have their own
 * contracts in {@link JsonApiDocumentReader} and {@link JsonApiDocumentWriter}.
 *
 * <p>See {@link com.kazforge.jsonapi} for shared document, mapping, representation, PATCH, and
 * diagnostic contracts.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3;

import org.jspecify.annotations.NullMarked;
