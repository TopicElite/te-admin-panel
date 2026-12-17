package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameschema.CharacterIdFormat
import de.topicelite.admin_panel.gameschema.CharacterSlotQueries
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameschema.DateFormat
import de.topicelite.admin_panel.gameschema.FieldMapping
import de.topicelite.admin_panel.gameschema.FieldType
import de.topicelite.admin_panel.gameschema.GameDatabaseCatalogReader
import de.topicelite.admin_panel.gameschema.GameEntities
import de.topicelite.admin_panel.gameschema.GameReferenceSuggest
import de.topicelite.admin_panel.gameschema.GameSchemaCheck
import de.topicelite.admin_panel.gameschema.GameSchemaProbe
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.GameSql
import de.topicelite.admin_panel.gameschema.JsonPath
import de.topicelite.admin_panel.gameschema.PlateComparison
import de.topicelite.admin_panel.gameschema.PlateFormat
import de.topicelite.admin_panel.gameschema.PlateSettings
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceMatch
import de.topicelite.admin_panel.gameschema.ReferenceRole
import de.topicelite.admin_panel.gameschema.SchemaInputException
import de.topicelite.admin_panel.gameschema.SchemaProfiles
import de.topicelite.admin_panel.gameschema.SchemaYamlException
import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.gameschema.ValueMap
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.PlateLocations
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.HttpHeaders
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/settings/servers/{key}/database`: the schema mapping of one server — which profiles apply, the check against
 * the database, the dry run, column suggestions for the reference lists (`?suggest=KIND`, read only) and the own
 * overrides with export/import, and the plate settings of the server (comparison, places a plate change rewrites,
 * format for te_staff; `?plates=true` searches the places, read only). Administrators only.
 * Docs: `docs/game-database.md`.
 */
@Controller
@RequestMapping("/settings/servers/{key}/database")
class GameSchemaController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val schemas: GameSchemaService,
    private val profiles: SchemaProfiles,
    private val catalogReader: GameDatabaseCatalogReader,
    private val gameSql: GameSql,
    private val settingsTabs: SettingsTabs,
    private val messages: PanelMessages,
    private val plateSettings: PlateSettings,
    private val plateLocations: PlateLocations,
) {
    @GetMapping
    fun page(
        @PathVariable key: String,
        @RequestParam(defaultValue = "false") probe: Boolean,
        @RequestParam(required = false) suggest: ReferenceKind?,
        @RequestParam(defaultValue = "false") plates: Boolean,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        val schema = schemas.schemaOf(server)
        val catalog = catalogReader.read(server)
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingsTabs.SERVERS)
        model.addAttribute("server", server)
        model.addAttribute("choice", schemas.choice(server))
        model.addAttribute("selection", schemas.selection(server))
        model.addAttribute("frameworks", profiles.frameworks)
        model.addAttribute("scripts", profiles.scripts)
        model.addAttribute("check", catalog?.let { GameSchemaCheck.run(schema, it) })
        model.addAttribute("reachable", catalog != null)
        model.addAttribute("overrides", schemas.overrides(server))
        model.addAttribute("referenceKinds", ReferenceKind.entries)
        model.addAttribute("referenceMatches", ReferenceMatch.entries)
        model.addAttribute("referenceRoles", ReferenceRole.entries)
        if (probe && catalog != null) model.addAttribute("probe", gameSql.of(server)?.let { GameSchemaProbe.run(schema, it) })
        // Character identifier format: configured value, suggestion from real rows, what the bridge reports
        val samples = if (catalog != null) gameSql.of(server)?.let { GameSchemaProbe.characterIdSamples(schema, it) } else null
        model.addAttribute("characterIdFormat", schema.characterIdFormat)
        model.addAttribute("characterIdSource", schema.characterIdSource)
        model.addAttribute("characterIdFit", samples?.let { GameSchemaProbe.characterIdFit(schema, it) })
        model.addAttribute("bridgeCharacterIdFormat", server.characterIdFormat)
        model.addAttribute("defaultSlots", schema.defaultSlots)
        model.addAttribute("defaultSlotsSource", schema.defaultSlotsSource)
        model.addAttribute("slotsMapped", CharacterSlotQueries.available(schema))
        model.addAttribute("maxSlots", CharacterIdFormat.MAX_SLOT_SCAN)
        model.addAttribute("plateRules", plateSettings.of(server))
        model.addAttribute("plateMaxLength", PlateFormat.MAX_LENGTH)
        model.addAttribute("plateDefaultPattern", PlateFormat.DEFAULT_PATTERN)
        if (plates) {
            model.addAttribute("plateSurveyed", true)
            model.addAttribute("plateSurvey", if (catalog != null) plateLocations.survey(server) else null)
        }
        if (suggest != null && catalog != null) {
            model.addAttribute("suggestKind", suggest)
            model.addAttribute("suggestions", gameSql.of(server)?.let { GameReferenceSuggest.run(suggest, schema, catalog, it) })
        }
        return "settings/server-database"
    }

    @PostMapping("/profiles")
    fun saveProfiles(
        @PathVariable key: String,
        @RequestParam(defaultValue = "") framework: String,
        @RequestParam(defaultValue = "auto") scriptMode: String,
        @RequestParam(required = false) scripts: List<String>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.profiles-saved")) { server, actor ->
        val scriptKeys = if (scriptMode == "auto") null else scripts.orEmpty()
        // Automatic: a detected profile without a tick is left out (a guess from the tables the owner does not want).
        val excluded = if (scriptKeys == null) schemas.excludedFromTicks(server, scripts.orEmpty()) else emptyList()
        schemas.saveSelection(server, framework.ifBlank { null }, scriptKeys, actor, excluded)
    }

    @PostMapping("/refresh")
    fun refresh(@PathVariable key: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String =
        act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.refreshed")) { server, _ -> schemas.forget(server) }

    /**
     * [mode] `profile` = drop the override, `absent` = not on this server, `column` = [column] (+ [json], + [format]
     * for a date field, + [values] `admitted=1; waiting=0` for a field with fixed values, empty = its defaults).
     */
    @PostMapping("/field")
    fun saveField(
        @PathVariable key: String,
        @RequestParam entity: String,
        @RequestParam field: String,
        @RequestParam mode: String,
        @RequestParam(defaultValue = "") column: String,
        @RequestParam(defaultValue = "") json: String,
        @RequestParam(defaultValue = "") format: String,
        @RequestParam(defaultValue = "") values: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.field-saved", "$entity.$field")) { server, actor ->
        val gameField = GameEntities.byKey(entity)?.field(field) ?: throw SchemaInputException(UiMessage("game-schema.error.unknown-field"))
        val mapping = when (mode) {
            "profile" -> null
            "absent" -> FieldMapping.Absent
            else -> {
                val dateFormat = format.trim().ifEmpty { null }?.let(DateFormat::of)
                if (dateFormat != null && gameField.type != FieldType.DATE) throw SchemaInputException(UiMessage("game-schema.error.format-date-only"))
                val valueMap = values.trim().ifEmpty { null }?.let { ValueMap.parse(gameField, it) }
                FieldMapping.Column(SqlIdentifier.of(column.trim()), json.trim().ifEmpty { null }?.let(JsonPath::of), dateFormat, valueMap)
            }
        }
        schemas.saveField(server, gameField, mapping, actor)
    }

    /** Empty [table] = the profiles decide again. */
    @PostMapping("/table")
    fun saveTable(
        @PathVariable key: String,
        @RequestParam entity: String,
        @RequestParam(defaultValue = "") table: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.table-saved", entity)) { server, actor ->
        val gameEntity = GameEntities.byKey(entity) ?: throw SchemaInputException(UiMessage("game-schema.error.unknown-entity"))
        schemas.saveTable(server, gameEntity, table.trim().ifEmpty { null }?.let(SqlIdentifier::of), actor)
    }

    @PostMapping("/reference")
    fun saveReference(
        @PathVariable key: String,
        @RequestParam kind: ReferenceKind,
        @RequestParam table: String,
        @RequestParam column: String,
        @RequestParam match: ReferenceMatch,
        @RequestParam role: ReferenceRole,
        @RequestParam(defaultValue = "") note: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.reference-saved")) { server, actor ->
        val entry = ReferenceEntry(kind, SqlIdentifier.of(table.trim()), SqlIdentifier.of(column.trim()), match, role, note.trim().take(300).ifEmpty { null })
        schemas.saveReference(server, entry, actor)
    }

    /** `remove` drops a profile entry for this server, `reset` undoes an own entry or a removal. */
    @PostMapping("/reference/{action}")
    fun changeReference(
        @PathVariable key: String,
        @PathVariable action: String,
        @RequestParam id: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.reference-changed")) { server, actor ->
        if (id.length > 160 || !REFERENCE_ID.matches(id)) throw SchemaInputException(UiMessage("game-schema.error.reference"))
        when (action) {
            "remove" -> schemas.removeReference(server, id, actor)
            "reset" -> schemas.resetReference(server, id, actor)
            else -> throw SchemaInputException(UiMessage("game-schema.error.action"))
        }
    }

    /** [mode] `profile` = drop the own format (profiles or framework default decide), else [format] as a template. */
    @PostMapping("/character-id")
    fun saveCharacterId(
        @PathVariable key: String,
        @RequestParam mode: String,
        @RequestParam(defaultValue = "") format: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.flash.character-id-saved")) { server, actor ->
        val chosen = if (mode == "profile") null else CharacterIdFormat.of(format.trim())
        schemas.saveCharacterIdFormat(server, chosen, actor)
    }

    /** [mode] `profile` = drop the own value (the multicharacter profile decides), else [slots]. */
    @PostMapping("/character-slots")
    fun saveDefaultSlots(
        @PathVariable key: String,
        @RequestParam mode: String,
        @RequestParam(required = false) slots: Int?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.slots.flash.saved")) { server, actor ->
        val value = if (mode == "profile") null else slots ?: throw SchemaInputException(UiMessage("game-schema.slots.error.range", CharacterIdFormat.MAX_SLOT_SCAN))
        schemas.saveDefaultSlots(server, value, actor)
    }

    /** Unticked boxes are not sent: a missing parameter means "no". */
    @PostMapping("/plates/comparison")
    fun savePlateComparison(
        @PathVariable key: String,
        @RequestParam(defaultValue = "false") ignoreCase: Boolean,
        @RequestParam(defaultValue = "false") trimEdges: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.plates.flash.comparison-saved"), PLATES) { server, actor ->
        plateSettings.saveComparison(server, PlateComparison(ignoreCase, trimEdges), actor)
    }

    /** [mode] `default` = back to `@@@ ###` with 8 characters, else [pattern] and [maxLength]. */
    @PostMapping("/plates/format")
    fun savePlateFormat(
        @PathVariable key: String,
        @RequestParam(defaultValue = "format") mode: String,
        @RequestParam(defaultValue = "") pattern: String,
        @RequestParam(defaultValue = "0") maxLength: Int,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.plates.flash.format-saved"), PLATES) { server, actor ->
        plateSettings.saveFormat(server, if (mode == "default") null else PlateFormat.of(pattern.trim(), maxLength), actor)
    }

    /**
     * [listed] = every place the form showed with a box, [rewrite] = the ticked ones. Places the form did not show
     * keep their setting; the vehicle row and `record` references always move and are never stored as kept.
     */
    @PostMapping("/plates/columns")
    fun savePlateColumns(
        @PathVariable key: String,
        @RequestParam(required = false) listed: List<String>?,
        @RequestParam(required = false) rewrite: List<String>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, UiMessage("game-schema.plates.flash.columns-saved"), PLATES_SEARCHED) { server, actor ->
        val shown = listed.orEmpty().toSet()
        val forced = plateLocations.forcedLabels(server)
        val kept = (plateSettings.of(server).keptColumns - shown) + (shown - rewrite.orEmpty().toSet())
        plateSettings.saveKeptColumns(server, kept - forced, actor)
    }

    @GetMapping("/export")
    fun export(@PathVariable key: String, authentication: Authentication): ResponseEntity<String> {
        administrator(authentication) ?: return ResponseEntity.status(403).build()
        val server = servers.find(ServerKey.parse(key)) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/yaml; charset=UTF-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"game-schema-${server.key}.yml\"")
            .body(schemas.exportYaml(server, messages.get("game-schema.overrides.heading")))
    }

    @PostMapping("/import")
    fun import(
        @PathVariable key: String,
        @RequestParam yaml: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        try {
            val count = schemas.importYaml(server, yaml, webUser.auditActor)
            redirectAttributes.addFlashAttribute("success", messages.get("game-schema.flash.imported", count))
        } catch (e: SchemaYamlException) {
            redirectAttributes.addFlashAttribute("errors", e.problems.map { messages.get(it) })
        }
        return page(server)
    }

    private fun act(
        key: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        success: UiMessage,
        anchor: String = "",
        change: (GameServer, String) -> Unit,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        try {
            change(server, webUser.auditActor)
            redirectAttributes.addFlashAttribute("success", messages.get(success))
        } catch (e: SchemaInputException) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get(e.problem)))
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("errors", listOf(e.message))
        }
        return page(server) + anchor
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private val WebUser.auditActor: String get() = AuditActor.of(this)

    private fun page(server: GameServer) = "redirect:/settings/servers/${server.key}/database"

    private companion object {
        const val LIST = "redirect:/settings/servers"
        val REFERENCE_ID = Regex("^[A-Z_]+:[A-Za-z0-9_$]+\\.[A-Za-z0-9_$]+$")
        const val PLATES = "#plates"

        /** Back to the list of places, searched again, so the saved choice shows. */
        const val PLATES_SEARCHED = "?plates=true#plates"
    }
}
