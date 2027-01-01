/**
 * JSON:API mapping orchestration and configured Jackson 3 binding mechanics.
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
 *   <li>Successful-binding source attribution: {@link BindingSources}.
 * </ul>
 *
 * <p>Mapping collaborators share package-private access. The sibling {@code internal.codec} package
 * handles wire tokens independently of mapping.
 *
 * <p>This package is internal. Public classes let the runtime assemble capabilities and must stay
 * out of supported API signatures.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.NullMarked;
