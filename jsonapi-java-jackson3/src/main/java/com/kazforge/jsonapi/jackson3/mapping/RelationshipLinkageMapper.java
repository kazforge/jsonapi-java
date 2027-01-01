package com.kazforge.jsonapi.jackson3.mapping;

import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.diagnostic.MappingDiagnostic;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Converts relationship identifiers to an application target type. Register a mapper by target
 * class with {@link
 * com.kazforge.jsonapi.jackson3.Jackson3JsonApi.Builder#linkageMappers(java.util.Map)} or an
 * individual binder or reader factory when the built-in identifier shapes do not fit.
 * Implementations used by a shared binder, reader, or runtime must support concurrent calls.
 *
 * <p>After checking cardinality, the binder calls the mapper with {@link
 * RelationshipData.SingleLinkage} for a to-one property or for each entry of a to-many {@link
 * com.kazforge.jsonapi.mapping.RelationshipLinkage} collection. Ordinary to-many properties receive
 * the non-empty {@link RelationshipData.IdentifierCollectionLinkage} in a single call. Null linkage
 * and empty collections skip the mapper.
 */
@FunctionalInterface
public interface RelationshipLinkageMapper {

  /**
   * Converts the linkage to a value Jackson can bind to the target type. The target type is the
   * property's target for a to-one value or one wrapped occurrence, and the collection type for
   * ordinary to-many linkage. The binder unwraps {@link java.util.Optional} first.
   *
   * <p>A {@code null} result supplies null for a to-one property. Returning null for a wrapped
   * to-many occurrence fails with {@link MappingDiagnostic#LINKAGE_MAPPING_FAILED}, since every
   * identifier must retain a target.
   *
   * @throws RuntimeException when conversion fails, reported as {@link
   *     MappingDiagnostic#LINKAGE_MAPPING_FAILED}
   */
  @Nullable Object map(RelationshipData linkage, JavaType targetType);
}
