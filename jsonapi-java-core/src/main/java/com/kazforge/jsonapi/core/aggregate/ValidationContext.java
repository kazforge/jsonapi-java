package com.kazforge.jsonapi.core.aggregate;

import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.core.validation.EndpointIdentity;
import com.kazforge.jsonapi.core.validation.LocalValidation;
import com.kazforge.jsonapi.core.validation.PrimaryDataContext;
import com.kazforge.jsonapi.core.validation.RelationshipCardinality;
import com.kazforge.jsonapi.core.validation.RelationshipPaginationKey;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Caller-supplied settings for {@link JsonApiDocumentValidator}.
 *
 * <p>Choose an operation and endpoint role and configure any extension or profile policy. The
 * validator determines where each resource and link appears as it reads the document.
 *
 * <p>Collections are immutable snapshots. {@link #defaults()} starts with empty policy collections.
 * An empty {@link #allowedProfileUris()} set leaves valid {@code jsonapi.profile} URIs
 * unrestricted. Profile member names still require an explicit entry in {@link
 * #allowedProfileMemberNames()}.
 *
 * @param relationshipPaginationHints hints keyed by resource type and relationship name, used when
 *     a relationship has no linkage data
 * @param expectedEndpointIdentity route identity for a primary resource update, or {@code null} to
 *     skip the comparison
 */
public record ValidationContext(
    DocumentUsage documentUsage,
    PrimaryDataContext primaryDataContext,
    Set<String> allowedExtensionNamespaces,
    Set<String> allowedProfileUris,
    Set<String> allowedProfileMemberNames,
    Set<ResourceIdentity> sparseFieldsetLinkageExemptions,
    Map<RelationshipPaginationKey, RelationshipCardinality> relationshipPaginationHints,
    @Nullable EndpointIdentity expectedEndpointIdentity) {

  private static final String PATH_RELATIONSHIP_PAGINATION_HINTS = "/relationshipPaginationHints";
  private static final String PATH_LINKAGE_EXEMPTIONS = "/sparseFieldsetLinkageExemptions";

  public ValidationContext {
    LocalValidation.requireNonNull(
        documentUsage, "/documentUsage", "documentUsage must not be null");
    LocalValidation.requireNonNull(
        primaryDataContext, "/primaryDataContext", "primaryDataContext must not be null");
    allowedExtensionNamespaces =
        copyRequiredStringSet(
            allowedExtensionNamespaces,
            "/allowedExtensionNamespaces",
            "allowedExtensionNamespaces");
    allowedProfileUris =
        copyRequiredStringSet(allowedProfileUris, "/allowedProfileUris", "allowedProfileUris");
    allowedProfileMemberNames =
        copyRequiredStringSet(
            allowedProfileMemberNames, "/allowedProfileMemberNames", "allowedProfileMemberNames");
    sparseFieldsetLinkageExemptions = copyRequiredIdentities(sparseFieldsetLinkageExemptions);
    relationshipPaginationHints =
        copyRequiredHints(
            LocalValidation.requireNonNull(
                relationshipPaginationHints,
                PATH_RELATIONSHIP_PAGINATION_HINTS,
                "relationshipPaginationHints must not be null"));
  }

  /**
   * Returns a response context for a resource endpoint with empty policy collections and no
   * expected endpoint identity.
   */
  public static ValidationContext defaults() {
    return new ValidationContext(
        DocumentUsage.RESPONSE_OR_OTHER,
        PrimaryDataContext.RESOURCE,
        Set.of(),
        Set.of(),
        Set.of(),
        Set.of(),
        Map.of(),
        null);
  }

  /** Returns a context with the selected operation while preserving every other setting. */
  public ValidationContext withDocumentUsage(DocumentUsage usage) {
    return new ValidationContext(
        usage,
        primaryDataContext,
        allowedExtensionNamespaces,
        allowedProfileUris,
        allowedProfileMemberNames,
        sparseFieldsetLinkageExemptions,
        relationshipPaginationHints,
        expectedEndpointIdentity);
  }

  /**
   * Returns a context with the given {@linkplain PrimaryDataContext endpoint role}, preserving the
   * other settings.
   */
  public ValidationContext withPrimaryDataContext(PrimaryDataContext context) {
    return new ValidationContext(
        documentUsage,
        context,
        allowedExtensionNamespaces,
        allowedProfileUris,
        allowedProfileMemberNames,
        sparseFieldsetLinkageExemptions,
        relationshipPaginationHints,
        expectedEndpointIdentity);
  }

  /**
   * Replaces the exemptions with identities of included resources whose inbound linkage was removed
   * by a sparse fieldset. Full-linkage validation starts from these resources as well as primary
   * data, so it can still follow their relationships.
   */
  public ValidationContext withSparseFieldsetLinkageExemptions(Set<ResourceIdentity> exemptions) {
    return new ValidationContext(
        documentUsage,
        primaryDataContext,
        allowedExtensionNamespaces,
        allowedProfileUris,
        allowedProfileMemberNames,
        exemptions,
        relationshipPaginationHints,
        expectedEndpointIdentity);
  }

  /**
   * Sets the {@linkplain EndpointIdentity expected update identity}, or clears it with {@code
   * null}, preserving the other settings.
   */
  public ValidationContext withExpectedEndpointIdentity(@Nullable EndpointIdentity identity) {
    return new ValidationContext(
        documentUsage,
        primaryDataContext,
        allowedExtensionNamespaces,
        allowedProfileUris,
        allowedProfileMemberNames,
        sparseFieldsetLinkageExemptions,
        relationshipPaginationHints,
        identity);
  }

  /** Returns the explicit cardinality hint for a relationship occurrence, if present. */
  public Optional<RelationshipCardinality> relationshipPaginationHint(
      String resourceType, String relationshipName) {
    return Optional.ofNullable(
        relationshipPaginationHints.get(
            RelationshipPaginationKey.of(resourceType, relationshipName)));
  }

  private static Set<String> copyRequiredStringSet(Set<String> source, String path, String label) {
    LocalValidation.requireNonNull(source, path, label + " must not be null");
    Set<String> copy = new LinkedHashSet<>();
    int index = 0;
    for (String element : source) {
      copy.add(
          LocalValidation.requireNonNull(
              element, path + "/" + index, label + " element must not be null"));
      index++;
    }
    return Set.copyOf(copy);
  }

  private static Set<ResourceIdentity> copyRequiredIdentities(Set<ResourceIdentity> source) {
    LocalValidation.requireNonNull(
        source, PATH_LINKAGE_EXEMPTIONS, "sparseFieldsetLinkageExemptions must not be null");
    for (ResourceIdentity identity : source) {
      LocalValidation.requireNonNull(
          identity, PATH_LINKAGE_EXEMPTIONS, "Linkage exemption element must not be null");
    }
    return Set.copyOf(source);
  }

  private static Map<RelationshipPaginationKey, RelationshipCardinality> copyRequiredHints(
      Map<RelationshipPaginationKey, RelationshipCardinality> source) {
    Map<RelationshipPaginationKey, RelationshipCardinality> hintCopy = new LinkedHashMap<>();
    for (Map.Entry<RelationshipPaginationKey, RelationshipCardinality> entry : source.entrySet()) {
      hintCopy.put(
          LocalValidation.requireNonNull(
              entry.getKey(),
              PATH_RELATIONSHIP_PAGINATION_HINTS,
              "Pagination hint key must not be null"),
          LocalValidation.requireNonNull(
              entry.getValue(),
              PATH_RELATIONSHIP_PAGINATION_HINTS,
              "Pagination hint value must not be null"));
    }
    return Collections.unmodifiableMap(hintCopy);
  }
}
