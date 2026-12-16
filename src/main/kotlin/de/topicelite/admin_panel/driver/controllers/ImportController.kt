package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.dataimport.DiscordImportSource
import de.topicelite.admin_panel.dataimport.FieldMapping
import de.topicelite.admin_panel.dataimport.ImportField
import de.topicelite.admin_panel.dataimport.ImportKind
import de.topicelite.admin_panel.dataimport.ImportMappingService
import de.topicelite.admin_panel.dataimport.ImportOptions
import de.topicelite.admin_panel.dataimport.ImportProblem
import de.topicelite.admin_panel.dataimport.ImportService
import de.topicelite.admin_panel.dataimport.ImportSource
import de.topicelite.admin_panel.dataimport.ImportStaging
import de.topicelite.admin_panel.dataimport.ImportTable
import de.topicelite.admin_panel.dataimport.RecordOutcome
import de.topicelite.admin_panel.dataimport.TxAdminImportSource
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordUnavailableException
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Import area (`/import`, right `canImportData`): pick a source → preview with options → run in the
 * background → batch with protocol and undo. Writes only into the panel. Tiefe: `docs/import.md`.
 */
@Controller
@RequestMapping("/import")
class ImportController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val imports: ImportService,
    private val staging: ImportStaging,
    private val txAdminSource: TxAdminImportSource,
    private val discordSource: DiscordImportSource,
    private val mappings: ImportMappingService,
    private val servers: GameServerService,
    private val txAdmin: TxAdminService,
    private val gateway: DiscordGateway,
    private val webUsers: WebUserService,
    private val messages: PanelMessages,
) {
    private fun requireAccess(authentication: Authentication): WebUser {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canImportData) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return webUser
    }

    @GetMapping
    fun index(authentication: Authentication, model: Model): String {
        val webUser = requireAccess(authentication)
        model.addAttribute("webUser", webUser)
        model.addAttribute("profiles", servers.all().map { ServerChoice(it.key, it.name, txAdminSource.profileLocation(it), txAdmin.isConfigured(it)) })
        model.addAttribute("discordReady", gateway.isReady())
        model.addAttribute("mappings", mappings.all())
        model.addAttribute("recent", imports.recent())
        model.addAttribute("maxUploadMb", MAX_UPLOAD_BYTES / MIB)
        return "import/index"
    }

    data class ServerChoice(val key: String, val name: String, val profileLocation: String?, val txAdmin: Boolean)

    @PostMapping("/txadmin/upload")
    fun txAdminUpload(
        authentication: Authentication, redirect: RedirectAttributes,
        @RequestParam("playersDb") playersDb: MultipartFile,
        @RequestParam("admins", required = false) admins: MultipartFile?,
    ): String {
        val webUser = requireAccess(authentication)
        return staged(redirect) {
            val players = upload(playersDb, "playersDB.json") ?: throw ImportProblem(UiMessage("import.error.choose-players-db"))
            txAdminSource.fromUpload(players, admins?.let { upload(it, "admins.json") }, "Upload: ${playersDb.originalFilename ?: "playersDB.json"}", webUser.user.id!!)
        }
    }

    @PostMapping("/txadmin/server")
    fun txAdminServer(authentication: Authentication, redirect: RedirectAttributes, @RequestParam server: String): String {
        val webUser = requireAccess(authentication)
        return staged(redirect) {
            val gameServer = servers.find(ServerKey.parse(server)) ?: throw ImportProblem(UiMessage("import.error.server-not-found"))
            txAdminSource.fromServer(gameServer, webUser.user.id!!)
        }
    }

    @PostMapping("/discord")
    fun discord(authentication: Authentication, redirect: RedirectAttributes): String {
        val webUser = requireAccess(authentication)
        return staged(redirect) {
            staging.stage(ImportSource.DISCORD, "Discord: ${discordSource.guildName()}", webUser.user.id!!, discordSource.read())
        }
    }

    @PostMapping("/file/upload")
    fun fileUpload(authentication: Authentication, redirect: RedirectAttributes, @RequestParam("file") file: MultipartFile): String {
        val webUser = requireAccess(authentication)
        return try {
            val bytes = upload(file, UiMessage("import.error.the-file")) ?: throw ImportProblem(UiMessage("import.error.choose-file"))
            ImportTable.read(bytes)
            "redirect:/import/file/" + staging.stageFile("Datei: ${file.originalFilename ?: "Upload"}", webUser.user.id!!, bytes)
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
            "redirect:/import"
        }
    }

    /** Runs [stage], then shows the preview; any problem goes back to the overview as a banner. */
    private fun staged(redirect: RedirectAttributes, stage: () -> String): String = try {
        "redirect:/import/preview/" + stage()
    } catch (e: Exception) {
        redirect.addFlashAttribute("error", message(e))
        "redirect:/import"
    }

    /** The banner text in the language of the request; file access errors come as their own text. */
    private fun message(e: Exception): String = when (e) {
        is DiscordUnavailableException -> messages.get("import.error.discord-unavailable")
        is ImportProblem -> messages.get(e.ui)
        is FileAccessException -> messages.get(e.userMessage)
        else -> messages.get("import.error.unreadable", e.message ?: e.javaClass.simpleName)
    }

    /** `null` for an empty upload; checks size and that it is text (JSON/CSV). [what] is a file name or a [UiMessage]. */
    private fun upload(file: MultipartFile, what: Any): ByteArray? {
        if (file.isEmpty) return null
        if (file.size > MAX_UPLOAD_BYTES) throw ImportProblem(UiMessage("import.error.too-large", what, MAX_UPLOAD_BYTES / MIB))
        val bytes = file.bytes
        if (bytes.take(PROBE_BYTES).any { it == 0.toByte() }) throw ImportProblem(UiMessage("import.error.not-text", what))
        return bytes
    }

    @GetMapping("/file/{token}")
    fun mapping(authentication: Authentication, model: Model, redirect: RedirectAttributes, @PathVariable token: String, @RequestParam(required = false) mapping: Long?): String {
        val webUser = requireAccess(authentication)
        return try {
            val staged = staging.meta(token)
            val table = ImportTable.read(staging.raw(token))
            val current = mapping?.let { mappings.find(it)?.second } ?: staging.mapping(token) ?: FieldMapping(columns = FieldMapping.guess(table.columns))
            model.addAttribute("webUser", webUser)
            model.addAttribute("token", token)
            model.addAttribute("staged", staged)
            model.addAttribute("table", table)
            model.addAttribute("sampleRows", table.rows.take(5))
            model.addAttribute("fields", ImportField.entries)
            model.addAttribute("kinds", FieldMapping.FILE_KINDS.sortedBy { it.ordinal })
            model.addAttribute("current", current)
            model.addAttribute("currentColumns", current.columns.mapKeys { it.key.name })
            model.addAttribute("mappings", mappings.all())
            model.addAttribute("problems", current.problems(table).takeIf { mapping != null || staging.mapping(token) != null }.orEmpty().map { messages.get(it) })
            "import/mapping"
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
            "redirect:/import"
        }
    }

    @PostMapping("/file/{token}")
    fun saveMapping(
        authentication: Authentication, redirect: RedirectAttributes, @PathVariable token: String,
        @RequestParam kind: ImportKind, @RequestParam sourceName: String,
        @RequestParam(required = false) saveAs: String?,
        @RequestParam params: Map<String, String>,
    ): String {
        val webUser = requireAccess(authentication)
        return try {
            val table = ImportTable.read(staging.raw(token))
            val columns = ImportField.entries.mapNotNull { field -> params["col_${field.name}"]?.takeIf { it.isNotBlank() }?.let { field to it } }.toMap()
            val mapping = FieldMapping(kind, sourceName.trim(), columns)
            val problems = mapping.problems(table)
            if (problems.isNotEmpty()) {
                redirect.addFlashAttribute("error", problems.joinToString(" ") { messages.get(it) })
                return "redirect:/import/file/$token"
            }
            staging.applyMapping(token, mapping, mapping.toRecords(table))
            saveAs?.trim()?.takeIf { it.isNotEmpty() }?.let { mappings.save(it, mapping, webUser.user.username) }
            "redirect:/import/preview/$token"
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
            "redirect:/import/file/$token"
        }
    }

    /**
     * Takes a mapping back from a file ([exportMapping]) or from pasted JSON; the file wins. Without a typed name the
     * name stored in the file is used.
     */
    @PostMapping("/mappings")
    fun importMapping(
        authentication: Authentication, redirect: RedirectAttributes,
        @RequestParam(required = false) name: String?,
        @RequestParam(required = false) definition: String?,
        @RequestParam("file", required = false) file: MultipartFile?,
    ): String {
        val webUser = requireAccess(authentication)
        try {
            val json = file?.let { upload(it, UiMessage("import.error.the-file")) }?.toString(Charsets.UTF_8)?.removePrefix("\uFEFF")
                ?: definition?.takeIf { it.isNotBlank() }
                ?: throw ImportProblem(UiMessage("import.error.mapping-missing"))
            val mappingName = name?.trim()?.takeIf { it.isNotEmpty() } ?: FieldMapping.nameIn(json)?.take(MAX_MAPPING_NAME)
                ?: throw ImportProblem(UiMessage("import.error.mapping-name"))
            mappings.save(mappingName, FieldMapping.fromJson(json), webUser.user.username)
            redirect.addFlashAttribute("success", messages.get("import.msg.mapping-saved", mappingName))
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
        }
        return "redirect:/import"
    }

    @GetMapping("/mappings/{id}/export")
    fun exportMapping(authentication: Authentication, @PathVariable id: Long): ResponseEntity<String> {
        requireAccess(authentication)
        val (name, mapping) = mappings.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val fileName = name.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json"
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"$fileName\"")
            .contentType(MediaType.APPLICATION_JSON)
            .body(mapping.toExportJson(name))
    }

    @PostMapping("/mappings/{id}/delete")
    fun deleteMapping(authentication: Authentication, redirect: RedirectAttributes, @PathVariable id: Long): String {
        val webUser = requireAccess(authentication)
        mappings.delete(id, webUser.user.username)
        redirect.addFlashAttribute("success", messages.get("import.msg.mapping-deleted"))
        return "redirect:/import"
    }

    @GetMapping("/preview/{token}")
    fun preview(
        authentication: Authentication, model: Model, redirect: RedirectAttributes, @PathVariable token: String,
        @RequestParam(name = "kind", required = false) kinds: List<ImportKind>?,
        @RequestParam(defaultValue = "false") onlyActive: Boolean,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) prefix: String?,
        @RequestParam(required = false) issuer: Long?,
        @RequestParam(required = false) sourceAuthor: Boolean?,
    ): String {
        val webUser = requireAccess(authentication)
        return try {
            val staged = staging.meta(token)
            if (staged.needsMapping) return "redirect:/import/file/$token"
            val available = imports.kindsOf(token)
            val options = ImportOptions(
                kinds = (kinds ?: available).filter { it in available }.toCollection(LinkedHashSet()),
                onlyActive = onlyActive,
                from = date(from), to = date(to),
                reasonPrefix = prefix ?: staged.source.defaultPrefix,
                issuerDiscordId = issuer ?: webUser.user.discordIdLong,
                useSourceAuthor = sourceAuthor ?: (kinds == null),
            )
            model.addAttribute("webUser", webUser)
            model.addAttribute("token", token)
            model.addAttribute("staged", staged)
            model.addAttribute("available", available)
            model.addAttribute("options", options)
            model.addAttribute("selectedKinds", options.kinds.map { it.name })
            model.addAttribute("preview", imports.preview(token, options))
            model.addAttribute("outcomes", RecordOutcome.entries)
            model.addAttribute("issuers", issuers(webUser))
            model.addAttribute("running", imports.running())
            "import/preview"
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
            "redirect:/import"
        }
    }

    @PostMapping("/preview/{token}/start")
    fun start(
        authentication: Authentication, redirect: RedirectAttributes, @PathVariable token: String,
        @RequestParam(name = "kind", required = false) kinds: List<ImportKind>?,
        @RequestParam(defaultValue = "false") onlyActive: Boolean,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(defaultValue = "") prefix: String,
        @RequestParam(required = false) issuer: Long?,
        @RequestParam(defaultValue = "false") sourceAuthor: Boolean,
    ): String {
        val webUser = requireAccess(authentication)
        return try {
            val options = ImportOptions(kinds.orEmpty().toSet(), onlyActive, date(from), date(to), prefix.take(MAX_PREFIX), issuer, sourceAuthor)
            val id = imports.start(token, options, webUser.user)
            redirect.addFlashAttribute("success", messages.get("import.msg.started", id.toString()))
            "redirect:/import/batch/$id"
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
            "redirect:/import/preview/$token"
        }
    }

    private fun date(value: String?): LocalDate? = try {
        value?.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
    } catch (e: DateTimeParseException) {
        null
    }

    data class Issuer(val discordId: Long, val name: String)

    private fun issuers(webUser: WebUser): List<Issuer> =
        (webUsers.getAllActive().map { Issuer(it.user.discordIdLong, it.user.username) } + Issuer(webUser.user.discordIdLong, webUser.user.username))
            .distinctBy { it.discordId }.sortedBy { it.name.lowercase() }

    @GetMapping("/batch/{id}")
    fun batch(authentication: Authentication, model: Model, @PathVariable id: Long): String {
        val webUser = requireAccess(authentication)
        val batch = imports.batch(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        model.addAttribute("webUser", webUser)
        model.addAttribute("batch", batch)
        val entryCounts = imports.entryCounts(id)
        model.addAttribute("entryCounts", entryCounts)
        model.addAttribute("entryTotal", entryCounts.values.sum())
        return "import/batch"
    }

    @PostMapping("/batch/{id}/undo")
    fun undo(authentication: Authentication, redirect: RedirectAttributes, @PathVariable id: Long, @RequestParam(required = false) confirmCount: String?): String {
        val webUser = requireAccess(authentication)
        try {
            val deleted = imports.undo(id, webUser.user, confirmCount)
            redirect.addFlashAttribute("success", messages.get("import.msg.undone", id.toString(), deleted))
        } catch (e: Exception) {
            redirect.addFlashAttribute("error", message(e))
        }
        return "redirect:/import/batch/$id"
    }

    private companion object {
        const val MIB = 1024 * 1024
        const val MAX_UPLOAD_BYTES = 64L * MIB
        const val PROBE_BYTES = 4096
        const val MAX_PREFIX = 60
        /** As `ImportMappingService` allows. */
        const val MAX_MAPPING_NAME = 60
    }
}
