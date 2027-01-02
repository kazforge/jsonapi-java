/**
 * Parses JSON:API query parameters for use by an application or HTTP adapter.
 *
 * <p>A {@link com.kazforge.jsonapi.query.JsonApiQuery} describes what the client requested. Even
 * after parsing with an allow-list, the application still authorizes the request, applies
 * representation policy, interprets filters and pagination, maps sort fields to query ordering,
 * executes queries, and chooses HTTP responses.
 *
 * @see com.kazforge.jsonapi.query.JsonApiQueryParser
 */
@NullMarked
package com.kazforge.jsonapi.query;

import org.jspecify.annotations.NullMarked;
