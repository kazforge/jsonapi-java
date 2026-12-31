/**
 * JSON:API mapping orchestration and configured Jackson 3 binding mechanics.
 *
 * <p>Start with the entry point for the operation below. Its collaborators' type documentation owns
 * phase order, conversion rules, and diagnostics:
 *
 * <ul>
 *   <li>definition and property introspection: {@link MappingDefinitionCache} and {@link
 *       MappingDefinitionResolver} resolve {@link ResourceMapping} for writes and {@link
 *       ReadResourceMapping} for reads and both PATCH paths. {@link SemanticProperty} owns roles
 *       and names; {@link MappingDefinitionInvariants} owns resource-level declaration rules;
 *   <li>resource writes: {@link DomainResourceWriter} supplies configured Jackson mechanics to
 *       {@link BasicResourceWriter} using the resolved {@link ResourceMapping}; {@link
 *       ResourceDecorationWriter} applies additive links;
 *   <li>compound inclusion: {@link CompoundInclusionEngine} uses {@link DomainResourceWriter} for
 *       mapped property access and selective rendering. {@link CompoundInclusionState} tracks
 *       per-operation identities and output. {@link EffectiveRepresentation} combines selection and
 *       policy for writes and traversal;
 *   <li>flat reads: {@link DomainResourceBinder} constructs DTOs from the properties bound by
 *       {@link BasicResourceReader} using the resolved {@link ReadResourceMapping}; {@link
 *       FlatConstructionPaths} translates construction failures. {@link TypedEnvelopeBinder} binds
 *       heterogeneous documents; {@link PrimaryDataShape} owns Level-1 primary-data shape policy;
 *   <li>PATCH: {@link DomainPatchBinder} validates command targets before {@link
 *       PatchCommandBinder} binds supplied changes. {@link DomainPatchDtoBinder} constructs and
 *       verifies DTOs from the properties bound by {@link TypedPatchBinder}. Both use {@link
 *       StructuredPatchBinder} for recursive values. {@link PatchPresenceVerifier} checks
 *       constructed DTOs; {@link PatchPresenceModule} handles typed presence markers;
 *   <li>shared mechanics: {@link RelationshipLinkageBinder} and {@link RelationshipLinkageSupport}
 *       bind linkage across reads and PATCH; {@link PropertyScopedValueConverter} preserves
 *       configured property conversion, {@link BeanConstruction} constructs DTOs, and {@link
 *       WholeMetaTarget} validates declared meta targets.
 *   <li>successful-binding attribution: {@link BindingSources} snapshots the operation's resolved
 *       definition and actual wire presence after binding. {@link EffectiveReadShapes} shares the
 *       effective deserialization-property authority with construction-path translation; structured
 *       PATCH shape metadata remains owned by {@link StructuredPatchShapes}. Snapshots retain no
 *       raw values or native metadata and are independent of later DTO mutation.
 * </ul>
 *
 * <p>These areas stay in one package because definition, conversion, construction, and linkage
 * collaborators share package-private access. The navigation groups are not architectural layers.
 * Property discovery, naming, conversion, construction, and native diagnostics use the
 * caller-configured Jackson mapper. Native token codecs live in the sibling {@code internal.codec}
 * package; neither responsibility depends on the other.
 *
 * <p>This package is unsupported implementation detail, not consumer SPI. Java-public entry points
 * allow the runtime composition package to assemble capabilities. Supported public signatures must
 * not expose these types.
 */
@NullMarked
package com.kazforge.jsonapi.jackson3.internal.mapping;

import org.jspecify.annotations.NullMarked;
