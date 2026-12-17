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
 * Singleton: verification panel with **one** button (`te_cm_verify`). A click grants [grantRoleIds] and removes
 * [removeRoleIds]. Access through `DiscordVerificationConfigService`.
 *
 * [messageChannelId]/[messageId] point to the message actually posted and are set **only** by the publisher through
 * `updateMessageRef`; `save()` leaves them untouched. If [channelId] differs from [messageChannelId], the publisher
 * posts anew on the next send.
 */
@Entity
@Table(name = "discord_verification_config")
class DiscordVerificationConfig(
    var enabled: Boolean = false,

    /** Desired channel for the panel. */
    var channelId: Long = 0L,

    /** Channel holding the posted message (0 = never sent). */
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

    /** Unicode emoji or `<:name:id>` / `<a:name:id>`; empty = no emoji. */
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

    /** Minimum age of the Discord account in days; 0 = no check. */
    var minAccountAgeDays: Int = 0,

    @Column(length = Length.LONG32)
    var successMessage: String = "Du bist jetzt verifiziert – willkommen auf {server}!",

    @Column(length = Length.LONG32)
    var alreadyVerifiedMessage: String = "Du bist bereits verifiziert.",

    @Column(length = Length.LONG32)
    var tooYoungMessage: String = "Dein Discord-Konto ist noch zu neu. Bitte versuche es später erneut.",

    // Rules dialog: optional, off by default

    /** On: the button first opens a dialog with rules, a required checkbox and an optional control question. */
    @Column(nullable = false)
    var rulesEnabled: Boolean = false,

    /** Second button "Form not loading?": the rules as a message with answer buttons. */
    @Column(nullable = false)
    var rulesFallback: Boolean = true,

    /** Dialog title (Discord: at most 45 characters). */
    @Column(length = 45, nullable = false)
    var rulesTitle: String = "Server-Regeln",

    /** Short version of the rules (Markdown), shown as info text at the top of the dialog. */
    @Column(length = Length.LONG32, nullable = false)
    var rulesText: String = "",

    /** Text next to the required checkbox (at most 100 characters). */
    @Column(length = 100, nullable = false)
    var rulesCheckboxText: String = "Ich habe die Regeln gelesen und akzeptiere sie.",

    /** Control question (at most 45 characters); empty = no question. */
    @Column(length = 45, nullable = false)
    var rulesQuestion: String = "",

    @Column(length = 100, nullable = false)
    var rulesCorrectAnswer: String = "",

    /** Wrong answers, one per line (1–9). */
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
