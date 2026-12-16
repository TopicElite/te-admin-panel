package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.enums.TwitchCreatorTier
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import de.topicelite.admin_panel.twitch.services.StreamerExtension
import de.topicelite.admin_panel.twitch.services.StreamerExtensions
import de.topicelite.admin_panel.twitch.services.StreamerHookResult
import de.topicelite.admin_panel.twitch.services.TwitchEventService
import de.topicelite.admin_panel.twitch.services.TwitchHelixService
import de.topicelite.admin_panel.twitch.services.TwitchNotifyConfigService
import de.topicelite.admin_panel.twitch.services.TwitchNotifyService
import de.topicelite.admin_panel.twitch.services.TwitchSessionService
import de.topicelite.admin_panel.twitch.services.TwitchStateService
import de.topicelite.admin_panel.twitch.services.TwitchStreamerService
import de.topicelite.admin_panel.twitch.services.TwitchWeekStats
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields

/** One streamer: the detail page with the weekly statistics, and creating, editing, pausing and deleting streamers. */
@Controller
class TwitchStreamerController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val configService: TwitchNotifyConfigService,
    private val streamerService: TwitchStreamerService,
    private val stateService: TwitchStateService,
    private val sessionService: TwitchSessionService,
    private val helixService: TwitchHelixService,
    private val eventService: TwitchEventService,
    private val notifyService: TwitchNotifyService,
    private val userService: UserService,
    private val extensions: StreamerExtensions,
    private val panelMessages: PanelMessages,
) {
    private val rights = TwitchRights(extensions)

    /** Everything about one streamer; `week` = any day of the wanted calendar week (ISO date), default this week. */
    @GetMapping("/twitch/streamer/{id}/view")
    fun viewStreamer(
        @PathVariable id: Long,
        @RequestParam(required = false) week: String?,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canView(webUser)) return NO_PERMISSION

        // With the user: the page shows the Discord link, and `user` is LAZY with open-in-view off.
        val streamer = streamerService.findByIdWithUser(id).orElse(null) ?: return OVERVIEW
        refreshFromHelix(streamer)

        model.addAttribute("webUser", webUser)
        model.addAttribute("canManageStreamers", rights.canManageStreamers(webUser))
        model.addAttribute("twitchAvailable", helixService.available)
        model.addAttribute("tiers", TwitchCreatorTier.entries)
        model.addAttribute("streamer", detailOf(streamer))
        addWeek(model, streamer, TwitchFormat.weekStart(week, SystemTime.today()))
        return "twitch/streamer"
    }

    private fun detailOf(streamer: TwitchStreamer): StreamerDetail {
        val state = stateService.findAllWithStreamer().firstOrNull { it.streamer.id == streamer.id }
        val status = state?.status ?: TwitchStreamStatus.OFFLINE
        val lastSession = sessionService.lastSession(streamer)
        return StreamerDetail(
            id = streamer.id ?: 0L,
            loginName = streamer.loginName,
            displayName = streamer.displayName.ifBlank { streamer.loginName },
            profileImageUrl = streamer.profileImageUrl,
            enabled = streamer.enabled,
            note = streamer.note,
            tier = streamer.tier,
            discordName = streamer.user?.username,
            discordId = streamer.user?.discordIdLong?.toString(),
            createdAt = streamer.createdAt,
            twitchCreatedAt = streamer.twitchCreatedAt,
            status = status,
            statusLabel = panelMessages.get(status.labelKey),
            currentTitle = state?.currentTitle.orEmpty(),
            currentGame = state?.currentGame.orEmpty(),
            viewerCount = state?.viewerCount ?: 0,
            lastLiveAt = lastSession?.effectiveEnd,
            liveNow = lastSession?.running == true,
        )
    }

    /** Statistics and history of one calendar week, with the week navigation (no look into the future). */
    private fun addWeek(model: Model, streamer: TwitchStreamer, weekStart: LocalDate) {
        val thisWeek = TwitchFormat.weekStart(null, SystemTime.today())
        val sessions = sessionService.sessionsBetween(
            streamer,
            SystemTime.startOfDayUtc(weekStart),
            SystemTime.startOfDayUtc(weekStart.plusWeeks(1)),
        )

        val stats = TwitchWeekStats.aggregate(sessions)
        model.addAttribute("stats", stats)
        model.addAttribute("statsTotalDuration", TwitchFormat.duration(stats.totalSeconds))
        model.addAttribute("statsMatchedDuration", TwitchFormat.duration(stats.matchedSeconds))
        val historyDateFormat = DateTimeFormatter.ofPattern(
            panelMessages.get("twitch.format.history-date"), LocaleContextHolder.getLocale(),
        )
        model.addAttribute("sessions", sessions.map { toRow(it, historyDateFormat) })

        // The whitelist is global; when it is off every title matches and both columns are equal. The page says so.
        model.addAttribute("whitelistActive", configService.getConfig().titleWhitelistEnabled)

        model.addAttribute("weekStart", weekStart)
        model.addAttribute("weekEnd", weekStart.plusDays(6))
        model.addAttribute("weekNumber", weekStart.get(WeekFields.ISO.weekOfWeekBasedYear()))
        model.addAttribute("prevWeek", weekStart.minusWeeks(1).toString())
        model.addAttribute("nextWeek", if (weekStart < thisWeek) weekStart.plusWeeks(1).toString() else null)
    }

    private fun toRow(session: TwitchStreamSession, historyDateFormat: DateTimeFormatter) = SessionRow(
        dateLabel = historyDateFormat.format(SystemTime.toLocal(session.startedAt)),
        startedAt = session.startedAt,
        endedAt = session.endedAt,
        running = session.running,
        duration = TwitchFormat.duration(
            Duration.between(session.startedAt, session.effectiveEnd).seconds.coerceAtLeast(0),
        ),
        matchedDuration = TwitchFormat.duration(session.matchedSeconds),
        matched = session.matched,
        avgViewers = if (session.viewerSamples > 0) (session.viewerSum / session.viewerSamples).toInt() else 0,
        peakViewers = session.peakViewers,
        title = session.lastTitle,
        game = session.lastGame,
    )

    /**
     * Pulls `twitchCreatedAt`, display name and picture from Helix once per streamer (while `twitchCreatedAt` is
     * missing); otherwise a Twitch rename would show the old name forever.
     */
    private fun refreshFromHelix(streamer: TwitchStreamer) {
        if (!helixService.available) return
        if (streamer.twitchCreatedAt != null) return

        val twitchUser = helixService.findUserByLogin(streamer.loginName) ?: return
        streamer.twitchCreatedAt = twitchUser.createdAt?.let(SystemTime::fromInstant)
        twitchUser.displayName?.takeIf { it.isNotBlank() }?.let { streamer.displayName = it }
        twitchUser.profileImageUrl?.takeIf { it.isNotBlank() }?.let { streamer.profileImageUrl = it }
        streamerService.save(streamer)
    }

    /**
     * Inline edit with a whitelist of fields (pattern of `FactionService.updateField`). Data of a script module
     * can hang on tier and Discord link ([StreamerExtension]): it may refuse the change or follow it.
     */
    @PostMapping("/twitch/streamer/{id}/field")
    fun updateField(
        @PathVariable id: Long,
        @RequestParam field: String,
        @RequestParam(defaultValue = "") value: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageStreamers(webUser)) return NO_PERMISSION

        val back = streamerPage(id)
        val streamer = streamerService.findByIdWithUser(id).orElse(null) ?: return OVERVIEW
        val notes = mutableListOf<String>()
        val error = when (field) {
            "note" -> {
                streamer.note = value.trim()
                null
            }
            "tier" -> changeTier(streamer, value, webUser, notes)
            "user" -> changeUser(streamer, value, webUser, notes)
            else -> panelMessages.get("twitch.error.unknown-field", field)
        }
        if (error != null) {
            redirectAttributes.addFlashAttribute("error", error)
            return back
        }
        streamerService.save(streamer)

        redirectAttributes.addFlashAttribute("success", (listOf(panelMessages.get("twitch.saved")) + notes).joinToString(" "))
        return back
    }

    /**
     * Empty value = remove the tier. An unknown value must NOT fall back to `null` silently, a typo in the POST
     * would delete the tier. Returns the error text or `null`.
     */
    private fun changeTier(streamer: TwitchStreamer, value: String, webUser: WebUser, notes: MutableList<String>): String? {
        val raw = value.trim().ifBlank { null }
        val newTier = raw?.let { runCatching { TwitchCreatorTier.valueOf(it) }.getOrNull() }
        if (raw != null && newTier == null) return panelMessages.get("twitch.error.unknown-tier", raw)
        val oldDiscordId = discordIdOf(streamer.user)
        if (oldDiscordId != null && newTier != streamer.tier) {
            runHooks(notes) { it.beforeTierChange(oldDiscordId, newTier?.level, webUser) }?.let { return it }
        }
        streamer.tier = newTier
        return null
    }

    /** `value` = panel user id, empty = remove the Discord link. Returns the error text or `null`. */
    private fun changeUser(streamer: TwitchStreamer, value: String, webUser: WebUser, notes: MutableList<String>): String? {
        val raw = value.trim().ifBlank { null }
        val newUser = raw?.let { it.toLongOrNull()?.let { userId -> runCatching { userService.getById(userId) }.getOrNull() } }
        if (raw != null && newUser == null) return panelMessages.get("twitch.error.user-missing")
        val oldDiscordId = discordIdOf(streamer.user)
        val newDiscordId = discordIdOf(newUser)
        if (oldDiscordId != null && newDiscordId != oldDiscordId) {
            runHooks(notes) { it.beforeDiscordChange(oldDiscordId, newDiscordId, webUser) }?.let { return it }
        }
        streamer.user = newUser
        return null
    }

    /** Asks every active script module; the first refusal wins, their notes come as ready text. */
    private fun runHooks(notes: MutableList<String>, check: (StreamerExtension) -> StreamerHookResult): String? {
        extensions.active().forEach { ext ->
            val r = check(ext)
            if (r.error != null) return r.error
            r.message?.let(notes::add)
        }
        return null
    }

    private fun discordIdOf(user: User?): DiscordId? = DiscordId.orNull(user?.discordIdLong)

    /** Typeahead for the streamer link; searches name, Discord tag and Discord id. */
    @GetMapping("/twitch/api/users")
    @ResponseBody
    fun searchUsers(@RequestParam(defaultValue = "") q: String, authentication: Authentication): List<UserOption> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageStreamers(webUser)) return emptyList()

        return streamerService.searchUsers(q).mapNotNull { user ->
            user.id?.let {
                UserOption(
                    id = it,
                    label = if (user.discordTag.isNotBlank() && user.discordTag != user.username)
                        "${user.username} (${user.discordTag})" else user.username,
                    discordId = user.discordIdLong.toString(),
                )
            }
        }
    }

    @PostMapping("/twitch/streamer")
    fun addStreamer(
        @RequestParam loginName: String,
        @RequestParam(required = false) userId: Long?,
        @RequestParam(defaultValue = "") note: String,
        @RequestParam(defaultValue = "") tier: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageStreamers(webUser)) return NO_PERMISSION

        val login = loginName.trim().lowercase()
        if (login.isBlank()) return refuse(redirectAttributes, panelMessages.get("twitch.error.no-login"))
        if (streamerService.findByLogin(login).isPresent) return refuse(redirectAttributes, panelMessages.get("twitch.error.exists", login))

        // Checked against Helix so no dead entry is created.
        val twitchUser = helixService.findUserByLogin(login)
            ?: return refuse(
                redirectAttributes,
                if (helixService.available) panelMessages.get("twitch.error.no-channel", login)
                else panelMessages.get("twitch.error.not-active"),
            )

        val linkedUser = userId?.let { runCatching { userService.getById(it) }.getOrNull() }
        if (userId != null && linkedUser == null) return refuse(redirectAttributes, panelMessages.get("twitch.error.user-gone"))

        streamerService.save(
            TwitchStreamer(
                loginName = login,
                displayName = twitchUser.displayName.orEmpty(),
                twitchUserId = twitchUser.id.orEmpty(),
                profileImageUrl = twitchUser.profileImageUrl.orEmpty(),
                user = linkedUser,
                note = note.trim(),
                // Empty = not rated yet; a broken value must not stop the creation.
                tier = tier.trim().ifBlank { null }?.let { runCatching { TwitchCreatorTier.valueOf(it) }.getOrNull() },
                twitchCreatedAt = twitchUser.createdAt?.let(SystemTime::fromInstant),
            )
        )
        eventService.watch(login)
        redirectAttributes.addFlashAttribute("success", panelMessages.get("twitch.added", login))
        return OVERVIEW
    }

    /** `back=view` returns to the detail page, otherwise to the overview. */
    @PostMapping("/twitch/streamer/{id}/toggle")
    fun toggleStreamer(
        @PathVariable id: Long,
        @RequestParam(required = false) back: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageStreamers(webUser)) return NO_PERMISSION

        val target = if (back == "view") streamerPage(id) else OVERVIEW

        val streamer = streamerService.findById(id).orElse(null) ?: return OVERVIEW
        streamer.enabled = !streamer.enabled
        streamerService.save(streamer)

        if (streamer.enabled) {
            eventService.watch(streamer.loginName)
        } else {
            // Clean up first (remove an open message), then stop watching.
            notifyService.reconcile(streamer, null)
            eventService.unwatch(streamer.loginName)
            // Paused streamers are no longer polled; an open session would otherwise count as running forever.
            sessionService.record(streamer, null, false)
        }

        redirectAttributes.addFlashAttribute(
            "success",
            panelMessages.get(if (streamer.enabled) "twitch.enabled" else "twitch.disabled", streamer.loginName),
        )
        return target
    }

    @PostMapping("/twitch/streamer/{id}/delete")
    fun deleteStreamer(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageStreamers(webUser)) return NO_PERMISSION

        val streamer = streamerService.findById(id).orElse(null) ?: return OVERVIEW
        notifyService.reconcile(streamer, null)
        eventService.unwatch(streamer.loginName)
        stateService.deleteFor(streamer)
        // Without the streamer the sessions could no longer be attributed.
        sessionService.deleteFor(streamer)
        streamerService.delete(streamer)

        redirectAttributes.addFlashAttribute("success", panelMessages.get("twitch.removed", streamer.loginName))
        return OVERVIEW
    }

    private fun refuse(redirectAttributes: RedirectAttributes, text: String): String {
        redirectAttributes.addFlashAttribute("error", text)
        return OVERVIEW
    }

    private fun streamerPage(id: Long) = "redirect:/twitch/streamer/$id/view"

    private companion object {
        const val OVERVIEW = "redirect:/twitch"
    }
}
