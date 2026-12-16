package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.utils.Slugs
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

sealed interface LoginProviderSaveResult {
    /** [notes] name consequences the person did not ask for, e.g. links that were dropped. */
    data class Saved(val provider: LoginProvider, val notes: List<UiMessage>) : LoginProviderSaveResult
    data class Rejected(val problems: List<UiMessage>) : LoginProviderSaveResult
}

/**
 * Creates, changes and deletes login providers and unlinks identities; every change goes through
 * [LoginAuditTrail]. Only owners call this (`LoginProviderController`). Docs: `docs/login-providers.md`.
 */
@Service
class LoginProviderService(
    private val providers: LoginProviderRepository,
    private val groups: LoginProviderGroupRepository,
    private val identities: UserLoginIdentityRepository,
    private val toolGroups: ToolPermissionGroupRepository,
    auditRepository: PanelAuditEntryRepository,
    private val cipher: SecretCipher,
    private val events: ApplicationEventPublisher,
) {
    private val audit = LoginAuditTrail(auditRepository)

    fun all(): List<LoginProvider> = providers.findAllByOrderBySortOrderAscIdAsc()

    fun find(registrationId: RegistrationId?): LoginProvider? = registrationId?.let { providers.findByRegistrationId(it.value) }

    fun mappings(provider: LoginProvider): List<LoginProviderGroup> =
        provider.id?.let(groups::findAllByProviderIdOrderBySortOrderAscIdAsc).orEmpty()

    fun identities(provider: LoginProvider): List<UserLoginIdentity> = identities.findAllByProviderOrderByLinkedAtDesc(provider.registrationId)

    fun identityCount(provider: LoginProvider): Long = identities.countByProvider(provider.registrationId)

    @Transactional
    fun create(form: LoginProviderForm, actor: String): LoginProviderSaveResult {
        val resolved = resolveMappings(form)
        val problems = form.problems() + resolved.problems
        if (problems.isNotEmpty()) return LoginProviderSaveResult.Rejected(problems)

        val provider = LoginProvider()
        form.applyTo(provider)
        provider.registrationId = freeId(provider.name).value
        form.clientSecret.trim().takeIf { it.isNotEmpty() }?.let { provider.clientSecretCipher = cipher.encrypt(it) }
        stamp(provider, actor)
        val saved = providers.save(provider)
        audit.providerCreated(saved, actor)
        replaceMappings(saved, resolved.mappings, actor)
        publish(saved)
        return LoginProviderSaveResult.Saved(saved, emptyList())
    }

    @Transactional
    fun update(registrationId: RegistrationId, form: LoginProviderForm, actor: String): LoginProviderSaveResult? {
        val provider = find(registrationId) ?: return null
        val resolved = resolveMappings(form)
        val problems = form.problems() + resolved.problems
        if (problems.isNotEmpty()) return LoginProviderSaveResult.Rejected(problems)

        val before = audit.snapshot(provider)
        val sourceBefore = provider.identitySource
        val recipientBefore = secretRecipient(provider)
        form.applyTo(provider)
        val newSecret = form.clientSecret.trim()
        val secretNote = if (newSecret.isNotEmpty()) {
            storeSecret(provider, newSecret, before, actor)
            null
        } else {
            dropSecretOfOtherRecipient(provider, recipientBefore, actor)
        }
        val notes = listOfNotNull(secretNote, dropLinksOfOtherSource(provider, sourceBefore, actor))
        stamp(provider, actor)
        val saved = providers.save(provider)
        audit.fieldChanges(saved, before, actor)
        replaceMappings(saved, resolved.mappings, actor)
        publish(saved)
        return LoginProviderSaveResult.Saved(saved, notes)
    }

    @Transactional
    fun clearSecret(registrationId: RegistrationId, actor: String) {
        val provider = find(registrationId) ?: return
        if (!provider.hasSecret) return
        provider.clientSecretCipher = null
        stamp(provider, actor)
        providers.save(provider)
        audit.secretDropped(provider, actor)
        publish(provider)
    }

    /** Deletes the provider with its group mappings and every identity linked through it. */
    @Transactional
    fun delete(registrationId: RegistrationId, actor: String): Boolean {
        val provider = find(registrationId) ?: return false
        identities.deleteAllByProvider(provider.registrationId)
        groups.deleteAllByProviderId(provider.id!!)
        providers.delete(provider)
        providers.flush()
        audit.providerDeleted(provider, actor)
        publish(provider)
        return true
    }

    /** Removes one link; the person links again at the next login through the provider. */
    @Transactional
    fun unlink(registrationId: RegistrationId, identityId: Long, actor: String): Boolean {
        val identity = identities.findById(identityId).orElse(null)?.takeIf { it.provider == registrationId.value } ?: return false
        identities.delete(identity)
        audit.identityUnlinked(registrationId, identity.user.discordId, actor)
        return true
    }

    /** A tool group is deleted: its mappings go with it. */
    @Transactional
    fun detachToolGroup(toolGroupId: Long) = groups.deleteAllByToolGroupId(toolGroupId)

    private fun storeSecret(provider: LoginProvider, secret: String, before: Map<String, String?>, actor: String) {
        provider.clientSecretCipher = cipher.encrypt(secret)
        audit.secretStored(provider, before, actor)
    }

    /** Pointing the provider elsewhere must not hand the stored secret to the new address. */
    private fun dropSecretOfOtherRecipient(provider: LoginProvider, recipientBefore: String, actor: String): UiMessage? {
        if (!provider.hasSecret || secretRecipient(provider) == recipientBefore) return null
        provider.clientSecretCipher = null
        audit.secretDropped(provider, actor)
        return UiMessage("login-provider.note.secret-dropped")
    }

    /** Subjects are unique only within one identity source: links of the old source prove nothing. */
    private fun dropLinksOfOtherSource(provider: LoginProvider, sourceBefore: String, actor: String): UiMessage? {
        if (provider.identitySource == sourceBefore) return null
        val dropped = identities.countByProvider(provider.registrationId)
        if (dropped == 0L) return null
        identities.deleteAllByProvider(provider.registrationId)
        audit.linksDropped(provider, dropped, actor)
        return UiMessage("login-provider.note.links-dropped", dropped)
    }

    private data class ResolvedMappings(val mappings: List<Pair<String, ToolPermissionGroup>>, val problems: List<UiMessage>)

    private fun resolveMappings(form: LoginProviderForm): ResolvedMappings {
        val byName = toolGroups.findAll().associateBy { it.name.trim().lowercase() }
        val problems = mutableListOf<UiMessage>()
        val mappings = form.mappings().mapNotNull { mapping ->
            val group = byName[mapping.toolGroup.lowercase()]
            if (group == null) problems += UiMessage("login-provider.problem.mapping-unknown-tool-group", mapping.toolGroup)
            group?.let { mapping.group to it }
        }
        return ResolvedMappings(mappings, problems)
    }

    private fun replaceMappings(provider: LoginProvider, wanted: List<Pair<String, ToolPermissionGroup>>, actor: String) {
        val current = mappings(provider)
        val before = describeMappings(current.map { it.groupName to it.toolGroup.name })
        val after = describeMappings(wanted.map { it.first to it.second.name })
        if (before == after) return
        groups.deleteAll(current)
        groups.flush()
        wanted.forEachIndexed { index, (group, toolGroup) ->
            groups.save(LoginProviderGroup(provider = provider, groupName = group, toolGroup = toolGroup, sortOrder = index))
        }
        audit.mappingsChanged(provider, before, after, actor)
    }

    private fun describeMappings(mappings: List<Pair<String, String>>): String? =
        mappings.joinToString(", ") { "${it.first} = ${it.second}" }.ifEmpty { null }

    private fun secretRecipient(provider: LoginProvider): String = when (provider.kind) {
        LoginProviderKind.OIDC -> provider.issuerUri.orEmpty() + "|" + provider.discoveryUri.orEmpty()
        LoginProviderKind.OAUTH2 -> provider.tokenUri.orEmpty()
    }

    private fun freeId(name: String): RegistrationId =
        RegistrationId(Slugs.free(slug(name), MAX_ID, all().map { it.registrationId }.toSet() + RESERVED_IDS))

    private fun stamp(provider: LoginProvider, actor: String) {
        provider.updatedAt = utcNow()
        provider.updatedBy = actor
    }

    private fun publish(provider: LoginProvider) = events.publishEvent(LoginProviderChangedEvent(RegistrationId.of(provider)))

    companion object {
        private const val MAX_ID = RegistrationId.MAX_LENGTH

        /** Taken by Discord and by path segments next to `{registrationId}`. */
        val RESERVED_IDS = setOf("discord", "new", "link")

        /** `Firmen-SSO` → `firmen-sso`; never one of [RESERVED_IDS] after [freeId]. */
        fun slug(name: String): String = Slugs.of(name, MAX_ID, "sso")
    }
}
