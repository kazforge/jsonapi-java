package com.kazforge.jsonapi.fixtures.compoundwrite;

import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.fixtures.domainwrite.Comment;
import com.kazforge.jsonapi.fixtures.domainwrite.Person;
import com.kazforge.jsonapi.mapping.RelationshipLinkage;
import java.util.List;
import java.util.Optional;

@JsonApiResource(type = "articles")
public record OptionalLinkageArticle(
    @JsonApiId String id,
    @JsonApiRelationship Optional<RelationshipLinkage<Person, String>> author,
    @JsonApiRelationship List<Comment> comments) {}
