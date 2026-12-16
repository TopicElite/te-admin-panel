package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChat
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChatMember
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneChatMessage
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneContact
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneCryptoHolding
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneOwner
import de.topicelite.admin_panel.models.fiveMDatabase.PhonePhoto
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneSocialAccount
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneSocialApp
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneTinderProfile
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneWalletTransaction
import java.sql.ResultSet

/**
 * Liest die LB-Phone-Apps eines Charakters — jederzeit, auch online. Baut [FiveMPhoneAppsService]
 * selbst; geschrieben wird nur dort.
 */
internal class PhoneAppReads(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val characters: GameCharacterRepository,
) {
    private val objectMapper = jacksonObjectMapper()

    /** Charakter + Handy; `null`, wenn es den Charakter nicht gibt. */
    fun owner(id: CharacterId): PhoneOwner? {
        val identifier = id.value
        val character = characters.find(id) ?: return null
        val name = "${character.firstName} ${character.lastName}".trim()
        // Genau ein Handy je Charakter (telefonnummern.md) — bei mehreren lieber keins zeigen als das falsche.
        val numbers = fiveMMySQLService.onQueryPrepared(
            "SELECT phone_number FROM phone_phones WHERE owner_id = ?", identifier,
        ) { rs -> buildList { while (rs.next()) rs.getString(1)?.let { add(it) } } } ?: emptyList()
        return PhoneOwner(
            licenseHash = character.licenseHash,
            identifier = identifier,
            fullName = name,
            phoneNumber = numbers.singleOrNull(),
            online = fiveMCharacterService.isCharOnline(id),
            charNum = character.slot,
        )
    }

    /**
     * Character name per phone number: the owner from `phone_phones.owner_id`, the name through the schema mapping
     * (`character`), so it works for every framework, not only for ESX `users`.
     */
    private fun ownerNames(numbers: Collection<String>): Map<String, String> {
        if (numbers.isEmpty()) return emptyMap()
        val list = numbers.distinct()
        val placeholders = list.joinToString(",") { "?" }
        val owners = fiveMMySQLService.onQueryPrepared(
            "SELECT phone_number, owner_id FROM phone_phones WHERE phone_number IN ($placeholders)",
            *list.toTypedArray(),
        ) { rs ->
            val found = HashMap<String, String>()
            while (rs.next()) {
                val number = rs.getString(1)
                val owner = rs.getString(2)
                if (number != null && owner != null) found[number] = owner
            }
            found
        } ?: return emptyMap()
        if (owners.isEmpty()) return emptyMap()
        val names = characters.findAll(owners.values.distinct().map(::CharacterId)).orEmpty()
            .associate { it.id.value to "${it.firstName} ${it.lastName}".trim() }
        return owners.mapNotNull { (number, owner) -> names[owner]?.let { number to it } }.toMap()
    }

    /** Kontaktname je Nummer im Adressbuch des Charakters. */
    private fun contactNames(phone: String): Map<String, String> =
        fiveMMySQLService.onQueryPrepared(
            "SELECT contact_phone_number, firstname, lastname FROM phone_phone_contacts WHERE phone_number = ?", phone,
        ) { rs ->
            buildMap {
                while (rs.next()) {
                    val n = "${rs.getString(2).orEmpty()} ${rs.getString(3).orEmpty()}".trim()
                    if (n.isNotBlank()) put(rs.getString(1), n)
                }
            }
        } ?: emptyMap()

    fun contacts(phone: String): List<PhoneContact> {
        val rows = fiveMMySQLService.onQueryPrepared(
            """
            SELECT contact_phone_number, firstname, lastname, email, address, favourite
            FROM phone_phone_contacts WHERE phone_number = ?
            ORDER BY favourite DESC, firstname, lastname
            """.trimIndent(), phone,
        ) { rs ->
            buildList<PhoneContact> {
                while (rs.next()) add(
                    PhoneContact(
                        number = rs.getString("contact_phone_number"),
                        firstName = rs.getString("firstname").orEmpty(),
                        lastName = rs.getString("lastname").orEmpty(),
                        email = rs.getString("email"),
                        address = rs.getString("address"),
                        favourite = rs.getBoolean("favourite"),
                        ownerName = null,
                    )
                )
            }
        } ?: return emptyList()
        val owners = ownerNames(rows.map { it.number })
        return rows.map { it.copy(ownerName = owners[it.number]) }
    }

    fun chats(phone: String): List<PhoneChat> {
        data class Raw(val chat: PhoneChat, val otherNumbers: List<String>)
        val raw = fiveMMySQLService.onQueryPrepared(
            """
            SELECT c.id, c.is_group, c.name, c.last_message, c.last_message_timestamp, m.deleted, m.unread,
                   (SELECT COUNT(*) FROM phone_message_messages mm WHERE mm.channel_id = c.id) AS cnt,
                   (SELECT GROUP_CONCAT(o.phone_number) FROM phone_message_members o
                     WHERE o.channel_id = c.id AND o.phone_number <> m.phone_number) AS others
            FROM phone_message_members m
            JOIN phone_message_channels c ON c.id = m.channel_id
            WHERE m.phone_number = ?
            ORDER BY c.last_message_timestamp DESC
            LIMIT ${FiveMPhoneAppsService.CHAT_LIMIT}
            """.trimIndent(), phone,
        ) { rs ->
            buildList<Raw> {
                while (rs.next()) {
                    val others = rs.getString("others")?.split(",")?.filter { it.isNotBlank() } ?: emptyList<String>()
                    add(Raw(
                        PhoneChat(
                            id = rs.getInt("id"),
                            isGroup = rs.getBoolean("is_group"),
                            name = rs.getString("name"),
                            lastMessage = rs.getString("last_message").orEmpty(),
                            lastTimestamp = fiveMMySQLService.utc(rs.getTimestamp("last_message_timestamp")?.toLocalDateTime()),
                            hiddenByOwner = rs.getBoolean("deleted"),
                            unread = rs.getInt("unread"),
                            messageCount = rs.getInt("cnt"),
                            others = emptyList(),
                        ),
                        others,
                    ))
                }
            }
        } ?: return emptyList()
        val contacts = contactNames(phone)
        val owners = ownerNames(raw.flatMap { it.otherNumbers })
        return raw.map { r ->
            r.chat.copy(others = r.otherNumbers.map { PhoneChatMember(it, contacts[it], owners[it]) })
        }
    }

    /** Ein Chat des Charakters — `null`, wenn er dort nicht Mitglied ist. */
    fun chat(phone: String, channelId: Int): PhoneChat? = chats(phone).firstOrNull { it.id == channelId }
        ?: if (isChatMember(phone, channelId)) {
            // Älter als die CHAT_LIMIT neuesten: einzeln nachladen statt „nicht gefunden".
            PhoneChat(channelId, false, null, "", null, false, 0, 0, emptyList())
        } else null

    fun isChatMember(phone: String, channelId: Int): Boolean =
        fiveMMySQLService.onQueryPrepared(
            "SELECT 1 FROM phone_message_members WHERE channel_id = ? AND phone_number = ?", channelId, phone,
        ) { rs -> rs.next() } ?: false

    /** Die neuesten [FiveMPhoneAppsService.MESSAGE_LIMIT] Nachrichten eines Chats, älteste zuerst. */
    fun messages(phone: String, channelId: Int): List<PhoneChatMessage> {
        if (!isChatMember(phone, channelId)) return emptyList()
        val contacts = contactNames(phone)
        val rows = fiveMMySQLService.onQueryPrepared(
            """
            SELECT id, sender, content, attachments, timestamp FROM phone_message_messages
            WHERE channel_id = ? ORDER BY id DESC LIMIT ${FiveMPhoneAppsService.MESSAGE_LIMIT}
            """.trimIndent(), channelId,
        ) { rs ->
            buildList<PhoneChatMessage> {
                while (rs.next()) add(
                    PhoneChatMessage(
                        id = rs.getInt("id"),
                        sender = rs.getString("sender").orEmpty(),
                        senderLabel = "",
                        content = rs.getString("content"),
                        attachments = parseLinks(rs.getString("attachments")),
                        timestamp = fiveMMySQLService.utc(rs.getTimestamp("timestamp")?.toLocalDateTime()),
                        own = rs.getString("sender") == phone,
                    )
                )
            }
        } ?: return emptyList()
        val owners = ownerNames(rows.map { it.sender })
        return rows.map { m ->
            m.copy(senderLabel = if (m.own) "Charakter" else contacts[m.sender] ?: owners[m.sender] ?: m.sender)
        }.reversed()
    }

    /** `attachments` ist ein JSON-Array von Links; Unlesbares wird nicht angezeigt statt die Seite zu sprengen. */
    private fun parseLinks(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            objectMapper.readTree(json).mapNotNull { n -> n.takeIf { it.isTextual }?.asText() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun socialAccounts(phone: String): List<PhoneSocialAccount> {
        data class Login(val username: String, val active: Boolean)
        val logins: Map<PhoneSocialApp, List<Login>> = fiveMMySQLService.onQueryPrepared(
            "SELECT app, username, active FROM phone_logged_in_accounts WHERE phone_number = ?", phone,
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val app = PhoneSocialApp.of(rs.getString("app")) ?: continue
                    add(app to Login(rs.getString("username"), rs.getBoolean("active")))
                }
            }.groupBy({ it.first }, { it.second })
        } ?: emptyMap()

        return PhoneSocialApp.entries.flatMap { app ->
            val appLogins = logins[app].orEmpty()
            val loggedIn = appLogins.map { it.username }
            val where = buildList {
                if (app.hasPhoneNumber) add("phone_number = ?")
                if (loggedIn.isNotEmpty()) add("${app.keyColumn} IN (${loggedIn.joinToString(",") { "?" }})")
            }
            if (where.isEmpty()) return@flatMap emptyList<PhoneSocialAccount>()
            val params = buildList<Any> { if (app.hasPhoneNumber) add(phone); addAll(loggedIn) }
            fiveMMySQLService.onQueryPrepared(
                "SELECT * FROM ${app.table} WHERE ${where.joinToString(" OR ")} ORDER BY ${app.keyColumn}",
                *params.toTypedArray(),
            ) { rs ->
                buildList {
                    while (rs.next()) {
                        val key = rs.getString(app.keyColumn)
                        add(PhoneSocialAccount(
                            app = app,
                            username = key,
                            displayName = app.displayColumn?.let { rs.getString(it) },
                            bio = if (app.hasBio) rs.getString("bio") else null,
                            verified = app.hasVerified && rs.getBoolean("verified"),
                            private = app.hasPrivate && rs.getBoolean("private"),
                            createdHere = app.hasPhoneNumber && rs.getString("phone_number") == phone,
                            loggedInHere = key in loggedIn,
                            activeHere = appLogins.any { it.username == key && it.active },
                            followers = if (rs.hasColumn("follower_count")) rs.getInt("follower_count") else null,
                        ))
                    }
                }
            } ?: emptyList()
        }
    }

    private fun ResultSet.hasColumn(name: String): Boolean =
        (1..metaData.columnCount).any { metaData.getColumnName(it).equals(name, ignoreCase = true) }

    fun tinder(phone: String): PhoneTinderProfile? =
        fiveMMySQLService.onQueryPrepared(
            "SELECT name, bio, dob, is_male, active FROM phone_tinder_accounts WHERE phone_number = ?", phone,
        ) { rs ->
            if (rs.next()) PhoneTinderProfile(
                name = rs.getString("name").orEmpty(),
                bio = rs.getString("bio"),
                dob = rs.getDate("dob")?.toLocalDate(),
                isMale = rs.getBoolean("is_male"),
                active = rs.getBoolean("active"),
            ) else null
        }

    fun crypto(identifier: String): List<PhoneCryptoHolding> =
        fiveMMySQLService.onQueryPrepared(
            "SELECT coin, amount, invested FROM phone_crypto WHERE id = ? ORDER BY coin", identifier,
        ) { rs ->
            buildList { while (rs.next()) add(PhoneCryptoHolding(rs.getString("coin"), rs.getDouble("amount"), rs.getInt("invested"))) }
        } ?: emptyList()

    fun wallet(phone: String): List<PhoneWalletTransaction> =
        fiveMMySQLService.onQueryPrepared(
            "SELECT id, amount, company, timestamp FROM phone_wallet_transactions WHERE phone_number = ? ORDER BY id DESC LIMIT ${FiveMPhoneAppsService.WALLET_LIMIT}",
            phone,
        ) { rs ->
            buildList {
                while (rs.next()) add(PhoneWalletTransaction(
                    rs.getInt("id"), rs.getInt("amount"), rs.getString("company").orEmpty(),
                    fiveMMySQLService.utc(rs.getTimestamp("timestamp")?.toLocalDateTime()),
                ))
            }
        } ?: emptyList()

    fun photoCount(phone: String): Int =
        fiveMMySQLService.onQueryPrepared("SELECT COUNT(*) FROM phone_photos WHERE phone_number = ?", phone) { rs ->
            if (rs.next()) rs.getInt(1) else 0
        } ?: 0

    fun photos(phone: String, page: Int): List<PhonePhoto> =
        fiveMMySQLService.onQueryPrepared(
            "SELECT id, link, is_video, is_favourite, timestamp FROM phone_photos WHERE phone_number = ? ORDER BY id DESC LIMIT ? OFFSET ?",
            phone, FiveMPhoneAppsService.PHOTO_PAGE_SIZE, page.coerceAtLeast(0) * FiveMPhoneAppsService.PHOTO_PAGE_SIZE,
        ) { rs ->
            buildList {
                while (rs.next()) add(PhonePhoto(
                    rs.getInt("id"), rs.getString("link").orEmpty(), rs.getBoolean("is_video"),
                    rs.getBoolean("is_favourite"), fiveMMySQLService.utc(rs.getTimestamp("timestamp")?.toLocalDateTime()),
                ))
            }
        } ?: emptyList()
}
