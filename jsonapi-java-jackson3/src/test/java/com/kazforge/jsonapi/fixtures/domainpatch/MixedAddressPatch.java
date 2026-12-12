package com.kazforge.jsonapi.fixtures.domainpatch;

import com.kazforge.jsonapi.patch.PatchPresence;

/** Nested PATCH with separate presence rules for each member. */
public record MixedAddressPatch(PatchPresence<String> street, String city) {}
