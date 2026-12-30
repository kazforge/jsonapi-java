package com.kazforge.jsonapi.core.aggregate;

import com.kazforge.jsonapi.core.internal.JsonPointers;
import com.kazforge.jsonapi.core.internal.SyntaxValidators;
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.ErrorObject;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.JsonApiMembers;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.core.model.Link;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.Relationship;
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.core.model.Relationships;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.core.model.ResourceIdentity;
import com.kazforge.jsonapi.core.model.ResourceObject;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.core.validation.EndpointIdentity;
import com.kazforge.jsonapi.core.validation.JsonApiValidationException;
import com.kazforge.jsonapi.core.validation.LinksContext;
import com.kazforge.jsonapi.core.validation.MemberNames;
import com.kazforge.jsonapi.core.validation.PrimaryDataContext;
import com.kazforge.jsonapi.core.validation.RelationshipCardinality;
import com.kazforge.jsonapi.core.validation.ValidationRuleCode;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Validates rules that require complete-document context after local model construction.
 *
 * <p>The validator covers resource identity uniqueness, alias-aware full linkage, canonical
 * uniqueness in identifier collections, local-identifier consistency, link location and pagination
 * cardinality, and extension/profile policy according to a {@link ValidationContext}. Model
 * constructors remain responsible for invariants that need only the value being created.
 *
 * <p>Operation, endpoint role, resource occurrence, cardinality, and link location are independent
 * axes. Create/update primary-data shape applies only on ordinary resource endpoints; primary
 * relationship-data requirements and update endpoint identity then apply only to the primary
 * resource occurrence. Relationship endpoints accept linkage primary data without acquiring those
 * resource-shape rules.
 *
 * <p>A top-level {@code related} link requires relationship-endpoint primary data; explicit null
 * linkage counts as present, while absent primary data does not. Otherwise validation reports
 * {@link ValidationRuleCode#INVALID_LINKS_CONTEXT} at {@code /links/related}; profile policy cannot
 * override this rule, and nested relationship {@code related} links remain valid. Only the primary
 * create resource may omit {@code id}, with {@code id} and {@code lid} remaining independent. A
 * {@code lid}-only relationship identifier is valid only when the primary resource hosts it as a
 * self-reference matching that resource's {@code type + lid}. Other linkage and included resources
 * require {@code id}.
 */
public final class JsonApiDocumentValidator {

  private static final String PATH_DATA = "/data";
  private static final String PATH_META = "/meta";
  private static final String PATH_LINKS = "/links";
  private static final String PATH_RELATIONSHIPS = "/relationships";

  /**
   * Validates {@code document} under {@code context}, throwing a stable rule code and JSON
   * Pointer-like path in {@link JsonApiValidationException} at the first aggregate failure.
   */
  public void validate(JsonApiDocument document, ValidationContext context) {
    validateAdditionalMembers(document.additionalMembers(), "", context);
    if (document.meta() != null) {
      validateMeta(document.meta(), PATH_META, context);
    }
    if (document.jsonapi() != null) {
      validateJsonApiObject(document.jsonapi(), context);
    }
    if (document.links() != null) {
      validateLinks(
          document.links(),
          PATH_LINKS,
          context,
          new LinkSite(LinksContext.TOP_LEVEL, null, null, document.data(), null));
    }
    if (document.errors() != null) {
      validateErrors(document.errors(), context);
    }
    ResourceIdentity primaryCreateLid = primaryCreateResourceLid(document.data(), context);
    if (document.data() == null) {
      validateAbsentPrimaryData(context);
    } else {
      validatePrimaryData(document.data(), context, primaryCreateLid);
    }
    if (document.included() != null || document.data() != null) {
      validateCompoundDocument(document.included(), document.data(), context, primaryCreateLid);
    }
  }

  /**
   * Resolves the {@code lid} identity of the resource being created, if any. Returns the primary
   * resource's {@code type + lid} when the document is a base-spec create on the ordinary resource
   * endpoint role with a single resource object carrying a {@code lid}; otherwise returns null, in
   * which case no {@code lid}-only linkage can qualify as a self-reference to the new resource.
   */
  private static @Nullable ResourceIdentity primaryCreateResourceLid(
      @Nullable DocumentData data, ValidationContext context) {
    if (context.documentUsage() != DocumentUsage.CREATE_REQUEST
        || context.primaryDataContext() != PrimaryDataContext.RESOURCE) {
      return null;
    }
    if (data instanceof DocumentData.SingleResource(ResourceObject resource) && resource.hasLid()) {
      return ResourceIdentity.ofLid(resource.type(), Objects.requireNonNull(resource.lid()));
    }
    return null;
  }

  private void validateErrors(@Nullable List<ErrorObject> errors, ValidationContext context) {
    if (errors == null) {
      return;
    }
    for (int index = 0; index < errors.size(); index++) {
      validateError(errors.get(index), "/errors/" + index, context);
    }
  }

  /**
   * Resource-operation shape rule for absent primary data. Runs only under the ordinary resource
   * endpoint role; under the relationship role absent data is governed solely by top-level document
   * invariants, which are checked independently of this method.
   */
  private static void validateAbsentPrimaryData(ValidationContext context) {
    if (context.primaryDataContext() != PrimaryDataContext.RESOURCE) {
      return;
    }
    if (context.documentUsage() == DocumentUsage.UPDATE_REQUEST) {
      throw new JsonApiValidationException(
          ValidationRuleCode.UPDATE_REQUIRES_SINGLE_RESOURCE,
          PATH_DATA,
          "Update request requires primary data as a single resource object");
    }
    if (context.documentUsage() == DocumentUsage.CREATE_REQUEST) {
      throw new JsonApiValidationException(
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          PATH_DATA,
          "Create request requires primary data as a single resource object");
    }
  }

  private void validatePrimaryData(
      @Nullable DocumentData data,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid) {
    if (data == null) {
      return;
    }
    if (context.primaryDataContext() == PrimaryDataContext.RELATIONSHIP
        && (data instanceof DocumentData.SingleResource
            || data instanceof DocumentData.ResourceCollection)) {
      throw new JsonApiValidationException(
          ValidationRuleCode.PRIMARY_DATA_CONTEXT_MISMATCH,
          PATH_DATA,
          "Relationship endpoint requires linkage primary data, not resource objects");
    }
    boolean resourceEndpoint = context.primaryDataContext() == PrimaryDataContext.RESOURCE;
    if (resourceEndpoint
        && context.documentUsage() == DocumentUsage.UPDATE_REQUEST
        && !(data instanceof DocumentData.SingleResource)) {
      throw new JsonApiValidationException(
          ValidationRuleCode.UPDATE_REQUIRES_SINGLE_RESOURCE,
          PATH_DATA,
          "Update request requires primary data as a single resource object");
    }
    if (resourceEndpoint
        && context.documentUsage() == DocumentUsage.CREATE_REQUEST
        && !(data instanceof DocumentData.SingleResource)) {
      throw new JsonApiValidationException(
          ValidationRuleCode.CREATE_REQUIRES_SINGLE_RESOURCE,
          PATH_DATA,
          "Create request requires primary data as a single resource object");
    }
    switch (data) {
      case DocumentData.NullData ignored -> {
        // Explicit null primary data has no nested members to validate.
      }
      case DocumentData.SingleResource(ResourceObject resource) ->
          validateResource(
              resource, PATH_DATA, ResourceOccurrence.PRIMARY_DATA, context, primaryCreateLid);
      case DocumentData.ResourceCollection(List<ResourceObject> resources) -> {
        for (int index = 0; index < resources.size(); index++) {
          validateResource(
              resources.get(index),
              PATH_DATA + "/" + index,
              ResourceOccurrence.PRIMARY_DATA,
              context,
              primaryCreateLid);
        }
      }
      case DocumentData.SingleIdentifier(ResourceIdentifier identifier) ->
          validateIdentifier(
              identifier,
              PATH_DATA,
              ResourceOccurrence.PRIMARY_DATA,
              context,
              primaryCreateLid,
              ResourceOccurrence.PRIMARY_DATA);
      case DocumentData.IdentifierCollection(List<ResourceIdentifier> identifiers) -> {
        ensureUniqueIdentifierIdentities(identifiers, PATH_DATA);
        for (int index = 0; index < identifiers.size(); index++) {
          validateIdentifier(
              identifiers.get(index),
              PATH_DATA + "/" + index,
              ResourceOccurrence.PRIMARY_DATA,
              context,
              primaryCreateLid,
              ResourceOccurrence.PRIMARY_DATA);
        }
      }
    }
  }

  private void validateResource(
      ResourceObject resource,
      String path,
      ResourceOccurrence occurrence,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid) {
    validateResourceIdentity(resource, path, occurrence, context);
    validateUpdateEndpointIdentity(resource, path, occurrence, context);
    if (resource.attributes() != null) {
      validateAdditionalMembers(
          resource.attributes().additionalMembers(), path + "/attributes", context);
    }
    if (resource.relationships() != null) {
      validateResourceRelationships(resource, path, occurrence, context, primaryCreateLid);
    }
    if (resource.links() != null) {
      validateLinks(
          resource.links(),
          path + PATH_LINKS,
          context,
          new LinkSite(LinksContext.RESOURCE, resource.type(), null, null, null));
    }
    if (resource.meta() != null) {
      validateMeta(resource.meta(), path + PATH_META, context);
    }
    validateAdditionalMembers(resource.additionalMembers(), path, context);
  }

  /**
   * Operation usages whose primary-resource relationships must carry replacement linkage {@code
   * data}. This is an operation-specific validation policy: links-only and meta-only relationships
   * remain valid general document representations outside these usages.
   */
  private static boolean isWriteRequestRequiringRelationshipData(ValidationContext context) {
    return context.documentUsage() == DocumentUsage.UPDATE_REQUEST
        || context.documentUsage() == DocumentUsage.CREATE_REQUEST;
  }

  private void validateResourceRelationships(
      ResourceObject resource,
      String path,
      ResourceOccurrence occurrence,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid) {
    Relationships relationships = Objects.requireNonNull(resource.relationships());
    validateAdditionalMembers(
        relationships.additionalMembers(), path + PATH_RELATIONSHIPS, context);
    for (Map.Entry<String, Relationship> entry : relationships.relationships().entrySet()) {
      Relationship relationship = entry.getValue();
      if (isWriteRequestRequiringRelationshipData(context)
          && occurrence == ResourceOccurrence.PRIMARY_DATA
          && context.primaryDataContext() == PrimaryDataContext.RESOURCE
          && !relationship.hasDataMember()) {
        throw new JsonApiValidationException(
            ValidationRuleCode.RELATIONSHIP_DATA_REQUIRED,
            JsonPointers.child(path + PATH_RELATIONSHIPS, entry.getKey()) + PATH_DATA,
            context.documentUsage() == DocumentUsage.CREATE_REQUEST
                ? "Create request relationship must contain data"
                : "Update request relationship must contain data");
      }
      validateRelationship(
          relationship,
          JsonPointers.child(path + PATH_RELATIONSHIPS, entry.getKey()),
          context,
          resource.type(),
          entry.getKey(),
          primaryCreateLid,
          occurrence);
    }
  }

  private void validateRelationship(
      Relationship relationship,
      String path,
      ValidationContext context,
      String resourceType,
      String relationshipName,
      @Nullable ResourceIdentity primaryCreateLid,
      ResourceOccurrence hostOccurrence) {
    if (relationship.data() != null) {
      validateRelationshipData(
          relationship.data(), path + PATH_DATA, context, primaryCreateLid, hostOccurrence);
    }
    validateAdditionalMembers(relationship.additionalMembers(), path, context);
    // Qualify links-only relationships before link-context checks so non-qualifying
    // relations (e.g. alternate-only) report MISSING_RELATIONSHIP_MEMBER.
    validateLinksOnlyRelationshipQualification(relationship, path, context);
    if (relationship.links() != null) {
      validateLinks(
          relationship.links(),
          path + PATH_LINKS,
          context,
          new LinkSite(
              LinksContext.RELATIONSHIP,
              resourceType,
              relationshipName,
              null,
              relationship.data()));
    }
    if (relationship.meta() != null) {
      validateMeta(relationship.meta(), path + PATH_META, context);
    }
  }

  private void validateLinksOnlyRelationshipQualification(
      Relationship relationship, String path, ValidationContext context) {
    if (relationship.data() != null || relationship.meta() != null) {
      return;
    }
    if (hasExtensionMemberName(relationship.additionalMembers())) {
      return;
    }
    Links links = relationship.links();
    if (links == null) {
      return;
    }
    for (String name : links.links().keySet()) {
      // Extension-shaped link keys defer to namespace policy in validateLinks.
      if (MemberNames.isExtensionMember(name)) {
        return;
      }
      if (isQualifyingRelationshipLink(name, context)) {
        return;
      }
    }
    throw new JsonApiValidationException(
        ValidationRuleCode.MISSING_RELATIONSHIP_MEMBER,
        path,
        "Links-only relationship must contain self, related, an allowed extension link,"
            + " or an allowed profile relation");
  }

  private static boolean hasExtensionMemberName(@Nullable Map<String, ?> members) {
    if (members == null || members.isEmpty()) {
      return false;
    }
    for (String name : members.keySet()) {
      if (MemberNames.isExtensionMember(name)) {
        return true;
      }
    }
    return false;
  }

  private boolean isQualifyingRelationshipLink(String name, ValidationContext context) {
    if (JsonApiMembers.SELF.equals(name) || JsonApiMembers.RELATED.equals(name)) {
      return true;
    }
    if (MemberNames.isExtensionMember(name)) {
      String namespace = name.substring(0, name.indexOf(':'));
      return context.allowedExtensionNamespaces().contains(namespace);
    }
    return context.allowedProfileMemberNames().contains(name);
  }

  private void validateRelationshipData(
      @Nullable RelationshipData data,
      String path,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid,
      ResourceOccurrence hostOccurrence) {
    if (data == null) {
      return;
    }
    switch (data) {
      case RelationshipData.NullLinkage ignored -> {
        // Explicit null to-one linkage has no identifiers to validate.
      }
      case RelationshipData.SingleLinkage(ResourceIdentifier identifier) ->
          validateIdentifier(
              identifier,
              path,
              ResourceOccurrence.RELATIONSHIP_LINKAGE,
              context,
              primaryCreateLid,
              hostOccurrence);
      case RelationshipData.IdentifierCollectionLinkage(List<ResourceIdentifier> identifiers) -> {
        ensureUniqueIdentifierIdentities(identifiers, path);
        for (int index = 0; index < identifiers.size(); index++) {
          validateIdentifier(
              identifiers.get(index),
              path + "/" + index,
              ResourceOccurrence.RELATIONSHIP_LINKAGE,
              context,
              primaryCreateLid,
              hostOccurrence);
        }
      }
    }
  }

  private void ensureUniqueIdentifierIdentities(List<ResourceIdentifier> identifiers, String path) {
    Set<ResourceIdentity> seen = new HashSet<>();
    for (int index = 0; index < identifiers.size(); index++) {
      ResourceIdentifier identifier = identifiers.get(index);
      if (identifier.hasId()) {
        ResourceIdentity id =
            ResourceIdentity.ofId(identifier.type(), Objects.requireNonNull(identifier.id()));
        if (!seen.add(id)) {
          throw duplicateIdentity(path + "/" + index, id);
        }
      }
      if (identifier.hasLid()) {
        ResourceIdentity lid =
            ResourceIdentity.ofLid(identifier.type(), Objects.requireNonNull(identifier.lid()));
        if (!seen.add(lid)) {
          throw duplicateIdentity(path + "/" + index, lid);
        }
      }
    }
  }

  /**
   * Rejects identifier-collection entries that resolve to the same canonical identity after
   * document-wide id↔lid binding. Runs before full-linkage early returns so documents without
   * {@code included} still receive the check.
   */
  private void ensureCanonicalUniqueIdentifierCollections(
      @Nullable DocumentData primaryData,
      @Nullable List<ResourceObject> included,
      IdentityRegistry registry) {
    // Without a binding, the earlier raw id/lid checks already cover every canonical key.
    if (!registry.hasAliases()) {
      return;
    }
    if (primaryData != null) {
      switch (primaryData) {
        case DocumentData.SingleResource(ResourceObject resource) ->
            ensureCanonicalUniqueFromResource(resource, PATH_DATA, registry);
        case DocumentData.ResourceCollection(List<ResourceObject> resources) -> {
          for (int index = 0; index < resources.size(); index++) {
            ensureCanonicalUniqueFromResource(
                resources.get(index), PATH_DATA + "/" + index, registry);
          }
        }
        case DocumentData.IdentifierCollection(List<ResourceIdentifier> identifiers) ->
            ensureCanonicalUniqueIdentifierIdentities(identifiers, PATH_DATA, registry);
        default -> {
          // No identifier collections.
        }
      }
    }
    if (included == null) {
      return;
    }
    for (int index = 0; index < included.size(); index++) {
      ensureCanonicalUniqueFromResource(included.get(index), "/included/" + index, registry);
    }
  }

  private void ensureCanonicalUniqueFromResource(
      ResourceObject resource, String path, IdentityRegistry registry) {
    if (resource.relationships() == null) {
      return;
    }
    for (Map.Entry<String, Relationship> entry :
        resource.relationships().relationships().entrySet()) {
      RelationshipData data = entry.getValue().data();
      if (data
          instanceof RelationshipData.IdentifierCollectionLinkage(List<ResourceIdentifier> ids)) {
        String relPath = JsonPointers.child(path + PATH_RELATIONSHIPS, entry.getKey()) + PATH_DATA;
        ensureCanonicalUniqueIdentifierIdentities(ids, relPath, registry);
      }
    }
  }

  private void ensureCanonicalUniqueIdentifierIdentities(
      List<ResourceIdentifier> identifiers, String path, IdentityRegistry registry) {
    Set<ResourceIdentity> seen = new HashSet<>();
    for (int index = 0; index < identifiers.size(); index++) {
      ResourceIdentity canonical = registry.canonicalIdentity(identifiers.get(index).identityKey());
      if (!seen.add(canonical)) {
        throw duplicateIdentity(path + "/" + index, canonical);
      }
    }
  }

  private static JsonApiValidationException duplicateIdentity(String path, ResourceIdentity alias) {
    return new JsonApiValidationException(
        ValidationRuleCode.DUPLICATE_RESOURCE_IDENTITY,
        path,
        "Duplicate resource identity: " + alias);
  }

  private void validateIdentifier(
      ResourceIdentifier identifier,
      String path,
      ResourceOccurrence occurrence,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid,
      ResourceOccurrence hostOccurrence) {
    Objects.requireNonNull(occurrence, "occurrence");
    Objects.requireNonNull(hostOccurrence, "hostOccurrence");
    if (!identifier.hasId()
        && !isSelfReferenceToPrimaryCreate(identifier, context, primaryCreateLid, hostOccurrence)) {
      throw new JsonApiValidationException(
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          path + "/id",
          "Resource identifier requires id unless it references the primary create resource");
    }
    if (identifier.meta() != null) {
      validateMeta(identifier.meta(), path + PATH_META, context);
    }
    validateAdditionalMembers(identifier.additionalMembers(), path, context);
  }

  /**
   * Determines whether a {@code lid}-only identifier represents the same new resource being
   * created. True only for a base-spec create on the ordinary resource endpoint role when the
   * identifier is hosted by the primary resource and carries a {@code lid} (and no {@code id})
   * whose {@code type + lid} equals the primary create resource's {@code type + lid}. Linkage
   * hosted by included resources keeps existing-reference semantics, so it requires {@code id} even
   * when its {@code type + lid} matches the primary. All other identifiers require {@code id}.
   */
  private static boolean isSelfReferenceToPrimaryCreate(
      ResourceIdentifier identifier,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid,
      ResourceOccurrence hostOccurrence) {
    if (context.documentUsage() != DocumentUsage.CREATE_REQUEST
        || context.primaryDataContext() != PrimaryDataContext.RESOURCE
        || hostOccurrence != ResourceOccurrence.PRIMARY_DATA
        || primaryCreateLid == null
        || identifier.hasId()
        || !identifier.hasLid()) {
      return false;
    }
    return identifier.identityKey().equals(primaryCreateLid);
  }

  private void validateResourceIdentity(
      ResourceObject resource,
      String path,
      ResourceOccurrence occurrence,
      ValidationContext context) {
    Objects.requireNonNull(occurrence, "occurrence");
    if (context.documentUsage() == DocumentUsage.CREATE_REQUEST
        && occurrence == ResourceOccurrence.PRIMARY_DATA
        && context.primaryDataContext() == PrimaryDataContext.RESOURCE) {
      return;
    }
    if (!resource.hasId()) {
      throw new JsonApiValidationException(
          ValidationRuleCode.RESOURCE_ID_REQUIRED,
          path + "/id",
          "Resource requires id outside the primary create resource");
    }
  }

  private void validateUpdateEndpointIdentity(
      ResourceObject resource,
      String path,
      ResourceOccurrence occurrence,
      ValidationContext context) {
    if (context.documentUsage() != DocumentUsage.UPDATE_REQUEST
        || occurrence != ResourceOccurrence.PRIMARY_DATA
        || context.primaryDataContext() != PrimaryDataContext.RESOURCE) {
      return;
    }
    EndpointIdentity expected = context.expectedEndpointIdentity();
    if (expected == null) {
      return;
    }
    if (!expected.type().equals(resource.type())) {
      throw new JsonApiValidationException(
          ValidationRuleCode.ENDPOINT_IDENTITY_MISMATCH,
          path + "/type",
          "Update resource type does not match the expected endpoint identity: " + expected.type());
    }
    if (!expected.id().equals(Objects.requireNonNull(resource.id()))) {
      throw new JsonApiValidationException(
          ValidationRuleCode.ENDPOINT_IDENTITY_MISMATCH,
          path + "/id",
          "Update resource id does not match the expected endpoint identity: " + expected.id());
    }
  }

  private void validateError(ErrorObject error, String path, ValidationContext context) {
    if (error.links() != null) {
      validateLinks(
          error.links(),
          path + PATH_LINKS,
          context,
          new LinkSite(LinksContext.ERROR, null, null, null, null));
    }
    if (error.source() != null) {
      validateAdditionalMembers(error.source().additionalMembers(), path + "/source", context);
    }
    if (error.meta() != null) {
      validateMeta(error.meta(), path + PATH_META, context);
    }
    validateAdditionalMembers(error.additionalMembers(), path, context);
  }

  private void validateMeta(@Nullable Meta meta, String path, ValidationContext context) {
    if (meta == null) {
      return;
    }
    for (String name : meta.members().keySet()) {
      if (!MemberNames.isExtensionMember(name)) {
        continue;
      }
      String namespace = name.substring(0, name.indexOf(':'));
      if (!context.allowedExtensionNamespaces().contains(namespace)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.DISALLOWED_ADDITIONAL_MEMBER,
            JsonPointers.child(path, name),
            "Extension namespace not allowed: " + namespace);
      }
    }
  }

  private void validateJsonApiObject(@Nullable JsonApiObject jsonapi, ValidationContext context) {
    if (jsonapi == null) {
      return;
    }
    if (jsonapi.profile() != null) {
      validateProfileUris(jsonapi.profile(), context);
    }
    if (jsonapi.meta() != null) {
      validateMeta(jsonapi.meta(), "/jsonapi" + PATH_META, context);
    }
    validateAdditionalMembers(jsonapi.additionalMembers(), "/jsonapi", context);
  }

  private void validateProfileUris(@Nullable List<String> profile, ValidationContext context) {
    if (profile == null || context.allowedProfileUris().isEmpty()) {
      return;
    }
    for (int i = 0; i < profile.size(); i++) {
      String uri = profile.get(i);
      if (!context.allowedProfileUris().contains(uri)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.DISALLOWED_ADDITIONAL_MEMBER,
            "/jsonapi/profile/" + i,
            "Profile URI not allowed: " + uri);
      }
    }
  }

  private void validateCompoundDocument(
      @Nullable List<ResourceObject> included,
      @Nullable DocumentData primaryData,
      ValidationContext context,
      @Nullable ResourceIdentity primaryCreateLid) {
    IdentityRegistry registry = new IdentityRegistry();
    registerPrimaryData(primaryData, registry);
    if (included != null) {
      for (int index = 0; index < included.size(); index++) {
        ResourceObject resource = included.get(index);
        String path = "/included/" + index;
        validateResource(
            resource, path, ResourceOccurrence.INCLUDED_RESOURCE, context, primaryCreateLid);
        registry.registerIncluded(resource, path);
        registerLinkageFromResource(resource, path, registry);
      }
    }
    ensureCanonicalUniqueIdentifierCollections(primaryData, included, registry);
    if (included == null) {
      return;
    }
    Set<ResourceIdentity> linked =
        collectLinkedIdentities(primaryData, registry, context.sparseFieldsetLinkageExemptions());
    for (ResourceIdentity identity : registry.includedIdentities()) {
      if (!linked.contains(identity)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.FULL_LINKAGE_VIOLATION,
            "/included",
            "Included resource lacks full linkage: " + identity);
      }
    }
  }

  private void registerPrimaryData(@Nullable DocumentData data, IdentityRegistry registry) {
    if (data == null) {
      return;
    }
    switch (data) {
      case DocumentData.NullData ignored -> {
        // No linkage.
      }
      case DocumentData.SingleResource(ResourceObject resource) -> {
        registry.registerPrimary(resource, PATH_DATA);
        registerLinkageFromResource(resource, PATH_DATA, registry);
      }
      case DocumentData.ResourceCollection(List<ResourceObject> resources) -> {
        // Primary identity conflicts take precedence over conflicts in relationship linkage.
        for (int index = 0; index < resources.size(); index++) {
          registry.registerPrimary(resources.get(index), PATH_DATA + "/" + index);
        }
        for (int index = 0; index < resources.size(); index++) {
          registerLinkageFromResource(resources.get(index), PATH_DATA + "/" + index, registry);
        }
      }
      case DocumentData.SingleIdentifier(ResourceIdentifier identifier) ->
          registry.registerIdentifier(identifier, PATH_DATA);
      case DocumentData.IdentifierCollection(List<ResourceIdentifier> identifiers) ->
          registry.registerIdentifiers(identifiers, PATH_DATA);
    }
  }

  private void registerLinkageFromResource(
      ResourceObject resource, String path, IdentityRegistry registry) {
    if (resource.relationships() == null) {
      return;
    }
    for (Map.Entry<String, Relationship> entry :
        resource.relationships().relationships().entrySet()) {
      RelationshipData data = entry.getValue().data();
      if (data != null) {
        String relPath = JsonPointers.child(path + PATH_RELATIONSHIPS, entry.getKey()) + PATH_DATA;
        registerLinkageFromRelationshipData(data, relPath, registry);
      }
    }
  }

  private void registerLinkageFromRelationshipData(
      RelationshipData data, String path, IdentityRegistry registry) {
    switch (data) {
      case RelationshipData.NullLinkage ignored -> {
        // No identifiers.
      }
      case RelationshipData.SingleLinkage(ResourceIdentifier identifier) ->
          registry.registerIdentifier(identifier, path);
      case RelationshipData.IdentifierCollectionLinkage(List<ResourceIdentifier> identifiers) ->
          registry.registerIdentifiers(identifiers, path);
    }
  }

  private Set<ResourceIdentity> collectLinkedIdentities(
      @Nullable DocumentData primaryData,
      IdentityRegistry registry,
      Set<ResourceIdentity> linkageExemptions) {
    Set<ResourceIdentity> linked = new HashSet<>();
    Queue<ResourceIdentity> queue = new ArrayDeque<>();
    // Sparse-fieldset exemptions are legitimate linkage roots: seeding them keeps their own
    // outbound relationships reachable so exempted subtrees stay valid while unrelated included
    // resources still require full linkage.
    for (ResourceIdentity exemption : linkageExemptions) {
      addLinked(exemption, linked, queue, registry);
    }
    collectFromPrimaryData(primaryData, linked, queue, registry);
    while (!queue.isEmpty()) {
      expandIncludedRelationships(queue.poll(), linked, queue, registry);
    }
    return linked;
  }

  private void expandIncludedRelationships(
      ResourceIdentity identity,
      Set<ResourceIdentity> linked,
      Queue<ResourceIdentity> queue,
      IdentityRegistry registry) {
    ResourceObject included = registry.resourceFor(identity);
    if (included == null || included.relationships() == null) {
      return;
    }
    for (Relationship relationship : included.relationships().relationships().values()) {
      if (relationship.data() != null) {
        collectFromRelationshipData(relationship.data(), linked, queue, registry);
      }
    }
  }

  private void collectFromPrimaryData(
      @Nullable DocumentData data,
      Set<ResourceIdentity> linked,
      Queue<ResourceIdentity> queue,
      IdentityRegistry registry) {
    if (data == null) {
      return;
    }
    switch (data) {
      case DocumentData.NullData ignored -> {
        // No linkage from explicit null primary data.
      }
      case DocumentData.SingleResource(ResourceObject resource) ->
          collectFromResource(resource, linked, queue, registry);
      case DocumentData.ResourceCollection(List<ResourceObject> resources) -> {
        for (ResourceObject resource : resources) {
          collectFromResource(resource, linked, queue, registry);
        }
      }
      case DocumentData.SingleIdentifier(ResourceIdentifier identifier) ->
          addLinked(identifier.identityKey(), linked, queue, registry);
      case DocumentData.IdentifierCollection(List<ResourceIdentifier> identifiers) -> {
        for (ResourceIdentifier identifier : identifiers) {
          addLinked(identifier.identityKey(), linked, queue, registry);
        }
      }
    }
  }

  private void collectFromResource(
      ResourceObject resource,
      Set<ResourceIdentity> linked,
      Queue<ResourceIdentity> queue,
      IdentityRegistry registry) {
    addLinked(resource.identityKey(), linked, queue, registry);
    if (resource.relationships() == null) {
      return;
    }
    for (Relationship relationship : resource.relationships().relationships().values()) {
      if (relationship.data() != null) {
        collectFromRelationshipData(relationship.data(), linked, queue, registry);
      }
    }
  }

  private void collectFromRelationshipData(
      @Nullable RelationshipData data,
      Set<ResourceIdentity> linked,
      Queue<ResourceIdentity> queue,
      IdentityRegistry registry) {
    if (data == null) {
      return;
    }
    switch (data) {
      case RelationshipData.NullLinkage ignored -> {
        // Explicit null linkage contributes no identifiers.
      }
      case RelationshipData.SingleLinkage(ResourceIdentifier identifier) ->
          addLinked(identifier.identityKey(), linked, queue, registry);
      case RelationshipData.IdentifierCollectionLinkage(List<ResourceIdentifier> identifiers) -> {
        for (ResourceIdentifier identifier : identifiers) {
          addLinked(identifier.identityKey(), linked, queue, registry);
        }
      }
    }
  }

  private void addLinked(
      @Nullable ResourceIdentity identity,
      Set<ResourceIdentity> linked,
      Queue<ResourceIdentity> queue,
      IdentityRegistry registry) {
    if (identity == null) {
      return;
    }
    ResourceIdentity canonical = registry.canonicalIdentity(identity);
    if (linked.add(canonical)) {
      queue.add(canonical);
    }
  }

  /**
   * Link-site inputs for link-name and pagination checks. Bundles only the values consumed by link
   * helpers; operation, endpoint role, resource occurrence, and extension/profile policy stay
   * separate parameters.
   */
  private record LinkSite(
      LinksContext linksContext,
      @Nullable String resourceType,
      @Nullable String relationshipName,
      @Nullable DocumentData primaryData,
      @Nullable RelationshipData relationshipData) {}

  private void validateLinks(
      @Nullable Links links, String path, ValidationContext context, LinkSite site) {
    if (links == null) {
      return;
    }
    validateAdditionalMembers(links.additionalMembers(), path, context);
    for (Map.Entry<String, @Nullable Link> entry : links.links().entrySet()) {
      validateLinkValue(entry.getValue(), JsonPointers.child(path, entry.getKey()), context);
      validateLinkEntry(entry.getKey(), path, context, site);
    }
  }

  private void validateLinkValue(@Nullable Link link, String path, ValidationContext context) {
    if (!(link instanceof Link.ObjectLink objectLink)) {
      return;
    }
    validateAdditionalMembers(objectLink.additionalMembers(), path, context);
    if (objectLink.meta() != null) {
      validateMeta(objectLink.meta(), path + PATH_META, context);
    }
    if (objectLink.describedby() != null) {
      validateLinkValue(
          objectLink.describedby(), JsonPointers.child(path, JsonApiMembers.DESCRIBEDBY), context);
    }
  }

  private void validateLinkEntry(
      String name, String path, ValidationContext context, LinkSite site) {
    if (MemberNames.isExtensionMember(name)) {
      String namespace = name.substring(0, name.indexOf(':'));
      if (!context.allowedExtensionNamespaces().contains(namespace)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.DISALLOWED_ADDITIONAL_MEMBER,
            JsonPointers.child(path, name),
            "Extension namespace not allowed: " + namespace);
      }
    } else {
      if (!SyntaxValidators.isValidLinkRelation(name)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.INVALID_LINK_RELATION,
            JsonPointers.child(path, name),
            "Invalid link relation name: " + name);
      }
      if (!isAllowedLinkName(name, context, site)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.INVALID_LINKS_CONTEXT,
            JsonPointers.child(path, name),
            "Non-standard link in context " + site.linksContext() + ": " + name);
      }
    }
    if (!JsonApiMembers.PAGINATION_LINKS.contains(name)) {
      return;
    }
    validatePaginationLink(name, path, context, site);
  }

  private void validatePaginationLink(
      String name, String path, ValidationContext context, LinkSite site) {
    if (site.linksContext() == LinksContext.TOP_LEVEL) {
      if (!isCollectionPrimaryData(site.primaryData())) {
        throw new JsonApiValidationException(
            ValidationRuleCode.PAGINATION_REQUIRES_COLLECTION,
            JsonPointers.child(path, name),
            "Top-level pagination link requires collection primary data");
      }
      return;
    }
    String relationshipName = site.relationshipName();
    if (site.linksContext() != LinksContext.RELATIONSHIP || relationshipName == null) {
      return;
    }
    RelationshipData relationshipData = site.relationshipData();
    if (relationshipData != null) {
      switch (relationshipData) {
        case RelationshipData.IdentifierCollectionLinkage ignored -> {
          // Proven to-many: pagination allowed.
        }
        case RelationshipData.NullLinkage ignored ->
            throw paginationRequiresCollection(path, name, relationshipName);
        case RelationshipData.SingleLinkage ignored ->
            throw paginationRequiresCollection(path, name, relationshipName);
      }
      return;
    }
    String resourceType = site.resourceType();
    if (resourceType != null
        && context.relationshipPaginationHint(resourceType, relationshipName).orElse(null)
            == RelationshipCardinality.TO_ONE) {
      throw paginationRequiresCollection(path, name, relationshipName);
    }
  }

  private static JsonApiValidationException paginationRequiresCollection(
      String path, String name, String relationshipName) {
    return new JsonApiValidationException(
        ValidationRuleCode.PAGINATION_REQUIRES_COLLECTION,
        JsonPointers.child(path, name),
        "Relationship pagination requires collection linkage: " + relationshipName);
  }

  private static boolean isCollectionPrimaryData(@Nullable DocumentData data) {
    return data instanceof DocumentData.ResourceCollection
        || data instanceof DocumentData.IdentifierCollection;
  }

  private boolean isAllowedLinkName(String name, ValidationContext context, LinkSite site) {
    if (site.linksContext() == LinksContext.TOP_LEVEL && JsonApiMembers.RELATED.equals(name)) {
      // Top-level related is permitted only when primary data actually represents a
      // relationship: the relationship endpoint role with a present primary-data member.
      // Explicit null linkage counts as present; absent data has no primary data to satisfy
      // the condition, so even the relationship role rejects it. Allowed profile member
      // names never override this restriction.
      return context.primaryDataContext() == PrimaryDataContext.RELATIONSHIP
          && site.primaryData() != null;
    }
    return Links.standardMembers(site.linksContext()).contains(name)
        || context.allowedProfileMemberNames().contains(name);
  }

  private void validateAdditionalMembers(
      Map<String, @Nullable Object> members, String basePath, ValidationContext context) {
    for (Map.Entry<String, @Nullable Object> entry : members.entrySet()) {
      validateAdditionalMember(entry.getKey(), basePath, context);
    }
  }

  private void validateAdditionalMember(String name, String basePath, ValidationContext context) {
    if (MemberNames.isAtMember(name)) {
      return;
    }
    if (MemberNames.isExtensionMember(name)) {
      String namespace = name.substring(0, name.indexOf(':'));
      if (!context.allowedExtensionNamespaces().contains(namespace)) {
        throw new JsonApiValidationException(
            ValidationRuleCode.DISALLOWED_ADDITIONAL_MEMBER,
            JsonPointers.child(basePath, name),
            "Extension namespace not allowed: " + namespace);
      }
      return;
    }
    if (!context.allowedProfileMemberNames().contains(name)) {
      throw new JsonApiValidationException(
          ValidationRuleCode.UNKNOWN_ADDITIONAL_MEMBER,
          JsonPointers.child(basePath, name),
          "Unknown unnamespaced member: " + name);
    }
  }

  /** One-to-one id↔lid bindings with each resource stored once under its canonical identity. */
  private static final class IdentityRegistry {
    private final Map<ResourceIdentity, ResourceObject> resourcesByCanonical = new HashMap<>();
    private final Map<ResourceIdentity, ResourceIdentity> idToLid = new HashMap<>();
    private final Map<ResourceIdentity, ResourceIdentity> lidToId = new HashMap<>();
    private final Set<ResourceIdentity> includedCanonical = new HashSet<>();

    void registerPrimary(ResourceObject resource, String path) {
      registerResource(resource, path, false);
    }

    void registerIncluded(ResourceObject resource, String path) {
      if (!resource.hasId() && !resource.hasLid()) {
        throw new JsonApiValidationException(
            ValidationRuleCode.INCLUDED_RESOURCE_IDENTITY_REQUIRED,
            path,
            "Included resource requires id or lid");
      }
      registerResource(resource, path, true);
    }

    void registerIdentifiers(List<ResourceIdentifier> identifiers, String path) {
      for (int index = 0; index < identifiers.size(); index++) {
        registerIdentifier(identifiers.get(index), path + "/" + index);
      }
    }

    void registerIdentifier(ResourceIdentifier identifier, String path) {
      if (identifier.hasId() && identifier.hasLid()) {
        bindIdLidPair(
            identifier.identityKey(),
            ResourceIdentity.ofLid(identifier.type(), Objects.requireNonNull(identifier.lid())),
            path);
      }
    }

    private void registerResource(ResourceObject resource, String path, boolean included) {
      ResourceIdentity identity = resource.identityKey();
      if (identity == null) {
        return;
      }
      if (resource.hasId() && resource.hasLid()) {
        bindIdLidPair(
            identity,
            ResourceIdentity.ofLid(resource.type(), Objects.requireNonNull(resource.lid())),
            path);
      }
      ResourceIdentity canonical = canonicalIdentity(identity);
      if (resourcesByCanonical.putIfAbsent(canonical, resource) != null) {
        throw duplicateIdentity(path, canonical);
      }
      if (included) {
        includedCanonical.add(canonical);
      }
    }

    private void bindIdLidPair(ResourceIdentity id, ResourceIdentity lid, String path) {
      ResourceIdentity existingLid = idToLid.putIfAbsent(id, lid);
      ResourceIdentity existingId = lidToId.putIfAbsent(lid, id);
      if ((existingLid != null && !existingLid.equals(lid))
          || (existingId != null && !existingId.equals(id))) {
        throw inconsistent(path, lid);
      }

      // A later relationship may bind a lid-only primary create resource to its id.
      ResourceObject provisional = resourcesByCanonical.remove(lid);
      if (provisional != null && resourcesByCanonical.putIfAbsent(id, provisional) != null) {
        throw duplicateIdentity(path, id);
      }
    }

    private static JsonApiValidationException inconsistent(String path, ResourceIdentity alias) {
      return new JsonApiValidationException(
          ValidationRuleCode.INCONSISTENT_LOCAL_IDENTIFIER,
          path,
          "Inconsistent local identifier: " + alias);
    }

    boolean hasAliases() {
      return !lidToId.isEmpty();
    }

    ResourceIdentity canonicalIdentity(ResourceIdentity identity) {
      return lidToId.getOrDefault(identity, identity);
    }

    @Nullable ResourceObject resourceFor(ResourceIdentity canonical) {
      return resourcesByCanonical.get(canonical);
    }

    Set<ResourceIdentity> includedIdentities() {
      return includedCanonical;
    }
  }
}
