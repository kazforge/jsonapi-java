package com.kazforge.jsonapi.api;

/** Controls whether a create request may supply the primary resource's persistent {@code id}. */
public enum CreateIdPolicy {
  /** Bind with ordinary create semantics, whether {@code id} is present or omitted. */
  ALLOW,
  /** Reject a supplied primary {@code id} before binding. Local and related IDs are unaffected. */
  REJECT
}
