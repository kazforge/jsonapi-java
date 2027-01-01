/**
 * JSON:API operations for reading and writing documents and binding resource updates.
 *
 * <p>{@link com.kazforge.jsonapi.api.JsonApi} is the entry point. Use the Jackson 3 adapter's
 * advanced APIs for Jackson-native types, heterogeneous registry-backed envelopes, or direct
 * control of decoding, mapping, and binding.
 *
 * <p>Callers own every input and output stream. Operations leave them open, including on failure.
 * For resource and PATCH binding, a {@code Class<T>} gives a statically typed result. Supply a
 * fully resolved {@link java.lang.reflect.Type} when the target has generic arguments to preserve.
 * The {@code Type} overloads retain those arguments for binding and return {@code Object} or a
 * broader result type, such as {@code BoundResource<?>}. Callers narrow the result as needed.
 *
 * <p>Document-read faults, core validation failures during writes, and mapping failures retain
 * their own contracts. See {@link com.kazforge.jsonapi.diagnostic} for diagnostics and the adapter
 * documentation for how it reports I/O failures.
 */
@NullMarked
package com.kazforge.jsonapi.api;

import org.jspecify.annotations.NullMarked;
