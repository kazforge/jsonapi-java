package com.kazforge.jsonapi.jackson3.internal.mapping;

import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

record ResourceMapping(
    String resourceType,
    @Nullable MappingProperty identifierProperty,
    @Nullable MappingProperty localIdProperty,
    List<MappingProperty> attributes,
    List<MappingProperty> relationships,
    @Nullable MappingProperty resourceMeta,
    List<MappingProperty> relationshipMetaProperties,
    JavaType domainType) {

  @Nullable MappingProperty relationshipMetaFor(String relationshipName) {
    for (MappingProperty property : relationshipMetaProperties) {
      if (property.jsonapiName().equals(relationshipName)) {
        return property;
      }
    }
    return null;
  }
}
