package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Data of a character's LB-Phone apps for `/fivem/character/{id}/phone` (`FiveMPhoneAppsService`).
 * Everything hangs off the **one** number from `phone_phones` (`owner_id` = `char{n}:{hash}`); crypto
 * is the exception and uses the character identifier.
 */

/** The character with its phone: page header and starting point of every query. */
data class PhoneOwner(
    /** `null` if no license can be found for the key (then no note in the user file). */
    val licenseHash: String?,
    val identifier: String,
    val fullName: String,
    /** `null` if the character has no registered phone. */
    val phoneNumber: String?,
    val online: Boolean,
    /** Slot of the character (`GameCharacter.slot`), otherwise `null`. */
    val charNum: Int? = null,
) {
    val characterPath: String? get() = CharacterLinks.view(identifier)
}

/** The key as its type; every [PhoneOwner] is built from one (`PhoneAppReads.owner`), so it is always valid. */
val PhoneOwner.characterId: CharacterId get() = CharacterId(identifier)

/** An entry from the character's `phone_phone_contacts` (PK: `contact_phone_number` + `phone_number`). */
data class PhoneContact(
    val number: String,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val address: String?,
    val favourite: Boolean,
    /** Character owning the number (from `phone_phones`); `null` for foreign/NPC numbers. */
    val ownerName: String?,
) {
    val displayName: String get() = "$firstName $lastName".trim().ifBlank { number }
}

/** A chat participant: number, contact name at the character and real character name. */
data class PhoneChatMember(val number: String, val contactName: String?, val ownerName: String?) {
    val label: String get() = contactName ?: ownerName ?: number
}

/** A chat from `phone_message_channels` the character is a member of. */
data class PhoneChat(
    val id: Int,
    val isGroup: Boolean,
    val name: String?,
    val lastMessage: String,
    val lastTimestamp: LocalDateTime?,
    /** The character deleted the chat in the app (`phone_message_members.deleted`). */
    val hiddenByOwner: Boolean,
    val unread: Int,
    val messageCount: Int,
    val others: List<PhoneChatMember>,
) {
    val title: String get() = name?.takeIf { it.isNotBlank() } ?: others.joinToString(", ") { it.label }.ifBlank { "Chat #$id" }
}

/** A message from `phone_message_messages`. */
data class PhoneChatMessage(
    val id: Int,
    val sender: String,
    val senderLabel: String,
    val content: String?,
    val attachments: List<String>,
    val timestamp: LocalDateTime?,
    /** Sent from the character's phone. */
    val own: Boolean,
)

/** The social apps with their own account. `app` is the value in `phone_logged_in_accounts.app`. */
enum class PhoneSocialApp(
    val app: String,
    val label: String,
    val table: String,
    /** Key column of the account. */
    val keyColumn: String,
    /** Column with the display name; `null` = the app has none. */
    val displayColumn: String?,
    val hasBio: Boolean,
    val hasVerified: Boolean,
    val hasPrivate: Boolean,
    /** Whether the table has `phone_number` (= the phone the account was created on). */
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

/** A social app account belonging to this phone (created or logged in there). */
data class PhoneSocialAccount(
    val app: PhoneSocialApp,
    val username: String,
    val displayName: String?,
    val bio: String?,
    val verified: Boolean,
    val private: Boolean,
    /** Created on the character's phone (`phone_number` = its number). */
    val createdHere: Boolean,
    /** Listed in `phone_logged_in_accounts` for this number. */
    val loggedInHere: Boolean,
    /** The app's currently active account on this phone. */
    val activeHere: Boolean,
    /** Follower count, if the app keeps one. */
    val followers: Int?,
)

/** Tinder profile (`phone_tinder_accounts`, one per number). `dob` follows a birthday change. */
data class PhoneTinderProfile(
    val name: String,
    val bio: String?,
    val dob: LocalDate?,
    val isMale: Boolean,
    val active: Boolean,
)

/** Crypto holding from `phone_crypto` (`id` = character identifier, not the number). */
data class PhoneCryptoHolding(val coin: String, val amount: Double, val invested: Int)

/** Transaction from `phone_wallet_transactions`; only a history, the balance lives in ESX. */
data class PhoneWalletTransaction(val id: Int, val amount: Int, val company: String, val timestamp: LocalDateTime?)

/** Photo/video from `phone_photos`. */
data class PhonePhoto(val id: Int, val link: String, val isVideo: Boolean, val favourite: Boolean, val timestamp: LocalDateTime?) {
    /** Only `https` links are embedded as image/video; anything else is shown as text. */
    val embeddable: Boolean get() = link.startsWith("https://")
}

/** Result of a change; on success the message names the backup file. Translated in the controller. */
data class PhoneAppResult(val success: Boolean, val message: de.topicelite.admin_panel.i18n.UiMessage)
