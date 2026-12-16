package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService

/**
 * Writes changes of login providers and of linked identities to `panel_audit_log` (kind `LOGIN`). The
 * client secret appears only as a marker.
 */
class LoginAuditTrail(private val repository: PanelAuditEntryRepository) {

    fun providerCreated(provider: LoginProvider, actor: String) {
        recordProvider(provider, null, null, provider.name, actor)
        fieldChanges(provider, emptyMap(), actor)
        if (provider.hasSecret) recordProvider(provider, SECRET_FIELD, null, SettingsService.SECRET_CHANGED, actor)
    }

    fun providerDeleted(provider: LoginProvider, actor: String) = recordProvider(provider, null, provider.name, null, actor)

    /** The audited fields as text, the secret as a marker; hand the result to [fieldChanges] after the change. */
    fun snapshot(provider: LoginProvider): Map<String, String?> =
        AUDITED_FIELDS.mapValues { (_, read) -> read(provider) } +
            (if (provider.hasSecret) mapOf(SECRET_FIELD to SettingsService.SECRET_MARKER) else emptyMap())

    /** Every field except the secret, which has its own entries. */
    fun fieldChanges(provider: LoginProvider, before: Map<String, String?>, actor: String) {
        snapshot(provider).filterKeys { it != SECRET_FIELD }.filter { (field, value) -> value != before[field] }
            .forEach { (field, value) -> recordProvider(provider, field, before[field], value, actor) }
    }

    /** [before] from [snapshot]: tells whether a secret was replaced or added. */
    fun secretStored(provider: LoginProvider, before: Map<String, String?>, actor: String) {
        val old = if (before.containsKey(SECRET_FIELD)) SettingsService.SECRET_MARKER else null
        recordProvider(provider, SECRET_FIELD, old, SettingsService.SECRET_CHANGED, actor)
    }

    fun secretDropped(provider: LoginProvider, actor: String) =
        recordProvider(provider, SECRET_FIELD, SettingsService.SECRET_MARKER, null, actor)

    fun linksDropped(provider: LoginProvider, count: Long, actor: String) =
        recordProvider(provider, IDENTITIES_FIELD, "$count", null, actor)

    fun mappingsChanged(provider: LoginProvider, before: String?, after: String?, actor: String) =
        recordProvider(provider, MAPPINGS_FIELD, before, after, actor)

    fun identityLinked(registrationId: RegistrationId, discordId: DiscordId, actor: String) =
        record(identitySubject(registrationId, discordId), null, LINKED, actor)

    fun identityUnlinked(registrationId: RegistrationId, discordId: DiscordId, actor: String) =
        record(identitySubject(registrationId, discordId), LINKED, null, actor)

    private fun recordProvider(provider: LoginProvider, field: String?, old: String?, new: String?, actor: String) =
        record(listOfNotNull(PROVIDER_PREFIX + provider.registrationId, field).joinToString(":"), old, new, actor)

    private fun record(subject: String, old: String?, new: String?, actor: String) {
        repository.save(PanelAuditEntry(kind = AuditKind.LOGIN, subject = subject, oldValue = old, newValue = new, changedBy = actor))
    }

    private fun identitySubject(registrationId: RegistrationId, discordId: DiscordId) = "$IDENTITY_PREFIX$registrationId:$discordId"

    private companion object {
        const val PROVIDER_PREFIX = "provider:"
        const val IDENTITY_PREFIX = "identity:"

        /** Stored value of a link in the audit log; existing rows carry it, so it stays as it is. */
        val LINKED = StoredText.of("stored.linked")
        const val SECRET_FIELD = "clientSecret"
        const val IDENTITIES_FIELD = "identities"
        const val MAPPINGS_FIELD = "groupMappings"

        val AUDITED_FIELDS: Map<String, (LoginProvider) -> String?> = linkedMapOf(
            "name" to { it.name },
            "kind" to { it.kind.name },
            "enabled" to { it.enabled.toString() },
            "sortOrder" to { it.sortOrder.toString() },
            "clientId" to { it.clientId },
            "issuerUri" to { it.issuerUri },
            "discoveryUri" to { it.discoveryUri },
            "authorizationUri" to { it.authorizationUri },
            "tokenUri" to { it.tokenUri },
            "userInfoUri" to { it.userInfoUri },
            "scopes" to { it.scopes },
            "subjectClaim" to { it.subjectClaim },
            "nameClaim" to { it.nameClaim },
            "emailClaim" to { it.emailClaim },
            "groupsClaim" to { it.groupsClaim },
            "pkce" to { it.pkce.toString() },
            "teamSource" to { it.teamSource.name },
            "teamGroup" to { it.teamGroup },
        )
    }
}
