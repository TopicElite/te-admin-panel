package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.security.IpRange
import de.topicelite.admin_panel.services.fivem.BridgeKeys
import de.topicelite.admin_panel.services.fivem.BridgeOrigin
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.utils.Slugs
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** A server was created, changed or deleted. Published inside the transaction, carries no secrets. */
data class GameServerChangedEvent(val serverId: Long, val serverKey: ServerKey, val deleted: Boolean)

/** Cleans up what belongs to a server before its row is deleted. */
fun interface GameServerDeletionListener {
    fun beforeDelete(server: GameServer)
}

sealed interface GameServerSaveResult {
    /** [notes] name consequences the person did not ask for, e.g. a host key that has to be confirmed again. */
    data class Saved(val server: GameServer, val notes: List<UiMessage>) : GameServerSaveResult
    data class Rejected(val problems: List<UiMessage>) : GameServerSaveResult
}

/** Creates, changes and deletes the servers; every change goes through [GameServerAuditTrail]. */
@Service
class GameServerService(
    private val repository: GameServerRepository,
    auditRepository: PanelAuditEntryRepository,
    private val connections: GameServerConnections,
    private val validator: GameServerValidator,
    private val events: ApplicationEventPublisher,
    private val deletionListeners: List<GameServerDeletionListener>,
) {
    private val audit = GameServerAuditTrail(auditRepository)

    fun all(): List<GameServer> = repository.findAllByOrderBySortOrderAscIdAsc()

    fun find(key: ServerKey?): GameServer? = key?.let { repository.findByKey(it.value) }

    /** The server whose game database and bridge the panel uses for game data. Cached in [PrimaryServer]. */
    fun primary(): GameServer? = all().firstOrNull { it.primaryServer }

    @Transactional
    fun create(form: GameServerForm, actor: String): GameServerSaveResult {
        val others = all()
        val server = GameServer()
        form.applyTo(server)
        val problems = validator.problems(server, others)
        if (problems.isNotEmpty()) return GameServerSaveResult.Rejected(problems)

        server.key = freeKey(server.name, others).value
        server.primaryServer = others.isEmpty()
        storeSecrets(server, form)
        stamp(server, actor)
        val saved = repository.save(server)
        audit.created(saved, actor)
        if (form.primaryServer) makePrimary(saved, actor)
        publish(saved, deleted = false)
        return GameServerSaveResult.Saved(saved, emptyList())
    }

    @Transactional
    fun update(key: ServerKey, form: GameServerForm, actor: String): GameServerSaveResult? {
        val server = find(key) ?: return null
        val others = all().filter { it.id != server.id }
        val candidate = GameServer().also { form.applyTo(it) }
        val problems = validator.problems(candidate, others)
        if (problems.isNotEmpty()) return GameServerSaveResult.Rejected(problems)

        val before = audit.snapshot(server)
        val notes = forgetWhatNoLongerFits(server, candidate, form, actor)
        form.applyTo(server)
        storeSecrets(server, form).forEach { audit.secretReplaced(server, it, actor) }
        stamp(server, actor)
        val saved = repository.save(server)
        audit.fieldChanges(saved, before, actor)
        if (form.primaryServer) makePrimary(saved, actor)
        publish(saved, deleted = false)
        return GameServerSaveResult.Saved(saved, notes)
    }

    @Transactional
    fun clearSecret(key: ServerKey, secret: GameServerSecret, actor: String) {
        val server = find(key) ?: return
        if (!secret.isSet(server)) return
        dropSecret(server, secret, actor)
        stamp(server, actor)
        repository.save(server)
        publish(server, deleted = false)
    }

    /**
     * Makes a new bridge key from a secure random source, stores it encrypted like every secret and returns it
     * in plain text **once**, to be shown to the person who asked and copied into `set te_bridge_key`. The old
     * key stops working at once. `null` when the server does not exist.
     */
    @Transactional
    fun generateBridgeKey(key: ServerKey, actor: String): String? {
        val server = find(key) ?: return null
        val plain = BridgeKeys.generate()
        val replaced = GameServerSecret.BRIDGE_KEY.isSet(server)
        GameServerSecret.BRIDGE_KEY.set(server, connections.conceal(plain))
        if (replaced) audit.secretReplaced(server, GameServerSecret.BRIDGE_KEY, actor) else audit.secretAdded(server, GameServerSecret.BRIDGE_KEY, actor)
        stamp(server, actor)
        repository.save(server)
        publish(server, deleted = false)
        return plain
    }

    /** The two switches of a server that is not the main server: check bans on connect, take team actions. */
    @Transactional
    fun updateMultiServer(key: ServerKey, enforceBans: Boolean, recordTeamActions: Boolean, actor: String): Boolean {
        val server = find(key) ?: return false
        val before = audit.snapshot(server)
        server.enforceBans = enforceBans
        server.recordTeamActions = recordTeamActions
        stamp(server, actor)
        repository.save(server)
        audit.fieldChanges(server, before, actor)
        publish(server, deleted = false)
        return true
    }

    /**
     * Adds [address] to the allowed senders of the bridge. Only an address the panel has just refused for
     * this server with a valid signature ([refusedAddress], from `BridgeRefusals`) qualifies, so the button
     * cannot be turned into "allow anything"; other entries go through the form and its validator.
     */
    @Transactional
    fun allowBridgeSource(key: ServerKey, address: String, refusedAddress: String?, actor: String): Boolean {
        val server = find(key) ?: return false
        if (refusedAddress == null || address != refusedAddress) return false
        val entry = IpRange.literal(address)?.hostAddress ?: return false
        val before = audit.snapshot(server)
        val updated = BridgeOrigin.withAddress(server.bridgeAllowedSources, entry)
        if (updated.length > BridgeOrigin.MAX_LENGTH) return false
        server.bridgeAllowedSources = updated
        stamp(server, actor)
        repository.save(server)
        audit.fieldChanges(server, before, actor)
        publish(server, deleted = false)
        return true
    }

    /** Stores host keys a person has compared. Replaces the previous ones. */
    @Transactional
    fun confirmHostKeys(key: ServerKey, hostKeys: List<HostKey>, actor: String) {
        val server = find(key) ?: return
        val before = server.sshHostKeys
        server.sshHostKeys = HostKey.format(hostKeys)
        stamp(server, actor)
        repository.save(server)
        audit.hostKeysChanged(server, before, server.sshHostKeys, actor)
        publish(server, deleted = false)
    }

    /** Stores the framework te_bridge reported in its health answer. Not audited: nobody sets it by hand. */
    @Transactional
    fun recordFramework(key: ServerKey, framework: GameFramework?) {
        val server = find(key) ?: return
        if (server.framework == framework) return
        server.framework = framework
        repository.save(server)
        publish(server, deleted = false)
    }

    /**
     * Stores what te_bridge reported per integration area ([DetectedIntegrations]); null = the bridge sent no
     * list, then nothing is shown. Not audited: nobody sets it by hand.
     */
    @Transactional
    fun recordIntegrations(key: ServerKey, integrations: List<DetectedIntegration>?) {
        val server = find(key) ?: return
        server.integrations = DetectedIntegrations.write(integrations)
        server.integrationsReportedAt = integrations?.let { utcNow() }
        repository.save(server)
    }

    /**
     * Stores the resources te_bridge reported as started ([RunningResources]); `null` = a bridge that sends
     * none, then the schema mapping guesses from the tables. A changed list rebuilds the schema of the server.
     */
    @Transactional
    fun recordResources(key: ServerKey, resources: List<RunningResource>?) {
        val server = find(key) ?: return
        val json = RunningResources.write(resources)
        if (server.resources == json) return
        server.resources = json
        repository.save(server)
        publish(server, deleted = false)
    }

    /**
     * Stores the newer releases te_bridge found for running resources ([ResourceUpdates]); `null` = a bridge that
     * sends none, then the panel shows none. Not audited and no schema rebuild: it is only shown.
     */
    @Transactional
    fun recordResourceUpdates(key: ServerKey, updates: List<ResourceUpdate>?) {
        val server = find(key) ?: return
        val json = ResourceUpdates.write(updates)
        if (server.resourceUpdates == json) return
        server.resourceUpdates = json
        repository.save(server)
    }

    /** The character key format te_bridge reported; `null` = a bridge that reports none. */
    @Transactional
    fun recordCharacterIdFormat(key: ServerKey, format: String?) {
        val server = find(key) ?: return
        server.characterIdFormat = format?.trim()?.take(MAX_CHARACTER_ID_FORMAT)?.ifEmpty { null }
        repository.save(server)
    }

    @Transactional
    fun delete(key: ServerKey, actor: String): Boolean {
        val server = find(key) ?: return false
        deletionListeners.forEach { it.beforeDelete(server) }
        repository.delete(server)
        repository.flush()
        audit.deleted(server, actor)
        if (server.primaryServer) all().firstOrNull()?.let { makePrimary(it, actor) }
        publish(server, deleted = true)
        return true
    }

    /**
     * A changed address must not receive the secret or inherit the trust of the old one: otherwise
     * pointing a server to another host would be enough to read out a stored password.
     */
    private fun forgetWhatNoLongerFits(server: GameServer, candidate: GameServer, form: GameServerForm, actor: String): List<UiMessage> =
        listOfNotNull(forgetHostKeysOfOtherHost(server, candidate, actor)) +
            GameServerSecret.entries.mapNotNull { forgetSecretOfOtherRecipient(server, candidate, form, it, actor) }

    private fun forgetHostKeysOfOtherHost(server: GameServer, candidate: GameServer, actor: String): UiMessage? {
        if (server.sshHostKeys == null || (server.sshHost == candidate.sshHost && server.sshPort == candidate.sshPort)) return null
        audit.hostKeysChanged(server, server.sshHostKeys, null, actor)
        server.sshHostKeys = null
        return UiMessage("server.note.host-changed")
    }

    private fun forgetSecretOfOtherRecipient(
        server: GameServer,
        candidate: GameServer,
        form: GameServerForm,
        secret: GameServerSecret,
        actor: String,
    ): UiMessage? {
        val keepsRecipient = secret.recipient(server) == secret.recipient(candidate)
        if (!secret.isSet(server) || form.secret(secret).isNotBlank() || keepsRecipient) return null
        dropSecret(server, secret, actor)
        return UiMessage("server.note.secret-dropped", UiMessage(secret.labelKey))
    }

    private fun storeSecrets(server: GameServer, form: GameServerForm): List<GameServerSecret> =
        GameServerSecret.entries.filter { form.secret(it).isNotBlank() }.onEach { secret ->
            secret.set(server, connections.conceal(form.secret(secret)))
        }

    private fun dropSecret(server: GameServer, secret: GameServerSecret, actor: String) {
        secret.set(server, null)
        audit.secretDropped(server, secret, actor)
    }

    private fun makePrimary(server: GameServer, actor: String) {
        if (server.primaryServer) return
        val former = all().filter { it.primaryServer && it.id != server.id }
        former.forEach { it.primaryServer = false }
        repository.saveAll(former)
        server.primaryServer = true
        repository.save(server)
        audit.becamePrimary(server, former.firstOrNull(), actor)
    }

    private fun stamp(server: GameServer, actor: String) {
        server.updatedAt = utcNow()
        server.updatedBy = actor
    }

    private fun publish(server: GameServer, deleted: Boolean) =
        events.publishEvent(GameServerChangedEvent(server.id!!, server.serverKey, deleted))

    private fun freeKey(name: String, others: List<GameServer>): ServerKey =
        ServerKey(Slugs.free(slug(name), MAX_KEY, others.map { it.key }.toSet() + RESERVED_KEYS))

    companion object {
        private const val MAX_KEY = ServerKey.MAX_LENGTH
        private const val MAX_CHARACTER_ID_FORMAT = 60

        /** Path segments next to `{key}` in `/settings/servers/…` and `/api/v1/txadmin/…`. */
        private val RESERVED_KEYS = setOf("new", "servers")

        /** `Mein Server 1` → `mein-server-1`. */
        fun slug(name: String): String = Slugs.of(name, MAX_KEY, "server")
    }
}
