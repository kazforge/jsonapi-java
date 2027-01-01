/**
 * Maps between JSON:API resources and Java objects using the configured Jackson 3 mapper.
 *
 * <p>Start with the entry point for the operation:
 *
 * <ul>
 *   <li>Mapping definitions: {@link MappingDefinitionCache}.
 *   <li>Writes and compound inclusion: {@link DomainResourceWriter} and {@link
 *       CompoundInclusionEngine}.
 *   <li>Flat reads and typed envelopes: {@link DomainResourceBinder} and {@link
 *       TypedEnvelopeBinder}.
 *   <li>Command and typed PATCH: {@link DomainPatchBinder} and {@link DomainPatchDtoBinder}.
 *   <li>Source pointers after binding: {@link BindingSources}.
 * </ul>
 *
 * <p>The mapping classes stay in one package so they can share package-private helpers. The
 * separate {@code internal.codec} package reads and writes JSON tokens.
 *
 * <p>The adapter runtime uses this package's public classes to assemble its operations. Supported
 * API signatures do not expose these internal types.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.NullMarked;
