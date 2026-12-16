package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.SystemTime
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import de.topicelite.admin_panel.models.AbsenceEventDto
import de.topicelite.admin_panel.services.database.AbsenceRejected
import de.topicelite.admin_panel.services.database.WebUserAbsenceService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import java.time.LocalDate
import java.time.LocalDateTime

@Controller
@RequestMapping("/profile")
class ProfileController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserAbsenceService: WebUserAbsenceService,
    private val webUserService: WebUserService,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val messages: PanelMessages,
) {

    @GetMapping("/design")
    fun design(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        model.addAttribute("webUser", webUser)
        model.addAttribute("themes", DesignTheme.entries)
        model.addAttribute("cornersOptions", DesignCorners.entries)
        model.addAttribute("accents", DesignAccent.entries)
        model.addAttribute("densities", DesignDensity.entries)
        model.addAttribute("languages", PanelLanguage.entries)
        model.addAttribute("chosenLanguage", PanelLanguage.fromTag(webUser.language))
        return "profile/design"
    }

    /**
     * Language of the panel for this user; an empty or unknown value means "follow the browser".
     * The next request is rendered in it ([de.topicelite.admin_panel.i18n.PanelLocaleResolver]).
     */
    @PostMapping("/language")
    fun saveLanguage(
        @RequestParam(required = false, defaultValue = "") language: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val webUserId = webUser.id ?: return "redirect:/profile/design"
        val chosen = PanelLanguage.fromTag(language)
        webUserService.updateLanguage(webUserId, chosen)
        redirectAttributes.addFlashAttribute("languageSaved", true)
        return "redirect:/profile/design"
    }

    @PostMapping("/design/save")
    @ResponseBody
    fun saveDesign(
        // Alle optional: ein Tab, der vor einem Update geladen wurde, schickt ein neues Feld nicht mit.
        // Ein 400 darauf wertet tePost nicht aus — Speichern täte scheinbar nichts. Fehlt ein Wert, gilt der Standard.
        @RequestParam(required = false) theme: String?,
        @RequestParam(required = false) corners: String?,
        @RequestParam(required = false) accent: String?,
        @RequestParam(required = false) density: String?,
        authentication: Authentication,
    ): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val webUserId = webUser.id ?: return mapOf("success" to false)
        // Unbekannte Werte (manipulierter POST) fallen still auf den Standard zurück statt 500.
        val parsedTheme = DesignTheme.entries.find { it.name == theme } ?: DesignTheme.PURE_BLACK
        val parsedCorners = DesignCorners.entries.find { it.name == corners } ?: DesignCorners.SHARP
        val parsedAccent = DesignAccent.entries.find { it.name == accent } ?: DesignAccent.PANEL
        val parsedDensity = DesignDensity.entries.find { it.name == density } ?: DesignDensity.COMFORTABLE
        webUserService.updateDesign(webUserId, parsedTheme, parsedCorners, parsedAccent, parsedDensity)
        // Ohne Dichte: das IC-Menü hat feste Abstände, `/v1/design/update` kennt den Parameter nicht.
        icPermissionGroupService.pushDesignToOnlinePlayer(
            webUser, parsedTheme.name.lowercase(), parsedCorners.name.lowercase(), parsedAccent.name.lowercase()
        )
        return mapOf("success" to true)
    }

    @GetMapping("/absence")
    fun absence(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        model.addAttribute("webUser", webUser)
        model.addAttribute("currentUserId", webUser.id)
        return "profile/absence"
    }

    /**
     * Event-Feed für FullCalendar. Die Lib ruft mit `start`/`end` des sichtbaren Bereichs auf
     * (ISO, je nach Ansicht mit Uhrzeit/Offset) — daher nur den Datumsteil parsen. Liefert die
     * Abwesenheiten **aller** User; `own` markiert die eigenen (nur die sind editierbar).
     */
    @GetMapping("/absence/events")
    @ResponseBody
    fun absenceEvents(
        @RequestParam start: String,
        @RequestParam end: String,
        authentication: Authentication
    ): List<AbsenceEventDto> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val from = LocalDate.parse(start.substring(0, 10))
        val to = LocalDate.parse(end.substring(0, 10))
        return webUserAbsenceService.getAbsenceEvents(from, to, webUser.id)
    }

    @PostMapping("/absence/create")
    @ResponseBody
    fun createAbsence(
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) start: LocalDateTime,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) end: LocalDateTime,
        @RequestParam(required = false, defaultValue = "false") allDay: Boolean,
        @RequestParam(required = false, defaultValue = "") reason: String,
        authentication: Authentication
    ): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        webUserAbsenceService.create(webUser, start, end, allDay, reason)
        return mapOf("success" to true)
    }

    @PostMapping("/absence/update")
    @ResponseBody
    fun updateAbsence(
        @RequestParam id: Long,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) start: LocalDateTime,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) end: LocalDateTime,
        @RequestParam(required = false, defaultValue = "false") allDay: Boolean,
        @RequestParam(required = false, defaultValue = "") reason: String,
        authentication: Authentication
    ): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        webUserAbsenceService.update(id, webUser, start, end, allDay, reason)
        return mapOf("success" to true)
    }

    /**
     * Löscht ohne Rückfrage; für das „Rückgängig" der Oberfläche kommen die Werte des gelöschten
     * Eintrags zurück (Wanduhr der Systemzeitzone, wie `/absence/create` sie annimmt).
     */
    @PostMapping("/absence/delete")
    @ResponseBody
    fun deleteAbsence(@RequestParam id: Long, authentication: Authentication): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val deleted = webUserAbsenceService.delete(id, webUser)
            ?: return mapOf("success" to true)

        return mapOf(
            "success" to true,
            "deleted" to mapOf(
                "start" to SystemTime.toLocal(deleted.startAt).toString(),
                "end" to SystemTime.toLocal(deleted.endAt).toString(),
                "allDay" to deleted.allDay,
                "reason" to deleted.reason,
            ),
        )
    }

    /**
     * Validierungsfehler → JSON statt 500, Text in der Sprache der Anfrage. [AbsenceRejected] (Ende < Start, fremder
     * Eintrag) nennt den Grund; jede andere `IllegalArgumentException` bekommt den allgemeinen Satz, damit keine
     * Bibliotheksmeldung im Kalender landet.
     */
    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseBody
    fun handleValidation(ex: IllegalArgumentException): Map<String, Any> =
        mapOf("success" to false, "error" to messages.get((ex as? AbsenceRejected)?.userMessage ?: UiMessage("profile.absence.error.invalid")))
}
