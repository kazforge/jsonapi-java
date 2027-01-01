/**
 * Internal JSON:API wire codecs for Jackson 3. Readers decode tokens into core model values and
 * record source locations for validation. Writers emit the model's wire form. Use {@link
 * com.kazforge.jsonapi.jackson3.JsonApiDocumentReader} and {@link
 * com.kazforge.jsonapi.jackson3.JsonApiDocumentWriter} for supported, validated operations.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3.internal.codec;

import org.jspecify.annotations.NullMarked;
