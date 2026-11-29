package com.kazforge.jsonapi.fixtures.contract;

import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@JsonApiResource(type = "articles")
public record UuidArticle(@JsonApiId @Nullable UUID id, @JsonApiAttribute String title) {

  @JsonApiResource(type = "articles")
  public record Patch(@JsonApiId UUID id, @JsonApiAttribute PatchPresence<String> title) {}
}
