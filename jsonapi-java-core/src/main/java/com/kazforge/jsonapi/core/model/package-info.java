/**
 * Immutable JSON:API v1.1 document values. Constructors check rules within each value and take
 * immutable snapshots of input collections, including nested maps and lists in open JSON values.
 *
 * <p>For nullable record components, Java {@code null} omits the corresponding member. Present
 * empty objects and arrays stay present. {@link com.kazforge.jsonapi.core.model.DocumentData} and
 * {@link com.kazforge.jsonapi.core.model.RelationshipData} describe the explicit JSON-null forms. A
 * null entry in a map that accepts null values represents an explicit JSON null.
 *
 * <p>Additional-member maps preserve extension and {@code @} members alongside the standard
 * members. Run whole-document validation separately for rules that depend on the document or on
 * caller policy.
 */
@NullMarked
package com.kazforge.jsonapi.core.model;

import org.jspecify.annotations.NullMarked;
