package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import com.fasterxml.jackson.annotation.JsonIgnore
import de.topicelite.admin_panel.entities.TxAdminActionLog
import de.topicelite.admin_panel.entities.TxAdminConfigFile
import de.topicelite.admin_panel.entities.TxAdminConfigRevision
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.TxAdminActionType
import de.topicelite.admin_panel.enums.TxAdminConfigAction
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.repositories.TxAdminActionLogRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigFileRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigRevisionRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigRevisionSummary
import de.topicelite.admin_panel.services.txadmin.ConfigText.decode
import de.topicelite.admin_panel.services.txadmin.ConfigText.editorText
import de.topicelite.admin_panel.services.txadmin.ConfigText.encode
import de.topicelite.admin_panel.services.txadmin.ConfigText.normalize
import de.topicelite.admin_panel.services.txadmin.ConfigText.unifiedDiff
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.CONFIG_DIR
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.NAME_PATTERN
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.SERVER_CFG
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.sha256
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * Bereich „Configs" auf `/fivem/txadmin`: `.cfg` im Datenordner der Server ansehen, bearbeiten,
 * anlegen, zurückrollen, zwischen Servern abgleichen — mit Zugriff je Datei (Tool-Gruppe oder
 * Discord-Rolle; Verwalter sehen alles). Tiefe: `docs/handbook/txadmin.md#configs`.
 *
 * **Rechte prüft dieser Service, nicht der Controller:** Wer eine Datei nicht darf, bekommt sie nicht
 * einmal in der Liste — und eine 404 statt 403 ([NotVisibleException]).
 *
 * Jede Änderung sichert vorher einen unbekannten Plattenstand als Revision und schreibt nur, wenn die
 * Datei seit dem Öffnen unverändert ist ([checkUnchanged]) — sonst war jemand anderes schneller.
 */
@Service
class TxAdminConfigService(
    private val store: TxAdminConfigFileStore,
    private val fileRepository: TxAdminConfigFileRepository,
    private val revisionRepository: TxAdminConfigRevisionRepository,
    private val groupRepository: ToolPermissionGroupRepository,
    private val actionLogRepository: TxAdminActionLogRepository,
    discordGateway: DiscordGateway,
    transactionManager: PlatformTransactionManager,
) {
    private companion object {
        const val MAX_REVISIONS_SHOWN = 100
        const val MAX_DESCRIPTION_LENGTH = 200
        const val MAX_LOG_MESSAGE_LENGTH = 2000
        val SERVER_CFG_DESCRIPTION = StoredText.of("txadmin.config.server-cfg-description")
    }

    private val logger = LoggerFactory.getLogger(TxAdminConfigService::class.java)
    private val access = ConfigAccess(fileRepository, discordGateway)
    private val logTx = TransactionTemplate(transactionManager).apply {
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
    }

    /** Nichts geschrieben; [ui] sagt warum, in der Sprache der Anfrage. */
    class ConfigException(val ui: UiMessage) : RuntimeException(ui.toString())
    /** Datei gibt es nicht oder der Nutzer darf sie nicht sehen — beides ist für ihn dasselbe. */
    class NotVisibleException : RuntimeException()

    data class ConfigRow(
        val file: TxAdminConfigFile,
        val size: Long?,
        val modifiedEpochSec: Long?,
        val groupNames: List<String>,
        /** Rollennamen; eine Rolle, die der Bot nicht (mehr) kennt, als „Rolle 123 (gelöscht)“. */
        val roleNames: List<UiMessage>,
    ) {
        val missing: Boolean get() = size == null
        /** Größe in KB für `#numbers.formatDecimal` (Trennzeichen der Seitensprache). */
        val sizeKb: Double? get() = size?.let { it / 1024.0 }
        /** Letzte Änderung für `#times.format` (Systemzeitzone). */
        val modified: java.time.Instant? get() = modifiedEpochSec?.let { java.time.Instant.ofEpochSecond(it) }
    }

    data class ListResult(val rows: List<ConfigRow>, val error: UiMessage?)

    data class Editor(
        val file: TxAdminConfigFile,
        val missing: Boolean,
        val text: String,
        val sha: String,
        val bom: Boolean,
        val crlf: Boolean,
        /** Datei weicht vom letzten Stand im Panel ab — jemand hat außerhalb geändert. */
        val changedOutside: Boolean,
        val revisions: List<TxAdminConfigRevisionSummary>,
    )

    /** [action] ist der Nachrichtenschlüssel der [TxAdminConfigAction]; den Text setzt der Controller ein. */
    data class RevisionView(val id: Long, val action: String, val content: String, val diff: String, val comment: String, val by: String?, val at: String)

    /** [ui] ist der Grund ohne Vergleich; der Controller macht daraus [message] für die Seite. */
    data class CompareView(
        val available: Boolean,
        val otherExists: Boolean,
        val identical: Boolean,
        val diff: String,
        @get:JsonIgnore val ui: UiMessage?,
        val message: String? = null,
    )

    data class SaveResult(val message: UiMessage, val warnings: List<UiMessage>)

    fun canManage(webUser: WebUser, server: GameServer): Boolean = access.canManage(webUser, server)

    fun canAccess(webUser: WebUser, file: TxAdminConfigFile, roles: Set<Long>? = null): Boolean =
        access.canAccess(webUser, file, roles)

    /** Reiter „Configs" für diesen Server zeigen? Ohne Plattenzugriff — nur Rechte und DB. */
    fun hasAnyAccess(webUser: WebUser, server: GameServer): Boolean {
        if (!store.available(server)) return false
        return canManage(webUser, server) || access.anyFileShared(webUser, server)
    }

    /** Für den Menüpunkt in `fragments/layout.html` (`@txAdminConfigService.navVisible`). */
    fun navVisible(webUser: WebUser?): Boolean = webUser != null && access.navVisible(webUser)

    /** Dateien des Servers, die der Nutzer sehen darf. Legt für neu gefundene Dateien die DB-Zeile an. */
    @Transactional
    fun list(webUser: WebUser, server: GameServer): ListResult {
        if (!store.available(server)) return ListResult(emptyList(), UiMessage("txadmin.config.unreachable", server.name))
        var error: UiMessage? = null
        val disk: List<TxAdminConfigFileStore.ConfigFileInfo>? = try {
            store.list(server)
        } catch (e: Exception) {
            logger.warn("Config list {} not readable: {}", server, e.message)
            error = storeUi(e, "txadmin.config.list-unreadable")
            null
        }
        val known = knownFiles(server, disk.orEmpty())
        val byPath = disk?.associateBy { it.path } ?: emptyMap()
        val roles = access.roleIds(webUser)
        val rows = known
            .filter { canAccess(webUser, it, roles) }
            // Eine Datei, die auf der Platte fehlt, zeigen wir nur Verwaltern (zum Aufräumen der Rechte).
            .filter { disk == null || it.path in byPath || canManage(webUser, server) }
            .sortedWith(compareBy({ it.path != SERVER_CFG }, { it.path }))
            .map { f ->
                val info = byPath[f.path]
                ConfigRow(f, info?.size, info?.modifiedEpochSec, f.groups.map { it.name }.sorted(), access.roleMessages(f.discordRoleIds))
            }
        return ListResult(rows, error)
    }

    /** Die DB-Zeilen des Servers, ergänzt um Dateien, die erst auf der Platte stehen. */
    private fun knownFiles(server: GameServer, disk: List<TxAdminConfigFileStore.ConfigFileInfo>): Collection<TxAdminConfigFile> {
        val known = fileRepository.findAllByServerId(server.id!!).associateBy { it.path }.toMutableMap()
        disk.filter { it.path !in known }.forEach { info ->
            known[info.path] = fileRepository.save(TxAdminConfigFile(server = server, path = info.path,
                description = if (info.path == SERVER_CFG) SERVER_CFG_DESCRIPTION else ""))
        }
        return known.values
    }

    private fun storeUi(e: Exception, fallbackKey: String): UiMessage =
        (e as? TxAdminConfigFileStore.StoreException)?.ui
            ?: e.message?.let { UiMessage("txadmin.text", it) } ?: UiMessage(fallbackKey)

    /** Datei laden, die der Nutzer sehen darf — sonst [NotVisibleException]. */
    fun requireFile(webUser: WebUser, server: GameServer, id: Long): TxAdminConfigFile {
        val file = fileRepository.findById(id).orElse(null) ?: throw NotVisibleException()
        if (file.server != server || !canAccess(webUser, file)) throw NotVisibleException()
        return file
    }

    fun editor(webUser: WebUser, server: GameServer, id: Long): Editor {
        val file = requireFile(webUser, server, id)
        val bytes = store.read(server, file.path)
        val revisions = revisionRepository.summaries(file.id!!, PageRequest.of(0, MAX_REVISIONS_SHOWN))
        if (bytes == null) return Editor(file, true, "", "", false, false, false, revisions)
        val d = decode(bytes)
        val sha = sha256(bytes)
        val last = revisionRepository.findFirstByFileIdOrderByCreatedAtDescIdDesc(file.id!!)
        return Editor(file, false, editorText(d), sha, d.bom, d.crlf, last != null && last.sha256 != sha, revisions)
    }

    /** [timePattern]: Datumsformat der Seitensprache (`format.date-time-seconds`). */
    fun revision(webUser: WebUser, server: GameServer, id: Long, revisionId: Long, timePattern: String): RevisionView {
        val file = requireFile(webUser, server, id)
        val r = revisionRepository.findByIdAndFileId(revisionId, file.id!!) ?: throw NotVisibleException()
        return RevisionView(r.id!!, r.action.labelKey, editorText(r.content.toByteArray(Charsets.UTF_8)), r.diff, r.comment,
            r.createdBy?.username, SystemTime.format(r.createdAt, timePattern))
    }

    /** Unterschied dieses Servers zur gleichnamigen Datei auf [other]. */
    fun compare(webUser: WebUser, server: GameServer, id: Long, other: GameServer): CompareView {
        val file = requireFile(webUser, server, id)
        if (!store.available(other)) return CompareView(false, false, false, "", UiMessage("txadmin.config.server-unreachable", other.name))
        if (!canReadOther(webUser, other, file.path)) return CompareView(false, false, false, "", UiMessage("txadmin.config.no-access-other", file.path, other.name))
        val mine = store.read(server, file.path) ?: throw ConfigException(UiMessage("txadmin.config.missing-on", file.path, server.name))
        val theirs = store.read(other, file.path)
            ?: return CompareView(true, false, false, "", UiMessage("txadmin.config.not-on", file.path, other.name))
        val diff = unifiedDiff("${server.key}/${file.path}", "${other.key}/${file.path}", mine, theirs)
        return CompareView(true, true, diff.text.isEmpty(), diff.text, null)
    }

    private fun canReadOther(webUser: WebUser, other: GameServer, path: String): Boolean {
        if (canManage(webUser, other)) return true
        val f = fileRepository.findByServerIdAndPath(other.id!!, path) ?: return false
        return canAccess(webUser, f)
    }

    @Transactional
    fun save(webUser: WebUser, server: GameServer, id: Long, text: String, baseSha: String, comment: String): SaveResult {
        val file = requireFile(webUser, server, id)
        val current = store.read(server, file.path) ?: throw ConfigException(UiMessage("txadmin.config.missing-not-saved", file.path))
        checkUnchanged(current, baseSha)
        val newBytes = keepingFormatOf(current, normalize(text))
        if (sha256(newBytes) == sha256(current)) return SaveResult(UiMessage("txadmin.config.no-change"), emptyList())
        val warnings = check(server, file.path, normalize(text))
        write(webUser, file, current, newBytes, TxAdminConfigAction.SAVE, comment.trim(), TxAdminActionType.CONFIG_SAVE)
        return SaveResult(UiMessage("txadmin.config.saved", file.path, server.name), warnings)
    }

    @Transactional
    fun rollback(webUser: WebUser, server: GameServer, id: Long, revisionId: Long, baseSha: String, comment: String): SaveResult {
        val file = requireFile(webUser, server, id)
        val rev = revisionRepository.findByIdAndFileId(revisionId, file.id!!) ?: throw NotVisibleException()
        val current = store.read(server, file.path) ?: throw ConfigException(UiMessage("txadmin.config.missing-not-rolled-back", file.path))
        checkUnchanged(current, baseSha)
        val target = rev.content.toByteArray(Charsets.UTF_8)
        if (sha256(target) == sha256(current)) return SaveResult(UiMessage("txadmin.config.already-at"), emptyList())
        val warnings = check(server, file.path, editorText(target))
        val note = withComment(StoredText.of("txadmin.config.note.rollback", rev.id.toString()), comment)
        write(webUser, file, current, target, TxAdminConfigAction.ROLLBACK, note, TxAdminActionType.CONFIG_ROLLBACK)
        return SaveResult(UiMessage("txadmin.config.rolled-back", file.path, server.name), warnings)
    }

    /** Inhalt der gleichnamigen Datei von [other] übernehmen (z. B. `common.cfg` vom Test- zum Live-Server). */
    @Transactional
    fun copyFromOther(webUser: WebUser, server: GameServer, id: Long, other: GameServer, baseSha: String, comment: String): SaveResult {
        val file = requireFile(webUser, server, id)
        if (!store.available(other) || !canReadOther(webUser, other, file.path)) throw ConfigException(UiMessage("txadmin.config.no-access-other", file.path, other.name))
        val current = store.read(server, file.path) ?: throw ConfigException(UiMessage("txadmin.config.missing-on", file.path, server.name))
        checkUnchanged(current, baseSha)
        val theirs = store.read(other, file.path) ?: throw ConfigException(UiMessage("txadmin.config.not-on", file.path, other.name))
        val newBytes = keepingFormatOf(current, editorText(theirs))
        if (sha256(newBytes) == sha256(current)) return SaveResult(UiMessage("txadmin.config.same-content"), emptyList())
        val warnings = check(server, file.path, editorText(newBytes))
        val note = withComment(StoredText.of("txadmin.config.note.copied", other.name), comment)
        write(webUser, file, current, newBytes, TxAdminConfigAction.COPY, note, TxAdminActionType.CONFIG_COPY)
        return SaveResult(UiMessage("txadmin.config.copied", file.path, other.name, server.name), warnings)
    }

    /** Neuer Inhalt mit BOM und Zeilenenden der Datei, die er ersetzt. */
    private fun keepingFormatOf(current: ByteArray, text: String): ByteArray {
        val d = decode(current)
        return encode(text, d.bom, d.crlf)
    }

    private fun withComment(note: String, comment: String): String =
        note + (comment.trim().takeIf { it.isNotEmpty() }?.let { " — $it" } ?: "")

    private fun check(server: GameServer, path: String, text: String): List<UiMessage> =
        ConfigContentCheck.check(server.name, path, text) { store.list(server).map { it.path }.toSet() }

    @Transactional
    fun create(webUser: WebUser, server: GameServer, rawName: String, description: String, comment: String): TxAdminConfigFile {
        if (!canManage(webUser, server)) throw NotVisibleException()
        val name = configName(rawName)
        val path = "$CONFIG_DIR/$name"
        if (store.read(server, path) != null) throw ConfigException(UiMessage("txadmin.config.exists", path, server.name))
        val content = "# $name — angelegt im Panel von ${webUser.user.username}\n" +
            "# Wird erst wirksam, wenn server.cfg sie einbindet: exec $path\n"
        val bytes = content.toByteArray(Charsets.UTF_8)
        store.create(server, path, bytes)
        val file = (fileRepository.findByServerIdAndPath(server.id!!, path) ?: TxAdminConfigFile(server = server, path = path, createdBy = webUser.user))
            .also { it.description = description.trim().take(MAX_DESCRIPTION_LENGTH) }
        val saved = fileRepository.save(file)
        revisionRepository.save(TxAdminConfigRevision(file = saved, action = TxAdminConfigAction.CREATE, content = content,
            sha256 = sha256(bytes), comment = comment.trim(), createdBy = webUser.user, linesAdded = content.lines().size - 1))
        log(server, TxAdminActionType.CONFIG_CREATE, path, true, "angelegt", webUser)
        access.forgetShares()
        return saved
    }

    private fun configName(rawName: String): String {
        val name = rawName.trim().lowercase().let { if (it.endsWith(".cfg")) it else "$it.cfg" }
        if (!NAME_PATTERN.matches(name)) throw ConfigException(UiMessage("txadmin.config.name-invalid"))
        return name
    }

    @Transactional
    fun setAccess(webUser: WebUser, server: GameServer, id: Long, groupIds: List<Long>, roleIds: List<Long>, description: String) {
        val file = requireFile(webUser, server, id)
        if (!canManage(webUser, server)) throw NotVisibleException()
        file.groups = groupRepository.findAllById(groupIds.distinct()).toMutableSet()
        file.discordRoleIds = access.existingRoles(roleIds)
        file.description = description.trim().take(MAX_DESCRIPTION_LENGTH)
        fileRepository.save(file)
        val summary = "Gruppen: ${file.groups.joinToString { it.name }.ifEmpty { "—" }} · Rollen: ${access.roleNames(file.discordRoleIds).joinToString().ifEmpty { "—" }}"
        log(server, TxAdminActionType.CONFIG_ACCESS, file.path, true, summary, webUser)
        access.forgetShares()
    }

    /** Vor dem Löschen einer Tool-Gruppe (`ToolPermissionGroupService.delete`) — sonst hält der FK sie fest. */
    @Transactional
    fun detachGroup(groupId: Long) {
        fileRepository.findAllByGroupsId(groupId).forEach { f ->
            f.groups.removeIf { it.id == groupId }
            fileRepository.save(f)
        }
        access.forgetShares()
    }

    private fun checkUnchanged(current: ByteArray, baseSha: String) {
        if (sha256(current) != baseSha) {
            throw ConfigException(UiMessage("txadmin.config.changed"))
        }
    }

    private fun write(webUser: WebUser, file: TxAdminConfigFile, current: ByteArray, newBytes: ByteArray, action: TxAdminConfigAction, comment: String, logType: TxAdminActionType) {
        recordDiskStateIfUnknown(file, current)
        try {
            store.write(file.server, file.path, newBytes)
        } catch (e: Exception) {
            log(file.server, logType, file.path, false, e.message ?: StoredText.of("txadmin.config.note.write-failed"), webUser)
            throw ConfigException(storeUi(e, "txadmin.config.write-failed"))
        }
        val diff = unifiedDiff(file.path, file.path, current, newBytes)
        revisionRepository.save(TxAdminConfigRevision(file = file, action = action, content = String(newBytes, Charsets.UTF_8),
            sha256 = sha256(newBytes), diff = diff.text, linesAdded = diff.added, linesRemoved = diff.removed,
            comment = comment, createdBy = webUser.user))
        log(file.server, logType, file.path, true, withComment(StoredText.of("txadmin.config.note.lines", diff.added.toString(), diff.removed.toString()), comment), webUser)
    }

    /** Stand auf der Platte sichern, wenn das Panel ihn noch nicht kennt — damit lässt er sich zurückholen. */
    private fun recordDiskStateIfUnknown(file: TxAdminConfigFile, current: ByteArray) {
        val currentSha = sha256(current)
        val last = revisionRepository.findFirstByFileIdOrderByCreatedAtDescIdDesc(file.id!!)
        if (last != null && last.sha256 == currentSha) return
        val d = last?.let { unifiedDiff(file.path, file.path, it.content.toByteArray(Charsets.UTF_8), current) }
        revisionRepository.save(TxAdminConfigRevision(file = file,
            action = if (last == null) TxAdminConfigAction.INITIAL else TxAdminConfigAction.EXTERNAL,
            content = String(current, Charsets.UTF_8), sha256 = currentSha, diff = d?.text ?: "",
            linesAdded = d?.added ?: 0, linesRemoved = d?.removed ?: 0))
    }

    /**
     * Eigene Transaktion (`REQUIRES_NEW`) + `saveAndFlush`: Ohne sie fiele ein Fehler erst beim Commit
     * der aufrufenden Methode auf — am `catch` vorbei, und die Revisionen wären mit weg, obwohl die
     * Datei schon auf der Platte liegt.
     */
    private fun log(server: GameServer, type: TxAdminActionType, target: String, success: Boolean, message: String, webUser: WebUser) {
        try {
            logTx.executeWithoutResult {
                actionLogRepository.saveAndFlush(TxAdminActionLog(server = server, action = type, target = target, success = success,
                    message = message.take(MAX_LOG_MESSAGE_LENGTH), createdBy = webUser.user))
            }
        } catch (e: Exception) {
            logger.error("txAdmin log (config) could not be written: {}", e.message)
        }
    }
}
