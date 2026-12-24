package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService

/**
 * Writes every change of a server and of its roles to `panel_audit_log` (kind `SERVER`). Secrets appear
 * only as markers, host keys only as fingerprints. The SSH and database ports count only with their host, so
 * a server without SSH or database logs no default port.
 */
class GameServerAuditTrail(private val repository: PanelAuditEntryRepository) {

    fun created(server: GameServer, actor: String) {
        record(server.key, null, null, server.name, actor)
        fieldChanges(server, emptyMap(), actor)
        GameServerSecret.entries.filter { it.isSet(server) }.forEach { secretAdded(server, it, actor) }
    }

    fun deleted(server: GameServer, actor: String) = record(server.key, null, server.name, null, actor)

    /** The audited fields as text; hand the result to [fieldChanges] after the change. */
    fun snapshot(server: GameServer): Map<String, String?> = AUDITED_FIELDS.mapValues { (_, read) -> read(server) }

    fun fieldChanges(server: GameServer, before: Map<String, String?>, actor: String) {
        snapshot(server).filter { (field, value) -> value != before[field] }
            .forEach { (field, value) -> record(server.key, field, before[field], value, actor) }
    }

    fun secretAdded(server: GameServer, secret: GameServerSecret, actor: String) =
        recordSecret(server, secret, null, SettingsService.SECRET_CHANGED, actor)

    fun secretReplaced(server: GameServer, secret: GameServerSecret, actor: String) =
        recordSecret(server, secret, SettingsService.SECRET_MARKER, SettingsService.SECRET_CHANGED, actor)

    fun secretDropped(server: GameServer, secret: GameServerSecret, actor: String) =
        recordSecret(server, secret, SettingsService.SECRET_MARKER, null, actor)

    /** [before] and [after] in the stored form of [GameServer.sshHostKeys]. */
    fun hostKeysChanged(server: GameServer, before: String?, after: String?, actor: String) =
        record(server.key, HOST_KEYS_FIELD, fingerprints(before), fingerprints(after), actor)

    fun becamePrimary(server: GameServer, former: GameServer?, actor: String) =
        record(server.key, PRIMARY_FIELD, former?.name, server.name, actor)

    fun roleChanged(role: ServerRole, before: GameServer?, after: GameServer?, actor: String) =
        record(ROLE_PREFIX + role.name, null, before?.name, after?.name, actor)

    private fun recordSecret(server: GameServer, secret: GameServerSecret, old: String?, new: String?, actor: String) =
        record(server.key, secret.name.lowercase(), old, new, actor)

    private fun record(subject: String, field: String?, old: String?, new: String?, actor: String) {
        repository.save(
            PanelAuditEntry(
                kind = AuditKind.SERVER,
                subject = listOfNotNull(subject, field).joinToString(":"),
                oldValue = old,
                newValue = new,
                changedBy = actor,
            )
        )
    }

    private fun fingerprints(stored: String?): String? =
        HostKey.parseStored(stored).takeIf { it.isNotEmpty() }?.joinToString(", ") { "${it.type} ${it.fingerprint}" }

    private companion object {
        const val HOST_KEYS_FIELD = "sshHostKeys"
        const val PRIMARY_FIELD = "primaryServer"
        const val ROLE_PREFIX = "role:"

        val AUDITED_FIELDS: Map<String, (GameServer) -> String?> = linkedMapOf(
            "name" to { it.name },
            "kind" to { it.kind.name },
            "sortOrder" to { it.sortOrder.toString() },
            "fileAccess" to { it.fileAccess.name },
            "sshHost" to { it.sshHost },
            // A port without its host is a default nobody chose: left out until the host is set
            "sshPort" to { server -> server.sshPort.toString().takeIf { !server.sshHost.isNullOrBlank() } },
            "sshUser" to { it.sshUser },
            "sshKeyPath" to { it.sshKeyPath },
            "resourcesPath" to { it.resourcesPath },
            "dataPath" to { it.dataPath },
            "txAdminProfilePath" to { it.txAdminProfilePath },
            "txAdminUrl" to { it.txAdminUrl },
            "txAdminUser" to { it.txAdminUser },
            "fxServerUrl" to { it.fxServerUrl },
            "databaseHost" to { it.databaseHost },
            "databasePort" to { server -> server.databasePort.toString().takeIf { !server.databaseHost.isNullOrBlank() } },
            "databaseName" to { it.databaseName },
            "databaseUser" to { it.databaseUser },
            "gameDbTimeZone" to { it.gameDbTimeZone },
            "bridgeUrl" to { it.bridgeUrl },
            "bridgeAllowedSources" to { it.bridgeAllowedSources },
            "enforceBans" to { it.enforceBans.toString() },
            "recordTeamActions" to { it.recordTeamActions.toString() },
        )
    }
}
