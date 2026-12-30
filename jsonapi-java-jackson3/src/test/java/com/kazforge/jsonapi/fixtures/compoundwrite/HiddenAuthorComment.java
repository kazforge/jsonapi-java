package com.kazforge.jsonapi.fixtures.compoundwrite;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.fixtures.domainwrite.Person;
import org.jspecify.annotations.Nullable;

@JsonApiResource(type = "moderated-comments")
public final class HiddenAuthorComment extends BaseComment {
  @Override
  @JsonIgnore
  public @Nullable Person getAuthor() {
    return null;
  }
}
