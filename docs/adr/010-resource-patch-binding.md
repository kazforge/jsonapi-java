# ADR-010: Presence-Aware Resource PATCH Binding

**Status:** Accepted
**Date:** 2026-07-30

## Context

[JSON:API](https://jsonapi.org/format/1.1/#crud-updating-resource-attributes) defines update presence at
the attribute level: omitted attributes retain their current values. Resource updates are not JSON
Merge Patch. An omitted member is not an explicit null, and constructing a complete DTO from a
partial update can fabricate values for immutable objects.
Applying updates directly would also take on authorization, mutation, and persistence policy.
Recursive nested-object presence is a `jsonapi-java` mapping feature, not a JSON:API requirement.
It preserves nested omissions without making relationship linkage an object-graph mutation protocol.

## Decision

Validate an update document before either PATCH projection: primary `data` must be one resource
object with `type` and `id`, not absent, null, an identifier, or a collection. The caller may supply
an expected endpoint identity. Omitted attributes and relationships request no change; a supplied
relationship requires `data` and replaces the whole linkage, distinguishing null, single, and empty
or populated collections. Neither projection reads `included` or applies changes to application
state. Identity comes from `id`, never `lid`.

Offer two projections of the validated update:

- The low-level `PatchCommand` contains only supplied mapped changes. It skips unknown members but
  rejects a supplied mapped member without an effective Jackson deserialization target. Resource
  and relationship meta have location-specific change variants; relationship meta participates only
  alongside supplied relationship `data`.
- The typed PATCH DTO uses an application-owned annotated schema. Its identity is unwrapped.
  `PatchPresence<T>` distinguishes omission, explicit null, and a supplied value. The binder
  rejects unknown supplied members, supplied mapped members without an effective deserialization
  target, and invalid wrapper declarations. Configured Jackson owns construction and inner-value
  conversion. An inner `Optional<T>` leaves outer presence intact. See the amendment below for
  ordinary attributes and application-defined wrappers.

For traversable structured attributes and resource-side meta, represent supplied nested members as
`StructuredPatch` with `StructuredMember` entries retaining configured wire name, logical property
name, and atomic or nested state. A supplied empty object has no nested changes. Typed recursion
is opt-in and rejects unknown members. Low-level recursion traverses ordinary beans and skips
unknown members. Scalars, custom atomic values, lists, sets, arrays, and maps are whole-value
replacements. Configured property conversion can make a bean-shaped value a whole replacement as
well. Nested null follows the declared conversion and fails for primitives. Wrapped attributes
can accept explicit null. Object-valued meta requires an object when supplied. A supplied
relationship replaces the whole linkage, including any identifier meta carried by it ([ADR-011](011-flat-whole-object-meta-mapping.md)).

The Jackson 3 adapter owns both projections. [ADR-016](016-jackson-3-only-product-scope.md)
replaced the shared implementation from [ADR-015](015-responsibility-based-mapping-and-native-wire-codecs.md).
Source lookup is a separate opt-in result for typed PATCH ([ADR-017](017-successful-binding-source-attribution.md)).

## Amendment for ordinary reference attributes

The original typed PATCH contract required `PatchPresence<T>` on every patchable property and
every member of a recursive object. [Version 1.1.0](../../CHANGELOG.md#110-2026-12-12) added
ordinary attributes and application-defined wrappers, declared with `@JsonApiPatchPresence`.

Omission binds an ordinary nullable reference to Java null. A supplied value must be non-null on
the wire and after conversion. One directly bindable presence wrapper enables member-by-member
binding at that level of a structured attribute, including ordinary siblings. Without such a
wrapper, an object or container is replaced as a whole. Relationships and mapped meta still need
an outer presence wrapper. Recursive typed resource meta still requires wrappers on every nested
member. See the [PATCH guide](../site/patches.md#typed-update-presence) for declarations and examples.

## Consequences

- Omission, explicit null, supplied empty objects, and relationship replacement stay observable.
- Compatible ordinary DTOs can be reused. Typed binding remains strict about unknown members,
  and the low-level projection skips them.
- Value collections fit naturally as attributes; collections needing independently addressable
  members may be better modeled as relationships.
- Applications authorize, validate business invariants, and apply either projection themselves.
