package com.kazforge.jsonapi.fixtures.compoundwrite;

import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiLocalId;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Mutable graph node for cycles, identity aliases and shared-child traversal. */
@JsonApiResource(type = "nodes")
public final class InclusionNode {
  @JsonApiId public @Nullable String id;
  @JsonApiLocalId public @Nullable String lid;
  @JsonApiRelationship public List<InclusionNode> children = List.of();
  public int childReads;
  private @Nullable InclusionNode child;

  @JsonApiRelationship
  public @Nullable InclusionNode getChild() {
    childReads++;
    return child;
  }

  public void setChild(@Nullable InclusionNode child) {
    this.child = child;
  }
}
