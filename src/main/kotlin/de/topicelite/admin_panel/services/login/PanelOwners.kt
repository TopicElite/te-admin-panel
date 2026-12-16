package de.topicelite.admin_panel.services.login

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import org.slf4j.LoggerFactory
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicLong

/**
 * Owners of the panel: the Discord IDs in the property `panel.owners` (comma-separated).
 *
 * - Read from the [Environment] on every call, never stored in the database. Whoever is removed
 *   from the property is no owner any more on the next evaluation.
 * - `isOwner = discordId in panel.owners`; `isAdmin = isOwner || WebUser.administratorGranted`
 *   (see `WebUser.administrator`).
 * - While `panel.owners` is empty, the first-run setup may adopt the Discord ID of the probe login
 *   **for this run only** ([adoptForSetup]). It is kept in memory and gone after a restart, so
 *   the ID has to be written into the property.
 *
 * Entities have no access to Spring beans, so the instance registers itself in [Companion] and
 * `WebUser` asks [Companion.isOwner]. Docs: `docs/owner-and-permissions.md`.
 */
@Component
class PanelOwners(private val environment: Environment) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val adopted = AtomicLong(NOBODY)

    @Volatile
    private var parsed: Parsed = Parsed("", emptySet())

    private data class Parsed(val raw: String, val ids: Set<Long>)

    init {
        current = this
        warnIfUnusable()
    }

    /**
     * `panel.owners` is not set at all. Only then may the setup adopt the probe login: a list with
     * entries but without a valid ID is a typo, not an invitation to whoever holds the setup code.
     */
    fun unset(): Boolean = environment.getProperty(PROPERTY).isNullOrBlank()

    /** Warns at start-up: invalid entries (via [configured]) and a list without any valid ID. */
    private fun warnIfUnusable() {
        if (!unset() && configured().isEmpty()) {
            log.warn("{} is set but contains no valid Discord ID: nobody is owner, and the setup does not offer to adopt a login", PROPERTY)
        }
    }

    /** Discord IDs from `panel.owners`; invalid entries are skipped with a warning. */
    fun configured(): Set<Long> {
        val raw = environment.getProperty(PROPERTY).orEmpty()
        val cached = parsed
        if (cached.raw == raw) return cached.ids
        val ids = parse(raw) { invalid -> log.warn("{} contains an invalid Discord ID '{}', ignored", PROPERTY, invalid) }
        parsed = Parsed(raw, ids)
        return ids
    }

    fun isOwner(discordId: DiscordId?): Boolean {
        if (discordId == null) return false
        return discordId.value in configured() || discordId.value == adopted.get()
    }

    /** ID adopted by the setup while `panel.owners` is empty; `null` otherwise. */
    fun adoptedOwner(): Long? = adopted.get().takeIf { it != NOBODY && unset() }

    /**
     * Makes [discordId] an owner until the next restart. Only allowed while `panel.owners` is empty
     * and nobody was adopted yet; returns `false` otherwise.
     */
    fun adoptForSetup(discordId: DiscordId): Boolean {
        if (!unset()) return false
        if (!adopted.compareAndSet(NOBODY, discordId.value)) return adopted.get() == discordId.value
        log.warn("Discord ID {} is owner until the next restart. Add it to the properties: {}={}",
            discordId.value, PROPERTY, discordId.value)
        return true
    }

    companion object {
        const val PROPERTY = "panel.owners"

        /** The same as an environment variable, as operators set it (Docker, systemd); pages name this one. */
        const val ENV_NAME = "PANEL_OWNERS"

        /** Value of the adopted ID while nobody was adopted; real Discord IDs are positive. */
        private const val NOBODY = 0L

        @Volatile
        private var current: PanelOwners? = null

        /** Owner check for code without access to the bean (entities). `false` before the context is up. */
        fun isOwner(discordId: DiscordId?): Boolean = current?.isOwner(discordId) ?: false

        /** Replaces the registered instance; for tests only. */
        fun install(owners: PanelOwners?) {
            current = owners
        }

        fun parse(raw: String?, onInvalid: (String) -> Unit = {}): Set<Long> =
            raw.orEmpty().split(',', ';', ' ', '\n', '\t')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { entry -> entry.toLongOrNull()?.takeIf { it > 0 } ?: run { onInvalid(entry); null } }
                .toSet()
    }
}
