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
- The opt-in typed PATCH DTO uses an application-owned annotated schema whose patchable properties
  are `PatchPresence<T>`: omitted, present null, or present value. Its identity is unwrapped. It
  rejects unknown supplied members and invalid presence-wrapper declarations rather than projecting
  through a normal read/write DTO. Configured Jackson owns construction and inner-value conversion;
  an inner `Optional<T>` does not erase outer presence.

For traversable structured attributes and resource-side meta, represent supplied nested members as
`StructuredPatch` with `StructuredMember` entries retaining configured wire name, logical property
name, and atomic or nested state. A supplied empty object is not a clear-all. Typed recursion is
opt-in through nested shapes whose properties are all `PatchPresence` wrappers; it rejects unknown
members. Low-level recursion traverses ordinary beans and skips unknown members. Scalars, custom
atomic values, `List`, `Set`, arrays, and maps are atomic whole-value replacements; there are no
element-addressed collection PATCH semantics. Nested null follows declared conversion (and fails
for primitives); it is never a generic remove operation. Configured property-scoped conversion can
keep an otherwise bean-shaped value atomic. Outer attributes may be null, but object-valued meta
may not. Relationships remain atomic linkage replacements, including identifier meta carried by
that linkage ([ADR-011](011-flat-whole-object-meta-mapping.md)).

Backend-neutral orchestration is shared; native shape discovery, conversion, and DTO construction
remain with each adapter ([ADR-015](015-responsibility-based-mapping-and-native-wire-codecs.md)).

## Amendment for ordinary reference attributes

Typed attributes may also be nullable references. Omission binds as null and supplied null is
rejected during binding. A directly declared presence wrapper in a structured attribute enables
recursive binding of that level, including ordinary siblings. An ordinary object or container
remains a whole replacement. This extends the original wrapper-only declaration rules for
attributes. Identity, relationships, meta and the low-level projection retain their contracts.

## Consequences

- Omission, explicit null, supplied empty objects, and relationship replacement stay observable.
- Compatible ordinary DTOs can be reused. Typed binding remains strict about unknown members,
  and the low-level projection skips them.
- Value collections fit naturally as attributes; collections needing independently addressable
  members may be better modeled as relationships.
- Applications authorize, validate business invariants, and apply either projection themselves.
