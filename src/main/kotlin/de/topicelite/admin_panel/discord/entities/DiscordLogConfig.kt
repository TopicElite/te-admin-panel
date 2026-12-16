package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Singleton: globale Einstellungen der Discord-Logs. Je Ereignis gibt es zusätzlich eine Zeile in
 * [DiscordLogEventSetting]. Gelesen wird zur Laufzeit **nie direkt**, sondern über den
 * In-Memory-Snapshot `DiscordLogConfigService.snapshot()` — Events treffen so nie die DB.
 */
@Entity
@Table(name = "discord_log_config")
class DiscordLogConfig(
    /** Hauptschalter — aus = es wird gar nichts geloggt und nichts gecacht. */
    var enabled: Boolean = false,

    /** Kanal für alle Ereignisse ohne eigenen Kanal (0 = keiner). */
    var defaultChannelId: Long = 0L,

    /** Nachrichten/Namen/Avatare von Bots ignorieren (Beitritt/Austritt werden trotzdem geloggt). */
    var ignoreBots: Boolean = true,

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_channel", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "channel_id")
    var ignoredChannelIds: MutableSet<Long> = mutableSetOf(),

    /** Kategorien — gilt für alle Kanäle (und deren Threads) darin. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_category", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "channel_id")
    var ignoredCategoryIds: MutableSet<Long> = mutableSetOf(),

    /** Nachrichten von Mitgliedern mit einer dieser Rollen werden weder gecacht noch geloggt. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_role", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "role_id")
    var ignoredRoleIds: MutableSet<Long> = mutableSetOf(),

    /** Nachrichteninhalte in `discord_message_cache` speichern (nötig für Inhalt in Bearbeitet/Gelöscht-Logs). */
    var messageCacheEnabled: Boolean = true,

    /** Aufbewahrung des Nachrichten-Caches in Tagen, 1..30 (DSGVO). */
    var messageCacheRetentionDays: Int = 7,

    /** „Gelöscht von" per Audit-Log ermitteln (best effort, kostet einen Audit-Log-Abruf je 2 s). */
    var resolveDeleteActor: Boolean = true,

    var updatedAt: LocalDateTime? = null,

    @Column(length = 100)
    var updatedBy: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordLogConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
