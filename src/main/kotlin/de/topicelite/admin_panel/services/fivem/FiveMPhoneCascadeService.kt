package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceRole
import org.springframework.stereotype.Service

/**
 * Die **eine** Beschreibung dessen, was an einer Telefonnummer hängt (LB-Phone + LB-Picchat).
 * Genutzt von [FiveMCharacterDeleteService] (Charakter löschen) und [FiveMPhoneNumberService]
 * (Nummer ändern / Handy entfernen) — eine zweite Kopie wäre genau die Drift, die eine falsche
 * Doku so gefährlich macht.
 *
 * ## Zwei Gruppen, zwei Mechanismen
 *
 * **Gruppe A — FK-kaskadiert.** Fast alle LB-Phone-Tabellen hängen per
 * `ON UPDATE CASCADE` / `ON DELETE CASCADE` an `phone_phones.phone_number`. Ein `UPDATE` bzw.
 * `DELETE` auf der einen `phone_phones`-Zeile zieht sie **von selbst** nach. Diese Gruppe wird
 * deshalb zur Laufzeit aus `information_schema` gelesen ([fkCascadedColumns]) und **nicht**
 * hartkodiert: ein LB-Phone-Update mit neuer Tabelle ist damit automatisch abgedeckt.
 *
 * > ⚠️ Aus demselben Grund darf bei diesen Operationen `foreign_key_checks` **nicht** abgeschaltet
 * > werden — bei `foreign_key_checks = 0` führt InnoDB keine Kaskaden aus.
 *
 * **Gruppe B — ohne FK.** Diese Spalten muss der Code selbst schreiben ([manualColumns]).
 * Sie kommen aus der Verweis-Liste der Schema-Zuordnung (`PHONE_NUMBER`), jede Regel wird gegen
 * `information_schema` validiert; fehlt die Tabelle oder Spalte, wird sie übersprungen
 * (LB-Phone-versionssicher).
 *
 * ## Was nicht an der Nummer hängt
 * - `phone_mail_accounts.address` — die Mail-Adresse ist namensbasiert (`vorname.nachname@…`),
 *   nicht aus der Nummer abgeleitet. Sie wird über `phone_logged_in_accounts` (app = 'Mail')
 *   ermittelt und **nur beim Löschen** angefasst.
 * - `phone_crypto.id` und `phone_backups.id` sind die **Charakter-Kennung** (`varchar(100)`), nicht
 *   die Telefonnummer ([buildIdentifierScopes]).
 * - `users.phone_number` existiert, ist aber unbenutzt (auf Dev in allen Zeilen leer); ESX pflegt
 *   sie in diesem Setup nicht. Bewusst ausgenommen.
 * - Sämtliche `lbtablet_*` (Abhörmaßnahmen, Meldeamt) — bewusst ausgenommen: eine gewechselte
 *   Nummer soll eine laufende Überwachung nicht mitnehmen.
 */
@Service
class FiveMPhoneCascadeService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val schemas: GameSchemaService,
) {
    /**
     * Gehört die Zeile dem Charakter selbst, oder ist sie der Datensatz eines **anderen** Spielers,
     * der auf ihn zeigt?
     */
    enum class Ownership {
        /** Zeile des Charakters — wandert beim Nummernwechsel mit. */
        OWN,

        /** Fremder Datensatz mit Verweis auf den Charakter — behält beim Wechsel die alte Nummer. */
        FOREIGN_REF,
    }

    data class PhoneColumn(val table: String, val column: String, val ownership: Ownership = Ownership.OWN)

    /** Alle Schlüssel, die an einem Handy hängen — VOR jeder Änderung einzusammeln. */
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
     * Spalten mit einer Telefonnummer, die **keinen** FK auf `phone_phones.phone_number` haben: die
     * `PHONE_NUMBER`-Verweise der Schema-Zuordnung des Hauptservers (Profile `lb-phone`, `lbpicchat`,
     * `blueprint`, `ina_bl_carplay` …, eigene Einträge auf der Datenbank-Seite). Rolle `foreign` =
     * [Ownership.FOREIGN_REF]: Datensatz eines **anderen** Spielers (Kontakt-/Blockierliste, CarPlay-Gegenseite),
     * behält beim Wechsel die alte Nummer. Beim Nummernwechsel werden nur die [Ownership.OWN]-Spalten
     * umgeschrieben; beim Löschen werden alle angefasst.
     */
    private fun manualNumberColumns(): List<PhoneColumn> =
        phoneReferences().filter { it.role != ReferenceRole.IGNORED }.map { ref ->
            PhoneColumn(ref.table.name, ref.column.name, if (ref.role == ReferenceRole.FOREIGN) Ownership.FOREIGN_REF else Ownership.OWN)
        }

    private fun phoneReferences(): List<ReferenceEntry> = schemas.forPrimary().references(ReferenceKind.PHONE_NUMBER)


    /**
     * Tabellen-Präfixe, deren Treffer der Verifikations-Scan des Nummernwechsels ignoriert.
     *
     * ⚠️ **Eine bewusst ausgelassene Spalte muss hier oder als `ignored` in der Verweis-Liste stehen, sonst
     * ist sie keine Auslassung, sondern eine Sperre.** Der Scan geht über das ganze Schema; was er findet und
     * was niemand umschreibt, rollt den Wechsel zurück — für diesen Charakter dauerhaft und ohne Ausweg.
     *
     * `lbtablet_*` (Abhörmaßnahmen, Meldeamt) soll eine gewechselte Nummer fachlich **nicht**
     * mitnehmen — das Präfix deckt auch die Tabellen ab, die ein LB-Update erst noch mitbringt. Eine
     * Präfix-Regel passt nicht in `tabelle.spalte`, deshalb bleibt sie hier im Code.
     */
    private val scanIgnoredTablePrefixes = listOf("lbtablet_")

    /**
     * `true`, wenn ein Scan-Treffer (`tabelle.spalte`) bewusst stehenbleiben darf: Präfix oben oder Rolle
     * `ignored` in der Verweis-Liste (`users.phone_number` im Profil `esx`, NPC-Nummern im Profil
     * `plt_drugselling`, Sicherungskopien als eigene Anpassung).
     */
    fun isScanIgnored(tableAndColumn: String): Boolean {
        val table = tableAndColumn.substringBefore('.')
        return scanIgnoredTablePrefixes.any { table.startsWith(it) } ||
            phoneReferences().any { it.role == ReferenceRole.IGNORED && it.label.equals(tableAndColumn, ignoreCase = true) }
    }

    /** Gruppe B, auf das tatsächliche Schema eingeschränkt. */
    fun manualColumns(schema: Map<String, Set<String>>): List<PhoneColumn> =
        manualNumberColumns().filter { hasColumns(schema, it.table, it.column) }

    /** Gruppe B, nur die eigenen Spalten — die Umschreib-Liste des Nummernwechsels. */
    fun updatableColumns(schema: Map<String, Set<String>>): List<PhoneColumn> =
        manualColumns(schema).filter { it.ownership == Ownership.OWN }

    /**
     * Gruppe A: alle Spalten mit einem FK auf `phone_phones.phone_number`. Zur Laufzeit gelesen,
     * damit neue LB-Phone-Tabellen ohne Code-Änderung mitlaufen. Sie werden weder beim Wechsel
     * noch beim Löschen selbst geschrieben — die DB erledigt das — aber sie gehören ins **Backup**
     * und in den Verifikations-Scan.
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


    /** Die Telefonnummern eines Charakters (`phone_phones.owner_id`). */
    fun getPhoneNumbers(charIdentifier: String, schema: Map<String, Set<String>>): List<String> =
        queryStrings(
            "SELECT phone_number FROM phone_phones WHERE owner_id = ?", listOf(charIdentifier), schema,
            "phone_phones", "phone_number"
        )

    /**
     * Alles, was an den [phoneNumbers] hängt: Social-Accounts, Mail-Adressen, Sekundär-IDs.
     * **Muss vor dem ersten Schreibzugriff laufen** — danach sind die Verknüpfungen weg.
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
     * Alle Zeilen, die zu diesem Handy gehören — als Lösch-Einheiten **und** als Backup-Umfang.
     *
     * Enthält bewusst auch die FK-kaskadierten Tabellen (Gruppe A): beim Löschen räumt die DB sie
     * zwar selbst ab, aber das Backup wird aus genau dieser Liste erzeugt. Stünden sie nicht drin,
     * fehlten sie in der einzigen Wiederherstellungsmöglichkeit.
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
        // phone_phones selbst hat keinen FK auf sich — muss explizit rein
        addEq("phone_phones", "phone_number", numbers)
        for (key in KEY_COLUMNS) addEq(key.table, key.column, key.values(keys))
        return scopes.toList()
    }

    /**
     * Zeilen, die am **Charakter-Identifier** hängen statt an der Nummer: `phone_crypto.id` und
     * `phone_backups.id` sind `varchar(100)` und tragen die Charakter-Kennung.
     */
    fun buildIdentifierScopes(charIdentifier: String, schema: Map<String, Set<String>>): List<SqlScope> =
        IDENTIFIER_TABLES.filter { hasColumns(schema, it, "id") }.map { SqlScope(it, "`id` = ?", listOf(charIdentifier)) }


    /**
     * Ordnet Lösch-Einheiten so, dass Child-Tabellen VOR ihren Parents drankommen, wenn die FK-Regel
     * das Löschen des Parents blockiert (RESTRICT/NO ACTION). CASCADE-FKs regelt die DB selbst.
     * Stabiler Topo-Sort per Tabellen-Rang; die Fixpunkt-Iteration ist durch die Kantenzahl begrenzt
     * und terminiert auch bei Zyklen.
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


    /** Alle Spalten des aktuellen Schemas (alle Datentypen): Tabelle → Spalten-Set. */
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

    /** Prepared-SELECT einer String-Spalte; leere Liste, wenn Tabelle/Spalte fehlt oder keine Params. */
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

    /** Usernames der Social-Accounts einer Nummer (z.B. `phone_instagram_accounts.username`). */
    private fun collectAccountUsernames(
        table: String, phoneNumbers: List<String>, schema: Map<String, Set<String>>,
    ): List<String> {
        if (phoneNumbers.isEmpty() || !hasColumns(schema, table, "username", "phone_number")) return emptyList()
        return queryStrings(
            "SELECT username FROM `$table` WHERE phone_number IN (${placeholders(phoneNumbers)})",
            phoneNumbers, schema, table, "username"
        )
    }

    /** IDs (als String) über eine Schlüssel-Spalte sammeln, z.B. Album-IDs per `phone_number`. */
    private fun collectIds(
        table: String, idColumn: String, keyColumn: String, keys: List<String>, schema: Map<String, Set<String>>,
    ): List<String> {
        if (keys.isEmpty() || !hasColumns(schema, table, idColumn, keyColumn)) return emptyList()
        return fiveMMySQLService.onQueryPrepared(
            "SELECT `$idColumn` FROM `$table` WHERE `$keyColumn` IN (${placeholders(keys)})",
            *keys.toTypedArray()
        ) { rs -> buildList { while (rs.next()) rs.getString(1)?.let { add(it) } } } ?: emptyList()
    }

    /** Eine Spalte, die an einem über die Nummer gefundenen Schlüssel hängt (Username, Album-ID, …). */
    private class KeyColumn(val table: String, val column: String, val values: (PhoneKeys) -> List<String>)

    private companion object {
        /** Tabellen, deren `id` die Charakter-Kennung ist, nicht die Nummer. */
        val IDENTIFIER_TABLES = listOf("phone_crypto", "phone_backups", "phone_last_phone")

        /** Abhängige Zeilen der Apps, in Lösch- und Backup-Reihenfolge. */
        val KEY_COLUMNS = listOf(
            // Sekundär-IDs (über die Nummer ermittelte Fremdschlüssel)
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
            // Picchat (lbpicchat) — die Kinder hängen am Usernamen, nicht an der Nummer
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
