package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceRole
import org.springframework.stereotype.Service

/**
 * The **one** description of what hangs on a phone number (LB-Phone + LB-Picchat), shared by
 * [FiveMCharacterDeleteService] and [FiveMPhoneNumberService] so the two cannot drift apart.
 *
 * ## Two groups, two mechanisms
 *
 * **Group A: FK-cascaded.** Almost all LB-Phone tables hang on `phone_phones.phone_number` via
 * `ON UPDATE CASCADE` / `ON DELETE CASCADE`; an `UPDATE` or `DELETE` of the one `phone_phones` row
 * carries them along. This group is read from `information_schema` at runtime ([fkCascadedColumns])
 * and **not** hardcoded, so a phone update with a new table is covered automatically.
 *
 * > ⚠️ For the same reason `foreign_key_checks` must **not** be disabled during these operations:
 * > with `foreign_key_checks = 0` InnoDB runs no cascades.
 *
 * **Group B: without FK.** The code writes these columns itself ([manualColumns]). They come from
 * the schema mapping's reference list (`PHONE_NUMBER`); each rule is validated against
 * `information_schema` and skipped if its table or column is missing (safe across phone versions).
 *
 * ## What does not hang on the number
 * - `phone_mail_accounts.address`: the mail address is name-based, not derived from the number. It
 *   is found via `phone_logged_in_accounts` (app = 'Mail') and touched **only on delete**.
 * - `phone_crypto.id` and `phone_backups.id` are the **character id** (`varchar(100)`), not the
 *   number ([buildIdentifierScopes]).
 * - `users.phone_number` exists but is unused by ESX. Deliberately excluded.
 * - All `lbtablet_*` tables (wiretaps, registry): deliberately excluded, a changed number should
 *   not carry an ongoing surveillance along.
 */
@Service
class FiveMPhoneCascadeService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val schemas: GameSchemaService,
) {
    /**
     * Does the row belong to the character, or is it a record of **another** player pointing at them?
     */
    enum class Ownership {
        /** Row of the character: moves along on a number change. */
        OWN,

        /** Foreign record referencing the character: keeps the old number on a change. */
        FOREIGN_REF,
    }

    data class PhoneColumn(val table: String, val column: String, val ownership: Ownership = Ownership.OWN)

    /** All keys hanging on a phone; collect them BEFORE any change. */
    data class PhoneKeys(
        val phoneNumbers: List<String> = emptyList(),
        val instaUsernames: List<String> = emptyList(),
        val twitterUsernames: List<String> = emptyList(),
        val tiktokUsernames: List<String> = emptyList(),
        val darkchatUsernames: List<String> = emptyList(),
        val picchatUsernames: List<String> = emptyList(),
        val mailAddresses: List<String> = emptyList(),
        val serviceChannelIds: List<String> = emptyList(),
        val albumIds: List<String> = emptyList(),
        val playlistIds: List<String> = emptyList(),
        val instaStoryIds: List<String> = emptyList(),
        val tiktokChannelIds: List<String> = emptyList(),
        val picchatStoryIds: List<String> = emptyList(),
    )


    /**
     * Columns holding a phone number **without** an FK on `phone_phones.phone_number`: the `PHONE_NUMBER`
     * references of the main server's schema mapping. Role `foreign` = [Ownership.FOREIGN_REF]: record of
     * **another** player (contact/block list), keeps the old number. A number change rewrites only the
     * [Ownership.OWN] columns; a delete touches all of them.
     */
    private fun manualNumberColumns(): List<PhoneColumn> =
        phoneReferences().filter { it.role != ReferenceRole.IGNORED }.map { ref ->
            PhoneColumn(ref.table.name, ref.column.name, if (ref.role == ReferenceRole.FOREIGN) Ownership.FOREIGN_REF else Ownership.OWN)
        }

    private fun phoneReferences(): List<ReferenceEntry> = schemas.forPrimary().references(ReferenceKind.PHONE_NUMBER)


    /**
     * Table prefixes whose hits the verification scan of the number change ignores.
     *
     * ⚠️ **A deliberately skipped column must be listed here or as `ignored` in the reference list,
     * otherwise it is not a skip but a lock.** The scan covers the whole schema; whatever it finds that
     * nobody rewrites rolls the change back, permanently for that character.
     *
     * `lbtablet_*` (wiretaps, registry) must **not** follow a changed number; the prefix also covers
     * tables a future update adds. A prefix rule does not fit `table.column`, so it stays in code.
     */
    private val scanIgnoredTablePrefixes = listOf("lbtablet_")

    /**
     * `true` when a scan hit (`table.column`) may deliberately remain: prefix above or role `ignored` in
     * the reference list.
     */
    fun isScanIgnored(tableAndColumn: String): Boolean {
        val table = tableAndColumn.substringBefore('.')
        return scanIgnoredTablePrefixes.any { table.startsWith(it) } ||
            phoneReferences().any { it.role == ReferenceRole.IGNORED && it.label.equals(tableAndColumn, ignoreCase = true) }
    }

    /** Group B, limited to the actual schema. */
    fun manualColumns(schema: Map<String, Set<String>>): List<PhoneColumn> =
        manualNumberColumns().filter { hasColumns(schema, it.table, it.column) }

    /** Group B, own columns only: the rewrite list of the number change. */
    fun updatableColumns(schema: Map<String, Set<String>>): List<PhoneColumn> =
        manualColumns(schema).filter { it.ownership == Ownership.OWN }

    /**
     * Group A: all columns with an FK on `phone_phones.phone_number`, read at runtime so new phone
     * tables work without code changes. The database writes them on change and delete, but they belong
     * in the **backup** and the verification scan.
     */
    fun fkCascadedColumns(): List<PhoneColumn> {
        return fiveMMySQLService.onQuery(
            """
            SELECT k.TABLE_NAME, k.COLUMN_NAME
            FROM information_schema.REFERENTIAL_CONSTRAINTS rc
            JOIN information_schema.KEY_COLUMN_USAGE k
              ON rc.CONSTRAINT_NAME = k.CONSTRAINT_NAME
             AND rc.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA
            WHERE rc.CONSTRAINT_SCHEMA = DATABASE()
              AND k.REFERENCED_TABLE_NAME = 'phone_phones'
              AND k.REFERENCED_COLUMN_NAME = 'phone_number'
            """.trimIndent()
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val table = rs.getString(1) ?: continue
                    val column = rs.getString(2) ?: continue
                    if (fiveMMySQLService.usableNames(table, column)) add(PhoneColumn(table, column))
                }
            }
        } ?: emptyList()
    }


    fun getPhoneNumbers(charIdentifier: String, schema: Map<String, Set<String>>): List<String> =
        queryStrings(
            "SELECT phone_number FROM phone_phones WHERE owner_id = ?", listOf(charIdentifier), schema,
            "phone_phones", "phone_number"
        )

    /**
     * Everything hanging on the [phoneNumbers]: social accounts, mail addresses, secondary ids.
     * **Must run before the first write**; afterwards the links are gone.
     */
    fun collectKeys(phoneNumbers: List<String>, schema: Map<String, Set<String>>): PhoneKeys {
        if (phoneNumbers.isEmpty()) return PhoneKeys()

        val instaUsernames = collectAccountUsernames("phone_instagram_accounts", phoneNumbers, schema)
        val twitterUsernames = collectAccountUsernames("phone_twitter_accounts", phoneNumbers, schema)
        val tiktokUsernames = collectAccountUsernames("phone_tiktok_accounts", phoneNumbers, schema)
        val darkchatUsernames = collectAccountUsernames("phone_darkchat_accounts", phoneNumbers, schema)
        val picchatUsernames = collectAccountUsernames("lbpicchat_accounts", phoneNumbers, schema)

        val mailAddresses = queryStrings(
            "SELECT username FROM phone_logged_in_accounts WHERE app = 'Mail' AND phone_number IN (${placeholders(phoneNumbers)})",
            phoneNumbers, schema, "phone_logged_in_accounts", "username"
        )

        return PhoneKeys(
            phoneNumbers = phoneNumbers,
            instaUsernames = instaUsernames,
            twitterUsernames = twitterUsernames,
            tiktokUsernames = tiktokUsernames,
            darkchatUsernames = darkchatUsernames,
            picchatUsernames = picchatUsernames,
            mailAddresses = mailAddresses,
            serviceChannelIds = collectIds("phone_services_channels", "id", "phone_number", phoneNumbers, schema),
            albumIds = collectIds("phone_photo_albums", "id", "phone_number", phoneNumbers, schema),
            playlistIds = collectIds("phone_music_playlists", "id", "phone_number", phoneNumbers, schema),
            instaStoryIds = collectIds("phone_instagram_stories", "id", "username", instaUsernames, schema),
            picchatStoryIds = collectIds("lbpicchat_stories", "id", "username", picchatUsernames, schema),
            tiktokChannelIds = collectTiktokChannelIds(tiktokUsernames, schema),
        )
    }

    private fun collectTiktokChannelIds(tiktokUsernames: List<String>, schema: Map<String, Set<String>>): List<String> {
        if (tiktokUsernames.isEmpty() || !hasColumns(schema, "phone_tiktok_channels", "id", "member_1", "member_2")) {
            return emptyList()
        }
        return fiveMMySQLService.onQueryPrepared(
            "SELECT id FROM phone_tiktok_channels WHERE member_1 IN (${placeholders(tiktokUsernames)}) OR member_2 IN (${placeholders(tiktokUsernames)})",
            *(tiktokUsernames + tiktokUsernames).toTypedArray()
        ) { rs -> buildList { while (rs.next()) rs.getString(1)?.let { add(it) } } } ?: emptyList()
    }


    /**
     * All rows belonging to this phone, as delete units **and** backup scope.
     *
     * Deliberately includes the FK-cascaded tables (group A): the database deletes them itself, but the
     * backup is built from exactly this list, and without them they would be missing from the only
     * restore path.
     */
    fun buildDeleteScopes(keys: PhoneKeys, schema: Map<String, Set<String>>): List<SqlScope> {
        val scopes = LinkedHashSet<SqlScope>()
        fun addEq(table: String, column: String, values: List<String>) {
            if (values.isEmpty() || !hasColumns(schema, table, column)) return
            values.forEach { scopes.add(SqlScope(table, "`$column` = ?", listOf(it))) }
        }

        val numbers = keys.phoneNumbers
        for (col in fkCascadedColumns()) addEq(col.table, col.column, numbers)
        for (col in manualColumns(schema)) addEq(col.table, col.column, numbers)
        // phone_phones has no FK on itself, so it must be added explicitly
        addEq("phone_phones", "phone_number", numbers)
        for (key in KEY_COLUMNS) addEq(key.table, key.column, key.values(keys))
        return scopes.toList()
    }

    /**
     * Rows keyed by the **character id** instead of the number: `phone_crypto.id` and
     * `phone_backups.id` are `varchar(100)` and hold the character id.
     */
    fun buildIdentifierScopes(charIdentifier: String, schema: Map<String, Set<String>>): List<SqlScope> =
        IDENTIFIER_TABLES.filter { hasColumns(schema, it, "id") }.map { SqlScope(it, "`id` = ?", listOf(charIdentifier)) }


    /**
     * Orders delete units so child tables come BEFORE their parents when the FK rule blocks deleting
     * the parent (RESTRICT/NO ACTION). CASCADE FKs are handled by the database. Stable topological sort
     * by table rank; the fixpoint iteration is bounded by the edge count and terminates on cycles too.
     */
    fun orderByBlockingFks(scopes: List<SqlScope>): List<SqlScope> {
        val blockingFks = getBlockingForeignKeys()
        if (blockingFks.isEmpty()) return scopes

        val rank = HashMap<String, Int>()
        fun rankOf(table: String) = rank[table] ?: 0
        repeat(blockingFks.size + 1) {
            for ((child, parent) in blockingFks) {
                val want = rankOf(child) + 1
                if (rankOf(parent) < want) rank[parent] = want
            }
        }
        return scopes.sortedBy { rankOf(it.table) }
    }

    private fun getBlockingForeignKeys(): List<Pair<String, String>> {
        return fiveMMySQLService.onQuery(
            """
            SELECT k.TABLE_NAME, k.REFERENCED_TABLE_NAME
            FROM information_schema.REFERENTIAL_CONSTRAINTS rc
            JOIN information_schema.KEY_COLUMN_USAGE k
              ON rc.CONSTRAINT_NAME = k.CONSTRAINT_NAME
             AND rc.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA
            WHERE rc.CONSTRAINT_SCHEMA = DATABASE()
              AND rc.DELETE_RULE IN ('RESTRICT', 'NO ACTION')
              AND k.REFERENCED_TABLE_NAME IS NOT NULL
            """.trimIndent()
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val child = rs.getString(1) ?: continue
                    val parent = rs.getString(2) ?: continue
                    if (child != parent && fiveMMySQLService.usableNames(child, parent)) add(child to parent)
                }
            }
        } ?: emptyList()
    }


    /** All columns of the current schema (all data types): table → column set. */
    fun getAllSchemaColumns(): Map<String, Set<String>> {
        return fiveMMySQLService.onQuery(
            "SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.columns WHERE table_schema = DATABASE()"
        ) { rs ->
            val map = mutableMapOf<String, MutableSet<String>>()
            while (rs.next()) {
                val t = rs.getString(1) ?: continue
                val c = rs.getString(2) ?: continue
                if (fiveMMySQLService.usableNames(t, c)) map.getOrPut(t) { mutableSetOf() }.add(c)
            }
            map
        } ?: emptyMap()
    }

    fun hasColumns(schema: Map<String, Set<String>>, table: String, vararg columns: String): Boolean {
        val cols = schema[table] ?: return false
        return columns.all { it in cols }
    }

    fun placeholders(values: List<*>): String = values.joinToString(",") { "?" }

    /** Empty list when table/column is missing or there are no params. */
    private fun queryStrings(
        sql: String, params: List<Any>, schema: Map<String, Set<String>>, table: String, column: String,
    ): List<String> {
        if (params.isEmpty() || !hasColumns(schema, table, column)) return emptyList()
        return fiveMMySQLService.onQueryPrepared(sql, *params.toTypedArray()) { rs ->
            buildList {
                while (rs.next()) {
                    rs.getString(1)?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        } ?: emptyList()
    }

    private fun collectAccountUsernames(
        table: String, phoneNumbers: List<String>, schema: Map<String, Set<String>>,
    ): List<String> {
        if (phoneNumbers.isEmpty() || !hasColumns(schema, table, "username", "phone_number")) return emptyList()
        return queryStrings(
            "SELECT username FROM `$table` WHERE phone_number IN (${placeholders(phoneNumbers)})",
            phoneNumbers, schema, table, "username"
        )
    }

    private fun collectIds(
        table: String, idColumn: String, keyColumn: String, keys: List<String>, schema: Map<String, Set<String>>,
    ): List<String> {
        if (keys.isEmpty() || !hasColumns(schema, table, idColumn, keyColumn)) return emptyList()
        return fiveMMySQLService.onQueryPrepared(
            "SELECT `$idColumn` FROM `$table` WHERE `$keyColumn` IN (${placeholders(keys)})",
            *keys.toTypedArray()
        ) { rs -> buildList { while (rs.next()) rs.getString(1)?.let { add(it) } } } ?: emptyList()
    }

    /** A column keyed by a value found via the number (username, album id, …). */
    private class KeyColumn(val table: String, val column: String, val values: (PhoneKeys) -> List<String>)

    private companion object {
        /** Tables whose `id` is the character id, not the number. */
        val IDENTIFIER_TABLES = listOf("phone_crypto", "phone_backups", "phone_last_phone")

        /** Dependent app rows, in delete and backup order. */
        val KEY_COLUMNS = listOf(
            // Secondary ids (foreign keys found via the number)
            KeyColumn("phone_services_messages", "channel_id", PhoneKeys::serviceChannelIds),
            KeyColumn("phone_photo_album_photos", "album_id", PhoneKeys::albumIds),
            KeyColumn("phone_photo_album_members", "album_id", PhoneKeys::albumIds),
            KeyColumn("phone_music_songs", "playlist_id", PhoneKeys::playlistIds),
            KeyColumn("phone_music_saved_playlists", "playlist_id", PhoneKeys::playlistIds),
            // Instagram
            KeyColumn("phone_instagram_posts", "username", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_comments", "username", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_likes", "username", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_follows", "follower", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_follows", "followed", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_follow_requests", "requester", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_follow_requests", "requestee", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_messages", "sender", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_messages", "recipient", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_notifications", "username", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_notifications", "from", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_stories", "username", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_stories_views", "viewer", PhoneKeys::instaUsernames),
            KeyColumn("phone_instagram_stories_views", "story_id", PhoneKeys::instaStoryIds),
            KeyColumn("phone_instagram_accounts", "username", PhoneKeys::instaUsernames),
            // Twitter
            KeyColumn("phone_twitter_tweets", "username", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_likes", "username", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_retweets", "username", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_follows", "follower", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_follows", "followed", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_follow_requests", "requester", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_follow_requests", "requestee", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_messages", "sender", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_messages", "recipient", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_notifications", "username", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_notifications", "from", PhoneKeys::twitterUsernames),
            KeyColumn("phone_twitter_accounts", "username", PhoneKeys::twitterUsernames),
            // TikTok
            KeyColumn("phone_tiktok_videos", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_comments", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_comments_likes", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_likes", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_follows", "follower", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_follows", "followed", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_notifications", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_notifications", "from", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_pinned_videos", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_saves", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_views", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_unread_messages", "username", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_channels", "member_1", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_channels", "member_2", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_messages", "sender", PhoneKeys::tiktokUsernames),
            KeyColumn("phone_tiktok_messages", "channel_id", PhoneKeys::tiktokChannelIds),
            KeyColumn("phone_tiktok_accounts", "username", PhoneKeys::tiktokUsernames),
            // Darkchat
            KeyColumn("phone_darkchat_members", "username", PhoneKeys::darkchatUsernames),
            KeyColumn("phone_darkchat_messages", "sender", PhoneKeys::darkchatUsernames),
            KeyColumn("phone_darkchat_accounts", "username", PhoneKeys::darkchatUsernames),
            // Picchat (lbpicchat): children hang on the username, not the number
            KeyColumn("lbpicchat_stories_views", "viewer", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_stories_views", "poster", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_stories_views", "story_id", PhoneKeys::picchatStoryIds),
            KeyColumn("lbpicchat_stories", "username", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_posts", "sender", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_posts", "recipient", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_friends", "username", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_friends", "friend", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_logged_in", "username", PhoneKeys::picchatUsernames),
            KeyColumn("lbpicchat_accounts", "username", PhoneKeys::picchatUsernames),
            // Mail
            KeyColumn("phone_mail_deleted", "address", PhoneKeys::mailAddresses),
            KeyColumn("phone_mail_messages", "recipient", PhoneKeys::mailAddresses),
            KeyColumn("phone_mail_messages", "sender", PhoneKeys::mailAddresses),
            KeyColumn("phone_mail_accounts", "address", PhoneKeys::mailAddresses),
        )
    }
}
