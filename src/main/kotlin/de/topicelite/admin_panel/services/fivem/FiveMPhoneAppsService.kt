package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneAppResult
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChat
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChatMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneContact
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneCryptoHolding
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneOwner
import de.topicelite.admin_panel.models.fiveMDatabase.PhonePhoto
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneSocialAccount
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneSocialApp
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneTinderProfile
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneWalletTransaction
import de.topicelite.admin_panel.models.fiveMDatabase.characterId
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Service
import java.io.IOException
import java.sql.Connection
import java.time.LocalDate

/**
 * View and change the LB-Phone app data of a character: contacts, messages, social accounts
 * (+ Tinder), crypto, wallet transactions, photos.
 *
 * ## Why writes happen only offline
 * LB-Phone is escrow-encrypted: what it keeps in memory for a loaded phone cannot be read, and there
 * is no export to change contacts, chats or accounts. So, as with the number change, **writes happen
 * only while the character is offline** ([FiveMCharacterService.isCharOnline]). Reads work any time.
 *
 * ## Flow of every change ([write])
 * 1. Character offline? Does the record belong to this phone? (checked by the caller)
 * 2. **SQL backup** of the affected rows (strict: if it fails, nothing is changed)
 * 3. Transaction; every statement checks the expected row count ⇒ otherwise rollback
 * 4. Note in the user record ([CharacterChangeNoteService])
 *
 * ⚠️ `foreign_key_checks` stays on: message reactions and album entries hang on their message or
 * photo via `ON DELETE CASCADE` and are deleted by the database too, hence they are in the backup scope.
 */
@Service
class FiveMPhoneAppsService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val characters: GameCharacterRepository,
    private val characterIds: CharacterIds,
) {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val reads = PhoneAppReads(fiveMMySQLService, fiveMCharacterService, characters)

    /** LB-Phone stores `$2a$11$…` (bcrypt, cost 11); the same format is needed or the login fails. */
    private val passwordEncoder = BCryptPasswordEncoder(BCRYPT_COST)

    companion object {
        const val CHAT_LIMIT = 200
        const val MESSAGE_LIMIT = 300
        const val WALLET_LIMIT = 200
        const val PHOTO_PAGE_SIZE = 48
        const val PASSWORD_MIN = 4
        const val PASSWORD_MAX = 72
        private const val BCRYPT_COST = 11
        private val DIGITS = Regex("^[0-9]{1,15}$")
    }

    /** Carries the message out of [inTransaction], which swallows every exception. */
    private class WriteRejected(message: String) : RuntimeException(message)

    /** `null` when the character does not exist. */
    fun owner(id: CharacterId): PhoneOwner? = reads.owner(id)

    fun contacts(phone: String): List<PhoneContact> = reads.contacts(phone)

    fun chats(phone: String): List<PhoneChat> = reads.chats(phone)

    /** `null` when the character is not a member of the chat. */
    fun chat(phone: String, channelId: Int): PhoneChat? = reads.chat(phone, channelId)

    /** The newest [MESSAGE_LIMIT] messages of a chat, oldest first. */
    fun messages(phone: String, channelId: Int): List<PhoneChatMessage> = reads.messages(phone, channelId)

    fun socialAccounts(phone: String): List<PhoneSocialAccount> = reads.socialAccounts(phone)

    fun tinder(phone: String): PhoneTinderProfile? = reads.tinder(phone)

    fun crypto(identifier: String): List<PhoneCryptoHolding> = reads.crypto(identifier)

    fun wallet(phone: String): List<PhoneWalletTransaction> = reads.wallet(phone)

    fun photoCount(phone: String): Int = reads.photoCount(phone)

    fun photos(phone: String, page: Int): List<PhonePhoto> = reads.photos(phone, page)

    /**
     * Backup → transaction → note. [block] throws [WriteRejected] when a statement does not hit exactly
     * the expected rows; then it rolls back and the message reaches the admin.
     */
    private fun write(
        owner: PhoneOwner,
        fromUser: User,
        action: String,
        summary: String,
        done: UiMessage,
        backup: List<SqlScope>,
        block: (Connection) -> Unit,
    ): PhoneAppResult {
        if (fiveMCharacterService.isCharOnline(owner.characterId)) {
            return PhoneAppResult(false, UiMessage("fivem.phone.online"))
        }
        val file = try {
            sqlBackupService.write(
                backup,
                "phone_${sqlBackupService.sanitizeFileName(owner.identifier)}_$action",
                listOf("Handy-App: $summary", "Charakter: ${owner.fullName} (${owner.identifier}), Nummer ${owner.phoneNumber ?: "—"}"),
                strict = true,
            )
        } catch (e: IOException) {
            logger.error("[PHONE-APPS] Backup failed ({}): {}", characterIds.masked(owner.identifier), e.message)
            return PhoneAppResult(false, UiMessage("fivem.phone.backup-failed"))
        }
        var reason: String? = null
        val ok = fiveMMySQLService.inTransaction { conn ->
            try {
                block(conn)
            } catch (e: WriteRejected) {
                reason = e.message
                throw e
            }
            true
        }
        if (ok != true) {
            return PhoneAppResult(false, UiMessage("fivem.phone.write-failed", reason?.let { UiMessage("fivem.common.text", it) } ?: UiMessage("fivem.phone.db-error"), file.fileName.toString()))
        }
        characterChangeNoteService.note(owner.licenseHash, owner.characterId, owner.fullName, fromUser, "Handy: $summary")
        // The summary carries numbers, names and accounts, the backup file the key: both are in the note only.
        logger.info("[PHONE-APPS] {} — {} by {}", characterIds.masked(owner.identifier), action, fromUser.username)
        return PhoneAppResult(true, UiMessage("fivem.phone.done", done, file.fileName.toString()))
    }

    private fun expect(n: Int, expected: Int, what: String) {
        if (n != expected) throw WriteRejected("$what: $n statt $expected Zeile(n) getroffen")
    }

    private fun clip(value: String?, max: Int): String? = value?.trim()?.takeIf { it.isNotEmpty() }?.take(max)

    /**
     * Creates a contact ([originalNumber] blank) or changes it. The contact number is part of the primary
     * key, so a changed number must not hit an existing entry.
     */
    fun saveContact(
        owner: PhoneOwner, fromUser: User, originalNumber: String?, number: String,
        firstName: String, lastName: String, email: String?, address: String?, favourite: Boolean,
    ): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        val num = number.trim()
        if (!DIGITS.matches(num)) return PhoneAppResult(false, UiMessage("fivem.phone.contact.number-invalid"))
        val first = clip(firstName, 50).orEmpty()
        val last = clip(lastName, 50).orEmpty()
        if (first.isEmpty() && last.isEmpty()) return PhoneAppResult(false, UiMessage("fivem.phone.contact.name-missing"))
        val orig = originalNumber?.trim()?.takeIf { it.isNotEmpty() }
        val existing = contacts(phone).map { it.number }.toSet()
        if (orig != null && orig !in existing) return PhoneAppResult(false, UiMessage("fivem.phone.contact.gone", orig))
        if (num != orig && num in existing) return PhoneAppResult(false, UiMessage("fivem.phone.contact.exists", num))

        val name = "$first $last".trim()
        val summary = if (orig == null) "Kontakt angelegt: $name ($num)" else "Kontakt geändert: ${if (orig != num) "$orig → " else ""}$num ($name)"
        val scope = SqlScope("phone_phone_contacts", "phone_number = ? AND contact_phone_number = ?", listOf(phone, orig ?: num))
        val done = if (orig == null) UiMessage("fivem.phone.contact.created", name, num)
            else if (orig != num) UiMessage("fivem.phone.contact.changed.number", orig, num, name)
            else UiMessage("fivem.phone.contact.changed", num, name)
        return write(owner, fromUser, "contact", summary, done, listOf(scope)) { conn ->
            if (orig == null) {
                expect(fiveMMySQLService.updateOn(conn,
                    "INSERT INTO phone_phone_contacts (contact_phone_number, firstname, lastname, email, address, favourite, phone_number) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    num, first, last, clip(email, 50), clip(address, 50), favourite, phone), 1, "Anlegen")
            } else {
                expect(fiveMMySQLService.updateOn(conn,
                    "UPDATE phone_phone_contacts SET contact_phone_number = ?, firstname = ?, lastname = ?, email = ?, address = ?, favourite = ? WHERE phone_number = ? AND contact_phone_number = ?",
                    num, first, last, clip(email, 50), clip(address, 50), favourite, phone, orig), 1, "Ändern")
            }
        }
    }

    fun deleteContact(owner: PhoneOwner, fromUser: User, number: String): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        val scope = SqlScope("phone_phone_contacts", "phone_number = ? AND contact_phone_number = ?", listOf(phone, number))
        return write(owner, fromUser, "contact", "Kontakt gelöscht: $number", UiMessage("fivem.phone.contact.deleted", number), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_phone_contacts WHERE phone_number = ? AND contact_phone_number = ?", phone, number), 1, "Löschen")
        }
    }

    /**
     * Aligns the chat's `last_message` with its newest message. `last_message_timestamp` has
     * `ON UPDATE current_timestamp()`; without the self-assignment the chat would jump to the top of
     * every list.
     */
    private fun refreshLastMessage(conn: Connection, channelId: Int) {
        fiveMMySQLService.updateOn(conn,
            """
            UPDATE phone_message_channels SET
              last_message = COALESCE((SELECT LEFT(COALESCE(content, ''), 50) FROM phone_message_messages
                                       WHERE channel_id = ? ORDER BY id DESC LIMIT 1), ''),
              last_message_timestamp = last_message_timestamp
            WHERE id = ?
            """.trimIndent(), channelId, channelId)
    }

    private fun messageInChat(phone: String, channelId: Int, messageId: Int): Boolean =
        reads.isChatMember(phone, channelId) && (fiveMMySQLService.onQueryPrepared(
            "SELECT 1 FROM phone_message_messages WHERE id = ? AND channel_id = ?", messageId, channelId,
        ) { rs -> rs.next() } ?: false)

    fun editMessage(owner: PhoneOwner, fromUser: User, channelId: Int, messageId: Int, content: String): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        if (!messageInChat(phone, channelId, messageId)) return PhoneAppResult(false, UiMessage("fivem.phone.message.foreign"))
        val text = content.trim().take(1000)
        if (text.isEmpty()) return PhoneAppResult(false, UiMessage("fivem.phone.message.empty"))
        val scopes = listOf(
            SqlScope("phone_message_messages", "id = ?", listOf(messageId)),
            SqlScope("phone_message_channels", "id = ?", listOf(channelId)),
        )
        return write(owner, fromUser, "message", "Nachricht #$messageId in Chat #$channelId geändert", UiMessage("fivem.phone.message.changed", messageId.toString(), channelId.toString()), scopes) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "UPDATE phone_message_messages SET content = ? WHERE id = ? AND channel_id = ?", text, messageId, channelId), 1, "Ändern")
            refreshLastMessage(conn, channelId)
        }
    }

    fun deleteMessage(owner: PhoneOwner, fromUser: User, channelId: Int, messageId: Int): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        if (!messageInChat(phone, channelId, messageId)) return PhoneAppResult(false, UiMessage("fivem.phone.message.foreign"))
        val scopes = listOf(
            SqlScope("phone_message_messages", "id = ?", listOf(messageId)),
            // Reactions go too via ON DELETE CASCADE
            SqlScope("phone_message_reactions", "message_id = ?", listOf(messageId)),
            SqlScope("phone_message_channels", "id = ?", listOf(channelId)),
        )
        return write(owner, fromUser, "message", "Nachricht #$messageId in Chat #$channelId gelöscht", UiMessage("fivem.phone.message.deleted", messageId.toString(), channelId.toString()), scopes) { conn ->
            // Replies reference only via reply_to (no FK): they stay but point nowhere.
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_message_messages WHERE id = ? AND channel_id = ?", messageId, channelId), 1, "Löschen")
            refreshLastMessage(conn, channelId)
        }
    }

    private fun ownAccount(phone: String, app: PhoneSocialApp, username: String): PhoneSocialAccount? =
        socialAccounts(phone).firstOrNull { it.app == app && it.username == username }

    fun saveAccount(
        owner: PhoneOwner, fromUser: User, app: PhoneSocialApp, username: String,
        displayName: String?, bio: String?, verified: Boolean, private: Boolean,
    ): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        ownAccount(phone, app, username) ?: return PhoneAppResult(false, UiMessage("fivem.phone.account.foreign", app.label, username))
        val sets = mutableListOf<String>()
        val params = mutableListOf<Any?>()
        app.displayColumn?.let {
            val name = clip(displayName, 30) ?: return PhoneAppResult(false, UiMessage("fivem.phone.account.display-empty"))
            sets += "$it = ?"; params += name
        }
        if (app.hasBio) { sets += "bio = ?"; params += clip(bio, 100) }
        if (app.hasVerified) { sets += "verified = ?"; params += verified }
        if (app.hasPrivate) { sets += "private = ?"; params += private }
        if (sets.isEmpty()) return PhoneAppResult(false, UiMessage("fivem.phone.account.no-fields", app.label))
        params += username
        val scope = SqlScope(app.table, "${app.keyColumn} = ?", listOf(username))
        return write(owner, fromUser, "account", "${app.label}-Konto $username geändert", UiMessage("fivem.phone.account.changed", app.label, username), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "UPDATE ${app.table} SET ${sets.joinToString(", ")} WHERE ${app.keyColumn} = ?", *params.toTypedArray()), 1, "Ändern")
        }
    }

    fun resetPassword(owner: PhoneOwner, fromUser: User, app: PhoneSocialApp, username: String, password: String): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        ownAccount(phone, app, username) ?: return PhoneAppResult(false, UiMessage("fivem.phone.account.foreign", app.label, username))
        if (password.length !in PASSWORD_MIN..PASSWORD_MAX) {
            return PhoneAppResult(false, UiMessage("fivem.phone.account.password-length", PASSWORD_MIN, PASSWORD_MAX))
        }
        val hash = passwordEncoder.encode(password)
        val scope = SqlScope(app.table, "${app.keyColumn} = ?", listOf(username))
        return write(owner, fromUser, "password", "${app.label}-Passwort von $username zurückgesetzt", UiMessage("fivem.phone.account.password-reset", app.label, username), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "UPDATE ${app.table} SET password = ? WHERE ${app.keyColumn} = ?", hash, username), 1, "Passwort")
        }
    }

    /** Logs the account out on this phone; the account itself remains. */
    fun logout(owner: PhoneOwner, fromUser: User, app: PhoneSocialApp, username: String): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        val scope = SqlScope("phone_logged_in_accounts", "phone_number = ? AND app = ? AND username = ?", listOf(phone, app.app, username))
        return write(owner, fromUser, "abmelden", "${app.label}-Konto $username auf diesem Handy abgemeldet", UiMessage("fivem.phone.account.logged-out", app.label, username), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_logged_in_accounts WHERE phone_number = ? AND app = ? AND username = ?", phone, app.app, username), 1, "Abmelden")
        }
    }

    fun saveTinder(owner: PhoneOwner, fromUser: User, name: String, bio: String?, dob: LocalDate?, active: Boolean): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        tinder(phone) ?: return PhoneAppResult(false, UiMessage("fivem.phone.tinder.none"))
        val n = clip(name, 50) ?: return PhoneAppResult(false, UiMessage("fivem.phone.tinder.name-empty"))
        val birth = dob ?: return PhoneAppResult(false, UiMessage("fivem.phone.tinder.dob-missing"))
        val scope = SqlScope("phone_tinder_accounts", "phone_number = ?", listOf(phone))
        return write(owner, fromUser, "tinder", "Tinder-Profil geändert ($n, $birth)", UiMessage("fivem.phone.tinder.changed", n), listOf(scope)) { conn ->
            // last_seen has ON UPDATE current_timestamp(): self-assign, otherwise the profile looks freshly active.
            expect(fiveMMySQLService.updateOn(conn,
                "UPDATE phone_tinder_accounts SET name = ?, bio = ?, dob = ?, active = ?, last_seen = last_seen WHERE phone_number = ?",
                n, clip(bio, 500), java.sql.Date.valueOf(birth), active, phone), 1, "Ändern")
        }
    }

    fun saveCrypto(owner: PhoneOwner, fromUser: User, coin: String, amount: Double, invested: Int): PhoneAppResult {
        if (crypto(owner.identifier).none { it.coin == coin }) return PhoneAppResult(false, UiMessage("fivem.phone.crypto.none", coin))
        if (amount.isNaN() || amount < 0 || invested < 0) return PhoneAppResult(false, UiMessage("fivem.phone.crypto.negative"))
        val scope = SqlScope("phone_crypto", "id = ? AND coin = ?", listOf(owner.identifier, coin))
        return write(owner, fromUser, "crypto", "Krypto $coin geändert: Menge $amount, Einsatz $invested", UiMessage("fivem.phone.crypto.changed", coin, amount, invested), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "UPDATE phone_crypto SET amount = ?, invested = ? WHERE id = ? AND coin = ?", amount, invested, owner.identifier, coin), 1, "Ändern")
        }
    }

    fun deleteCrypto(owner: PhoneOwner, fromUser: User, coin: String): PhoneAppResult {
        val scope = SqlScope("phone_crypto", "id = ? AND coin = ?", listOf(owner.identifier, coin))
        return write(owner, fromUser, "crypto", "Krypto-Bestand $coin gelöscht", UiMessage("fivem.phone.crypto.deleted", coin), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_crypto WHERE id = ? AND coin = ?", owner.identifier, coin), 1, "Löschen")
        }
    }

    fun deleteWalletTransaction(owner: PhoneOwner, fromUser: User, id: Int): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        val scope = SqlScope("phone_wallet_transactions", "id = ? AND phone_number = ?", listOf(id, phone))
        return write(owner, fromUser, "wallet", "Wallet-Buchung #$id gelöscht", UiMessage("fivem.phone.wallet.deleted", id.toString()), listOf(scope)) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_wallet_transactions WHERE id = ? AND phone_number = ?", id, phone), 1, "Löschen")
        }
    }

    fun deletePhoto(owner: PhoneOwner, fromUser: User, id: Int): PhoneAppResult {
        val phone = owner.phoneNumber ?: return PhoneAppResult(false, UiMessage("fivem.phone.none"))
        val scopes = listOf(
            SqlScope("phone_photos", "id = ? AND phone_number = ?", listOf(id, phone)),
            // Album entries go too via ON DELETE CASCADE
            SqlScope("phone_photo_album_photos", "photo_id = ?", listOf(id)),
        )
        return write(owner, fromUser, "photo", "Foto #$id gelöscht", UiMessage("fivem.phone.photo.deleted", id.toString()), scopes) { conn ->
            expect(fiveMMySQLService.updateOn(conn,
                "DELETE FROM phone_photos WHERE id = ? AND phone_number = ?", id, phone), 1, "Löschen")
        }
    }
}
