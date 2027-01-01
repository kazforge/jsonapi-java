package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.NullMarked;

/** Shares {@link SemanticProperty} names and roles across read and write property views. */
@NullMarked
interface SemanticPropertyCarrier {

  SemanticProperty metadata();

  default String logicalName() {
    return metadata().logicalName();
  }

  default String externalName() {
    return metadata().externalName();
  }

  default String jsonapiName() {
    return metadata().jsonapiName();
  }

  default PropertyRole role() {
    return metadata().role();
  }
}
