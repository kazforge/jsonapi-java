package com.kazforge.jsonapi.fixtures.domainpatch;

import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;

/** A typed PATCH DTO with an ordinary reference attribute. */
@JsonApiResource(type = "articles")
public record NonPatchPresencePatch(@JsonApiId String id, @JsonApiAttribute String title) {}
