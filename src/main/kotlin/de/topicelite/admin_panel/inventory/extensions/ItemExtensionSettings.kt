package de.topicelite.admin_panel.inventory.extensions

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.inventory.ItemOutputOptions
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** One extension on one server; no row = the extension's default ([ItemExtension.enabledByDefault]). */
@Entity
@Table(name = "item_extension_setting", uniqueConstraints = [UniqueConstraint(columnNames = ["server_id", "extension"])])
class ItemExtensionSetting(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Column(nullable = false, length = 64)
    var extension: String = "",
    @Column(nullable = false)
    var enabled: Boolean = false,
    /** Own file of the extension, relative to the resources folder; `null` = [ItemExtension.defaultPath]. */
    @Column(length = 255)
    var path: String? = null,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/** "Allow raw Lua with code" per server; no row = off. */
@Entity
@Table(name = "item_code_setting")
class ItemCodeSetting(
    @Id
    @Column(name = "server_id")
    var serverId: Long = 0,
    @Column(nullable = false)
    var allowed: Boolean = false,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
)

interface ItemExtensionSettingRepository : JpaRepository<ItemExtensionSetting, Long> {
    fun findAllByServerId(serverId: Long): List<ItemExtensionSetting>
    fun deleteAllByServerId(serverId: Long)
}

interface ItemCodeSettingRepository : JpaRepository<ItemCodeSetting, Long>

/** An extension as one server has it. [saved] = someone stored it; otherwise [enabled] is the default. */
data class ItemExtensionState(val extension: ItemExtension, val enabled: Boolean, val saved: Boolean, val path: String?)

/** A wish for one extension from the settings form. */
data class ItemExtensionChoice(val enabled: Boolean, val path: String?)

class ItemExtensionSettingsException(val messageKey: String, vararg val args: Any?) : IllegalArgumentException(messageKey)

/**
 * The item extensions and the code switch per server (Settings → Servers → Inventory, docs/items.md). Changes are
 * logged in the audit log (kind SERVER). Only administrators reach the page; the controller checks that.
 */
@Service
class ItemExtensionSettings(
    private val extensions: ItemExtensions,
    private val repository: ItemExtensionSettingRepository,
    private val codeRepository: ItemCodeSettingRepository,
    private val auditRepository: PanelAuditEntryRepository,
) {
    fun states(server: GameServer?): List<ItemExtensionState> {
        val saved = server?.id?.let { id -> repository.findAllByServerId(id).associateBy { it.extension } }.orEmpty()
        return extensions.all.map { ext ->
            val row = saved[ext.key]
            ItemExtensionState(
                extension = ext,
                enabled = row?.enabled ?: ext.enabledByDefault,
                saved = row != null,
                path = ext.defaultPath?.let { row?.path?.takeIf { p -> p.isNotBlank() } ?: it },
            )
        }
    }

    /** Keys of the switched-on extensions; `null` server = the defaults. */
    fun enabled(server: GameServer?): Set<String> = states(server).filter { it.enabled }.map { it.extension.key }.toSet()

    fun isEnabled(server: GameServer?, key: String): Boolean = key in enabled(server)

    /** The editor parts to show for these servers (union: the working server and the target of publishing). */
    fun editorSections(servers: List<GameServer?>): Set<ItemEditorSection> =
        servers.ifEmpty { listOf(null) }.flatMap { server ->
            states(server).filter { it.enabled }.flatMap { it.extension.sections }
        }.toSet()

    /** The path of the own file of [extension] on [server]. */
    fun path(server: GameServer?, extension: ItemExtension): String? =
        states(server).first { it.extension.key == extension.key }.path

    /** The own files of the switched-on extensions of [server] (for deploy requests and "Generate on the workshop server"). */
    fun filePaths(server: GameServer?): List<String> =
        states(server).filter { it.enabled && it.extension.target is ItemExtensionTarget.File }.mapNotNull { it.path }

    /** Every path an extension file can have (defaults and all saved ones), to recognise inventory deploys. */
    fun allPaths(): Set<String> =
        (extensions.files.mapNotNull { it.defaultPath } + repository.findAll().mapNotNull { it.path?.takeIf(String::isNotBlank) }).toSet()

    fun codeAllowed(server: GameServer?): Boolean =
        server?.id?.let { codeRepository.findById(it).orElse(null)?.allowed } ?: false

    fun outputOptions(server: GameServer?): ItemOutputOptions =
        ItemOutputOptions(consumeViaOx = isEnabled(server, OxConsumeExtension.KEY), allowCode = codeAllowed(server))

    /**
     * Stores the choices of the form (every extension of the register, missing ones = off). Two extensions that
     * conflict cannot both be on; a path must stay a relative `.lua` path inside the resources folder.
     */
    @Transactional
    fun save(server: GameServer, choices: Map<String, ItemExtensionChoice>, actor: String) {
        val serverId = requireNotNull(server.id)
        val wanted = extensions.all.associate { it.key to (choices[it.key] ?: ItemExtensionChoice(false, null)) }
        extensions.all.forEach { ext ->
            if (wanted.getValue(ext.key).enabled) {
                ext.conflicts.firstOrNull { wanted[it]?.enabled == true }?.let { other ->
                    throw ItemExtensionSettingsException("item-extension.error.conflict", ext.key, other)
                }
            }
        }
        val before = states(server).associateBy { it.extension.key }
        val rows = repository.findAllByServerId(serverId).associateBy { it.extension }
        extensions.all.forEach { ext ->
            val choice = wanted.getValue(ext.key)
            val path = ext.defaultPath?.let { default -> normalizePath(choice.path)?.takeIf { it != default } }
            val row = rows[ext.key] ?: ItemExtensionSetting(serverId = serverId, extension = ext.key)
            val old = before.getValue(ext.key)
            if (rows[ext.key] != null && row.enabled == choice.enabled && row.path == path) return@forEach
            row.enabled = choice.enabled
            row.path = path
            row.updatedAt = utcNow()
            row.updatedBy = actor.take(128)
            repository.save(row)
            val newPath = path ?: ext.defaultPath
            if (old.enabled != choice.enabled || old.path != newPath) {
                audit("item-extension:${server.key}:${ext.key}", describe(old.enabled, old.path), describe(choice.enabled, newPath), actor)
            }
        }
    }

    @Transactional
    fun setCodeAllowed(server: GameServer, allowed: Boolean, actor: String) {
        val serverId = requireNotNull(server.id)
        val before = codeAllowed(server)
        if (before == allowed) return
        codeRepository.save(ItemCodeSetting(serverId, allowed, utcNow(), actor.take(128)))
        audit("items-code:${server.key}", before.toString(), allowed.toString(), actor)
    }

    private fun audit(subject: String, old: String, new: String, actor: String) {
        auditRepository.save(PanelAuditEntry(kind = AuditKind.SERVER, subject = subject.take(128), oldValue = old, newValue = new, changedBy = actor))
    }

    private fun describe(enabled: Boolean, path: String?) = if (path == null) "$enabled" else "$enabled $path"

    companion object {
        private val PATH = Regex("[A-Za-z0-9_\\-\\[\\]. /]+\\.lua")

        /** `null` for blank; throws for an absolute path, `..`, a backslash or anything but a `.lua` file. */
        fun normalizePath(path: String?): String? {
            val p = path?.trim()?.trimStart('/')?.takeIf { it.isNotBlank() } ?: return null
            if (!p.matches(PATH) || p.split('/').any { it == ".." || it == "." || it.isBlank() }) {
                throw ItemExtensionSettingsException("item-extension.error.path", p)
            }
            return p
        }
    }
}

/** The rows of a deleted server (the foreign keys cascade too; Hibernate should know). */
@Component
class ItemExtensionSettingsCleanup(
    private val repository: ItemExtensionSettingRepository,
    private val codeRepository: ItemCodeSettingRepository,
) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        val id = server.id ?: return
        repository.deleteAllByServerId(id)
        if (codeRepository.existsById(id)) codeRepository.deleteById(id)
    }
}
