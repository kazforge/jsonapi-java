/**
 * Runtime-visible annotations for mapping Java types and properties to JSON:API resources.
 *
 * <p>Declare the resource type with {@link JsonApiResource}. On its properties, use {@link
 * JsonApiId} or {@link JsonApiLocalId} for identity, {@link JsonApiAttribute} or {@link
 * JsonApiRelationship} for resource fields, and {@link JsonApiMeta} or {@link
 * JsonApiRelationshipMeta} for metadata. A property can have at most one role. The adapter skips
 * unclassified properties except for the {@linkplain JsonApiId conventional id property}.
 *
 * <p>The configured Jackson mapper discovers logical properties and handles visibility, naming,
 * mix-ins, creators, and value conversion. Role annotations leave ignored properties hidden.
 * Attributes and relationships use Jackson's external property names. The adapter validates these
 * names when building a mapping and rejects collisions between attributes and relationships or
 * within either group.
 *
 * <p>Put property role annotations on fields, getters, setters, creator parameters, or record
 * components that Jackson exposes as properties. Occurrences on members of the same logical
 * property count together, including annotations Java propagates from a record component. {@link
 * JsonApiResource} targets type declarations, which Java permits on classes, records, interfaces,
 * enums, and annotation types. The adapter determines which annotated types can actually be mapped.
 *
 * <p>None of the annotations use {@link java.lang.annotation.Inherited}. For the separate rules for
 * declaring an application-owned wrapper for typed PATCH, see {@link JsonApiPatchPresence}.
 */
@NullMarked
package com.kazforge.jsonapi.annotation;

import org.jspecify.annotations.NullMarked;
