package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Singleton: Verifizierungs-Panel mit **einem** Button (`te_cm_verify`). Ein Klick vergibt
 * [grantRoleIds] und entzieht [removeRoleIds]. Zugriff über `DiscordVerificationConfigService`.
 *
 * [messageChannelId]/[messageId] zeigen auf die tatsächlich gepostete Nachricht und werden
 * **nur** vom Publisher über `updateMessageRef` gesetzt — `save()` lässt sie unangetastet.
 * Weicht [channelId] von [messageChannelId] ab, postet der Publisher beim nächsten Senden neu.
 */
@Entity
@Table(name = "discord_verification_config")
class DiscordVerificationConfig(
    var enabled: Boolean = false,

    /** Gewünschter Kanal für das Panel. */
    var channelId: Long = 0L,

    /** Kanal, in dem die gepostete Nachricht liegt (0 = nie gesendet). */
    var messageChannelId: Long = 0L,

    var messageId: Long = 0L,

    @Embedded
    var design: DiscordMessageDesign = DiscordMessageDesign(
        title = "Verifizierung",
        description = "Klicke auf den Button, um dich zu verifizieren und den Server freizuschalten.",
        accentColor = "#2ECC71",
    ),

    @Column(length = 80)
    var buttonLabel: String = "Verifizieren",

    /** Unicode-Emoji oder `<:name:id>` / `<a:name:id>`; leer = ohne Emoji. */
    @Column(length = 100)
    var buttonEmoji: String = "✅",

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var buttonStyle: DiscordButtonStyle = DiscordButtonStyle.SUCCESS,

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_verification_grant_role", joinColumns = [JoinColumn(name = "discord_verification_config_id")])
    @Column(name = "role_id")
    var grantRoleIds: MutableSet<Long> = mutableSetOf(),

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_verification_remove_role", joinColumns = [JoinColumn(name = "discord_verification_config_id")])
    @Column(name = "role_id")
    var removeRoleIds: MutableSet<Long> = mutableSetOf(),

    /** Mindestalter des Discord-Kontos in Tagen; 0 = keine Prüfung. */
    var minAccountAgeDays: Int = 0,

    @Column(length = Length.LONG32)
    var successMessage: String = "Du bist jetzt verifiziert – willkommen auf {server}!",

    @Column(length = Length.LONG32)
    var alreadyVerifiedMessage: String = "Du bist bereits verifiziert.",

    @Column(length = Length.LONG32)
    var tooYoungMessage: String = "Dein Discord-Konto ist noch zu neu. Bitte versuche es später erneut.",

    // Regel-Fenster: zuschaltbar, Standard aus

    /** An: Der Button öffnet erst ein Fenster mit Regeln, Pflicht-Haken und ggf. Kontrollfrage. */
    @Column(nullable = false)
    var rulesEnabled: Boolean = false,

    /** Zweiter Button „Formular lädt nicht?“ — Regeln als Nachricht mit Antwort-Buttons. */
    @Column(nullable = false)
    var rulesFallback: Boolean = true,

    /** Fenstertitel (Discord: höchstens 45 Zeichen). */
    @Column(length = 45, nullable = false)
    var rulesTitle: String = "Server-Regeln",

    /** Regel-Kurzfassung (Markdown), oben im Fenster als Infotext. */
    @Column(length = Length.LONG32, nullable = false)
    var rulesText: String = "",

    /** Text neben dem Pflicht-Haken (höchstens 100 Zeichen). */
    @Column(length = 100, nullable = false)
    var rulesCheckboxText: String = "Ich habe die Regeln gelesen und akzeptiere sie.",

    /** Kontrollfrage (höchstens 45 Zeichen); leer = keine Frage. */
    @Column(length = 45, nullable = false)
    var rulesQuestion: String = "",

    @Column(length = 100, nullable = false)
    var rulesCorrectAnswer: String = "",

    /** Falsche Antworten, eine je Zeile (1–9). */
    @Column(length = Length.LONG32, nullable = false)
    var rulesWrongAnswers: String = "",

    var updatedAt: LocalDateTime? = null,

    @Column(length = 100)
    var updatedBy: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordVerificationConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
