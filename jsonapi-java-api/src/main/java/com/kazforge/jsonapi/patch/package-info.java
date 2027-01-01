/**
 * Presence and requested changes for resource PATCH.
 *
 * <p>Use {@link com.kazforge.jsonapi.patch.PatchPresence} in typed DTOs or inspect the supplied
 * changes in a {@link com.kazforge.jsonapi.patch.PatchCommand}. A {@link
 * com.kazforge.jsonapi.patch.StructuredPatch} preserves the supplied nested members of a
 * traversable attribute or meta object. Lists, sets, arrays, maps, and relationships remain whole
 * replacements.
 *
 * <p>The application owns authorization, conflict handling, persistence, and mutation.
 */
@NullMarked
package com.kazforge.jsonapi.patch;

import org.jspecify.annotations.NullMarked;
