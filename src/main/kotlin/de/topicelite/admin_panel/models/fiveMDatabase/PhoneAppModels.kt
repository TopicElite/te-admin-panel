package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Daten der LB-Phone-Apps eines Charakters für `/fivem/character/{id}/phone`
 * (`FiveMPhoneAppsService`). Alles hängt an der **einen** Nummer aus `phone_phones`
 * (`owner_id` = `char{n}:{hash}`), Krypto ausnahmsweise am Charakter-Identifier.
 */

/** Der Charakter samt Handy — Kopf der Seite und Ausgangspunkt jeder Abfrage. */
data class PhoneOwner(
    /** `null`, wenn sich zur Kennung keine Lizenz finden lässt (dann keine Notiz in der Nutzerakte). */
    val licenseHash: String?,
    val identifier: String,
    val fullName: String,
    /** `null`, wenn der Charakter kein Handy registriert hat. */
    val phoneNumber: String?,
    val online: Boolean,
    /** Slot des Charakters (`GameCharacter.slot`), sonst `null`. */
    val charNum: Int? = null,
) {
    val characterPath: String? get() = CharacterLinks.view(identifier)
}

/** The key as its type; every [PhoneOwner] is built from one (`PhoneAppReads.owner`), so it is always valid. */
val PhoneOwner.characterId: CharacterId get() = CharacterId(identifier)

/** Ein Eintrag aus `phone_phone_contacts` des Charakters (PK: `contact_phone_number` + `phone_number`). */
data class PhoneContact(
    val number: String,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val address: String?,
    val favourite: Boolean,
    /** Charakter, dem die Nummer gehört (aus `phone_phones`) — `null` bei fremden/NPC-Nummern. */
    val ownerName: String?,
) {
    val displayName: String get() = "$firstName $lastName".trim().ifBlank { number }
}

/** Ein Gesprächspartner in einem Chat: Nummer, Kontaktname beim Charakter und echter Charaktername. */
data class PhoneChatMember(val number: String, val contactName: String?, val ownerName: String?) {
    val label: String get() = contactName ?: ownerName ?: number
}

/** Ein Chat aus `phone_message_channels`, in dem der Charakter Mitglied ist. */
data class PhoneChat(
    val id: Int,
    val isGroup: Boolean,
    val name: String?,
    val lastMessage: String,
    val lastTimestamp: LocalDateTime?,
    /** Der Charakter hat den Chat in seiner App gelöscht (`phone_message_members.deleted`). */
    val hiddenByOwner: Boolean,
    val unread: Int,
    val messageCount: Int,
    val others: List<PhoneChatMember>,
) {
    val title: String get() = name?.takeIf { it.isNotBlank() } ?: others.joinToString(", ") { it.label }.ifBlank { "Chat #$id" }
}

/** Eine Nachricht aus `phone_message_messages`. */
data class PhoneChatMessage(
    val id: Int,
    val sender: String,
    val senderLabel: String,
    val content: String?,
    val attachments: List<String>,
    val timestamp: LocalDateTime?,
    /** Vom Handy des Charakters gesendet. */
    val own: Boolean,
)

/** Die Social-Apps mit eigenem Konto. `app` ist der Wert in `phone_logged_in_accounts.app`. */
enum class PhoneSocialApp(
    val app: String,
    val label: String,
    val table: String,
    /** Schlüsselspalte des Kontos. */
    val keyColumn: String,
    /** Spalte mit dem Anzeigenamen, `null` = die App kennt keinen. */
    val displayColumn: String?,
    val hasBio: Boolean,
    val hasVerified: Boolean,
    val hasPrivate: Boolean,
    /** Trägt die Tabelle `phone_number` (= Handy, auf dem das Konto angelegt wurde)? */
    val hasPhoneNumber: Boolean,
) {
    INSTAGRAM("Instagram", "InstaPic", "phone_instagram_accounts", "username", "display_name", true, true, true, true),
    TWITTER("Twitter", "Birdy", "phone_twitter_accounts", "username", "display_name", true, true, true, true),
    TIKTOK("TikTok", "Trendy", "phone_tiktok_accounts", "username", "name", true, true, false, true),
    DARKCHAT("DarkChat", "DarkChat", "phone_darkchat_accounts", "username", null, false, false, false, true),
    MAIL("Mail", "Mail", "phone_mail_accounts", "address", null, false, false, false, false);

    companion object {
        fun of(app: String?): PhoneSocialApp? = entries.firstOrNull { it.app.equals(app, ignoreCase = true) }
    }
}

/** Ein Konto einer Social-App, das zu diesem Handy gehört (dort angelegt oder dort angemeldet). */
data class PhoneSocialAccount(
    val app: PhoneSocialApp,
    val username: String,
    val displayName: String?,
    val bio: String?,
    val verified: Boolean,
    val private: Boolean,
    /** Auf dem Handy des Charakters angelegt (`phone_number` = seine Nummer). */
    val createdHere: Boolean,
    /** Steht in `phone_logged_in_accounts` für diese Nummer. */
    val loggedInHere: Boolean,
    /** Das gerade aktive Konto der App auf diesem Handy. */
    val activeHere: Boolean,
    /** Followerzahl, sofern die App eine führt. */
    val followers: Int?,
)

/** Tinder-Profil (`phone_tinder_accounts`, eins je Nummer). `dob` zieht beim Geburtstag-Ändern mit. */
data class PhoneTinderProfile(
    val name: String,
    val bio: String?,
    val dob: LocalDate?,
    val isMale: Boolean,
    val active: Boolean,
)

/** Krypto-Bestand aus `phone_crypto` (`id` = Charakter-Identifier, nicht die Nummer). */
data class PhoneCryptoHolding(val coin: String, val amount: Double, val invested: Int)

/** Buchung aus `phone_wallet_transactions` — nur ein Verlauf, der Kontostand liegt bei ESX. */
data class PhoneWalletTransaction(val id: Int, val amount: Int, val company: String, val timestamp: LocalDateTime?)

/** Foto/Video aus `phone_photos`. */
data class PhonePhoto(val id: Int, val link: String, val isVideo: Boolean, val favourite: Boolean, val timestamp: LocalDateTime?) {
    /** Nur `https`-Links werden als Bild/Video eingebettet, alles andere nur als Text gezeigt. */
    val embeddable: Boolean get() = link.startsWith("https://")
}

/** Ergebnis einer Änderung — die Meldung nennt bei Erfolg den Backup-Dateinamen; übersetzt im Controller. */
data class PhoneAppResult(val success: Boolean, val message: de.topicelite.admin_panel.i18n.UiMessage)
