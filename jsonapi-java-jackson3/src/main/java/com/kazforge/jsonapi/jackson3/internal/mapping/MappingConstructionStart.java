package com.kazforge.jsonapi.jackson3.internal.mapping;

import com.kazforge.jsonapi.diagnostic.MappingLocation;
import tools.jackson.databind.JavaType;

/**
 * Mapping-owned construction-path translation start for one top-level synthetic-map key: the
 * member's resource-relative location prefix plus its effective type for nested walking.
 *
 * <p>Typed-PATCH DTO construction consumes this value through the typed definition's members (see
 * {@code DomainPatchDtoBinder}) and {@code StructuredValueBinder.translateConstructionPath}.
 * Ordinary flat reads use mapping {@link
 * com.kazforge.jsonapi.jackson3.internal.mapping.ReadConstructionStart} instead.
 */
record MappingConstructionStart(MappingLocation location, JavaType declaredType) {}
