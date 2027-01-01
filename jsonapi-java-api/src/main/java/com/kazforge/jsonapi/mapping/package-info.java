/**
 * Values and configuration for mapping between Java resources and JSON:API documents.
 *
 * <p>JSON:API mapping roles select protocol locations while the adapter's property configuration
 * controls how Java properties bind. Identifier converters, resource-type registrations, and
 * decorators are supplied when configuring the mapper or reader.
 *
 * <p>{@link com.kazforge.jsonapi.mapping.MappedDocument} carries sparse-fieldset linkage
 * information from mapping to write validation. {@link com.kazforge.jsonapi.mapping.DomainData} and
 * {@link com.kazforge.jsonapi.mapping.IncludedResources} preserve document shape and wire order for
 * heterogeneous results. {@link com.kazforge.jsonapi.mapping.RelationshipLinkage} carries meta for
 * one relationship identifier occurrence. {@link com.kazforge.jsonapi.mapping.ResourceReference}
 * can hold a typed persistent ID or an available resource.
 *
 * <p>For source lookup after a successful bind, see {@link
 * com.kazforge.jsonapi.mapping.BoundResource} and {@link
 * com.kazforge.jsonapi.mapping.BindingSource}.
 */
@NullMarked
package com.kazforge.jsonapi.mapping;

import org.jspecify.annotations.NullMarked;
