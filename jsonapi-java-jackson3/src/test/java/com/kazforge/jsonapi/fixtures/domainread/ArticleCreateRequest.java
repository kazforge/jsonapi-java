package com.kazforge.jsonapi.fixtures.domainread;

import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiResource;

/** Create-only DTO whose creator rejects a sentinel value. */
@JsonApiResource(type = "articles")
public record ArticleCreateRequest(@JsonApiAttribute String title) {

  public ArticleCreateRequest {
    if ("boom".equals(title)) {
      throw new IllegalArgumentException("creator rejected value");
    }
  }
}
