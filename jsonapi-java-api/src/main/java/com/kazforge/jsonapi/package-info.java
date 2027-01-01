/**
 * Public JSON:API contracts for applications and framework integrations.
 *
 * <p>Start with {@link com.kazforge.jsonapi.api.JsonApi}. The Jackson 3 adapter implements these
 * contracts using caller-configured Jackson for property discovery, visibility, names,
 * construction, and conversion. Supported signatures use backend-independent types; native codec
 * and mapping implementation live in the adapter's internal packages.
 *
 * <p>{@link com.kazforge.jsonapi.document.DocumentEnvelope} documents absent top-level members. The
 * {@link com.kazforge.jsonapi.patch} and {@link com.kazforge.jsonapi.mapping} packages cover
 * requested changes and input attribution, respectively.
 */
@NullMarked
package com.kazforge.jsonapi;

import org.jspecify.annotations.NullMarked;
