package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.configs.ItemManagementConfig
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.services.deploy.DeployRoute
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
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

/**
 * The generated files of the file route. Items and shops go to ox_inventory; buyback shops and crafting have no
 * standard script, so they have no default path: without a path on a server the file is not written there.
 */
enum class InventoryFile(val key: String) {
    ITEMS("items"),
    SHOPS("shops"),
    SELLSHOPS("sellshops"),
    CRAFTING("crafting"),
    ;

    val labelKey: String get() = "server.inventory.files.$key"
    val hintKey: String get() = "server.inventory.files.$key.hint"

    fun default(config: ItemManagementConfig): String = when (this) {
        ITEMS -> config.oxItemsRelativePath
        SHOPS -> config.shopsRelativePath
        SELLSHOPS -> config.sellitemsRelativePath
        CRAFTING -> config.craftingRelativePath
    }.trim()

    /**
     * The default on a server where te_bridge reported the folder of ox_inventory ([oxFolder]): the configured
     * default with its ox_inventory folder replaced (`[ox]/ox_inventory/data/shops.lua` → `[standalone]/ox_inventory/
     * data/shops.lua`). Defaults outside ox_inventory stay as configured.
     */
    fun default(config: ItemManagementConfig, oxFolder: String?): String {
        val configured = default(config)
        if (oxFolder == null) return configured
        val segments = configured.split('/')
        val at = segments.indexOf(OX_INVENTORY)
        if (at < 0) return configured
        return (listOf(oxFolder) + segments.drop(at + 1)).joinToString("/")
    }

    companion object {
        const val OX_INVENTORY = "ox_inventory"
    }
}

/** Own path of one generated file on one server; no row = the default from [ItemManagementConfig]. */
@Entity
@Table(name = "item_file_setting", uniqueConstraints = [UniqueConstraint(columnNames = ["server_id", "target_file"])])
class ItemFileSetting(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Enumerated(EnumType.STRING)
    @Column(name = "target_file", nullable = false, length = 32)
    var file: InventoryFile = InventoryFile.ITEMS,
    /** Relative to the resources folder; empty = this file is not written on the server. */
    @Column(nullable = false, length = 255)
    var path: String = "",
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

interface ItemFileSettingRepository : JpaRepository<ItemFileSetting, Long> {
    fun findAllByServerId(serverId: Long): List<ItemFileSetting>
    fun deleteAllByServerId(serverId: Long)
}

/**
 * A file as one server has it. [path] `null` = not written there; [saved] = someone stored it; [detected] = the
 * [default] follows the folder of ox_inventory that te_bridge reported, not only the configured default.
 */
data class ItemFileState(
    val file: InventoryFile,
    val path: String?,
    val default: String?,
    val saved: Boolean,
    val detected: Boolean = false,
)

/**
 * Where the panel writes its generated files on each server (Settings → Servers → Inventory, docs/items.md).
 * Order: the path saved for the server, else the default in the folder of ox_inventory that te_bridge reported
 * ([ResourceFolders]), else the configured default. The working server's paths count when generating; a deploy
 * request copies the same relative paths from the source to the target, so both should use the same path.
 * Changes are logged (kind SERVER).
 */
@Service
class ItemFilePaths(
    private val config: ItemManagementConfig,
    private val repository: ItemFileSettingRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val folders: ResourceFolders,
) {
    fun states(server: GameServer?): List<ItemFileState> {
        val saved = server?.id?.let { id -> repository.findAllByServerId(id).associateBy { it.file } }.orEmpty()
        val oxFolder = server?.let { folders.folderOf(it, InventoryFile.OX_INVENTORY) }
        return InventoryFile.entries.map { file ->
            val default = file.default(config, oxFolder).takeIf { it.isNotBlank() }
            val row = saved[file]
            ItemFileState(
                file, if (row != null) row.path.takeIf { it.isNotBlank() } else default, default, row != null,
                detected = default != null && default != file.default(config),
            )
        }
    }

    /** The path of [file] on [server], `null` = not written there. */
    fun path(server: GameServer?, file: InventoryFile): String? = states(server).first { it.file == file }.path

    /** [file] is switched off on [server] on purpose: someone stored `-` as its path. */
    fun isOff(server: GameServer?, file: InventoryFile): Boolean =
        states(server).first { it.file == file }.let { it.saved && it.path == null }

    /** Why [file] has no path on [server]: switched off with `-`, or none set (no default, none stored). */
    fun missingNote(file: InventoryFile, server: GameServer): UiMessage =
        if (isOff(server, file)) offNote(file, server) else noPathNote(file, server)

    /** The path a deploy request carries: the one of the source (where the file was generated). */
    fun path(route: DeployRoute, file: InventoryFile): String? = path(route.source ?: route.target, file)

    /**
     * Every path a generated file can have (configured defaults, the defaults in every reported folder of
     * ox_inventory and all saved paths), to recognise inventory deploys.
     */
    fun allPaths(): Set<String> {
        val oxFolders = listOf(null) + folders.allFoldersOf(InventoryFile.OX_INVENTORY)
        val defaults = InventoryFile.entries.flatMap { file -> oxFolders.map { file.default(config, it) } }
        return (defaults + repository.findAll().map { it.path }).filter { it.isNotBlank() }.toSet()
    }

    /**
     * Stores the paths of the form; a blank one = the default ([InventoryFile.default]), the text `-` = not written
     * on this server. A path must stay a relative `.lua` path inside the resources folder.
     */
    @Transactional
    fun save(server: GameServer, wanted: Map<InventoryFile, String?>, actor: String) {
        val serverId = requireNotNull(server.id)
        val before = states(server).associateBy { it.file }
        val defaults = before.mapValues { (_, state) -> state.default.orEmpty() }
        val rows = repository.findAllByServerId(serverId).associateBy { it.file }
        InventoryFile.entries.forEach { file ->
            val raw = wanted[file]?.trim().orEmpty()
            val newPath: String? = when {
                raw == OFF -> ""
                raw.isEmpty() -> null
                else -> ItemExtensionSettings.normalizePath(raw)
            }
            val old = before.getValue(file)
            val row = rows[file]
            if (newPath == null || newPath == defaults.getValue(file)) {
                if (row != null) repository.delete(row)
            } else {
                val r = row ?: ItemFileSetting(serverId = serverId, file = file)
                if (row != null && row.path == newPath) return@forEach
                r.path = newPath
                r.updatedAt = utcNow()
                r.updatedBy = actor.take(128)
                repository.save(r)
            }
            val effective = when (newPath) {
                null -> defaults.getValue(file).takeIf { it.isNotBlank() }
                else -> newPath.takeIf { it.isNotBlank() }
            }
            if (old.path != effective) {
                auditRepository.save(
                    PanelAuditEntry(
                        kind = AuditKind.SERVER, subject = "item-file:${server.key}:${file.key}".take(128),
                        oldValue = old.path ?: OFF, newValue = effective ?: OFF, changedBy = actor,
                    ),
                )
            }
        }
    }

    companion object {
        /** Typed into a path field: this file is not written on the server, even if there is a default. */
        const val OFF = "-"

        /**
         * The resource a path belongs to, for restarting it: the first folder that is no category (`[scripts]`).
         * `null` when the path has none.
         */
        fun resourceOf(path: String?): String? = path?.trim('/')?.split('/')?.dropLast(1)
            ?.firstOrNull { it.isNotBlank() && !(it.startsWith("[") && it.endsWith("]")) }

        /** Note for a file the server does not get, because it has no path there. */
        fun noPathNote(file: InventoryFile, server: GameServer): UiMessage =
            UiMessage("inventory.generate.no-path", UiMessage(file.labelKey), server.name)

        /** Note for a file switched off with `-` on the server: wanted, so no problem and not "skipped". */
        fun offNote(file: InventoryFile, server: GameServer): UiMessage =
            UiMessage("inventory.generate.off", UiMessage(file.labelKey), server.name)
    }
}

/** The rows of a deleted server (the foreign key cascades too; Hibernate should know). */
@Component
class ItemFilePathsCleanup(private val repository: ItemFileSettingRepository) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        server.id?.let(repository::deleteAllByServerId)
    }
}
