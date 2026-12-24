package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.gameschema.GameCharacter
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.fivem.GarageDirectory
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.sql.ResultSet
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Service
class FiveMCoinshopService(
    private val db: FiveMMySQLService,
    private val logRepository: CoinshopActionLogRepository,
    private val garages: GarageDirectory,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val branding: Branding,
    private val characterIds: CharacterIds,
    private val characters: GameCharacterRepository,
) {
    private val logger = LoggerFactory.getLogger(FiveMCoinshopService::class.java)
    private val random = SecureRandom()

    companion object {
        const val PAGE_SIZE = 25
        const val MAX_COINS = 1_000_000
        const val MAX_PRICE = 1_000_000
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val INPUT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
        private val MODEL = Regex("^[A-Za-z0-9_]{1,40}$")
        private val CODE = Regex("^[A-Za-z0-9_-]{1,60}$")
        private val GARAGE = Regex("^[A-Za-z0-9_-]{1,40}$")
        private val HTTPS = Regex("^https://[A-Za-z0-9.-]+(/\\S*)?$")
        private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val COIN_ACTIONS = listOf("give", "remove", "set")
    }

    private fun at(column: String, alias: String) = "DATE_FORMAT($column, '%Y-%m-%d %H:%i:%s') AS $alias"

    /** Wall clock of the game DB (read as text) as UTC value of the panel. */
    private fun ResultSet.time(alias: String): LocalDateTime? =
        getString(alias)?.let { runCatching { LocalDateTime.parse(it, TIME) }.getOrNull() }?.let(db::utc)

    private fun ResultSet.longOrNull(alias: String): Long? = getLong(alias).takeUnless { wasNull() }

    private fun marks(n: Int) = List(n) { "?" }.joinToString(",")

    private fun like(value: String) = "%" + value.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    private fun fail(message: UiMessage) = CoinshopResult(false, message)

    private val dbError = CoinshopResult(false, UiMessage("coinshop.error.db"))

    /** A failed [parseInputTime] as message for the page. */
    private fun timeProblem(e: Throwable) = (e as? InputTimeException)?.problem ?: UiMessage("coinshop.error.time-invalid")

    /** An invalid time from a form field; [problem] names it for the page. */
    class InputTimeException(val problem: UiMessage) : IllegalArgumentException(problem.key)

    /** Form input (wall clock of the system time zone) as UTC value. */
    fun parseInputTime(value: String?): Result<LocalDateTime?> {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) return Result.success(null)
        return runCatching { SystemTime.toUtc(LocalDateTime.parse(v, INPUT_TIME)) }
            .recoverCatching { SystemTime.toUtc(LocalDateTime.parse(v, TIME)) }
            .recoverCatching { throw InputTimeException(UiMessage("coinshop.error.time", v)) }
    }

    /** UTC value as text in the wall clock of the game DB. */
    private fun dbTime(t: LocalDateTime?): String? = db.local(t)?.withSecond(0)?.withNano(0)?.format(TIME)

    // Log entries hold tokens (StoredText), so each reader sees them in their own language.
    private fun onOff(on: Boolean) = StoredText.of(if (on) "coinshop.log.on" else "coinshop.log.off")

    /** A time inside a message for the page (neutral format, the message itself is translated). */
    private fun shown(t: LocalDateTime) = SystemTime.format(t, "yyyy-MM-dd HH:mm")

    private fun log(user: User, action: CoinshopActionType, target: String, detail: String? = null) {
        try {
            logRepository.save(CoinshopActionLog(action = action.name, target = target, detail = detail, createdBy = user))
        } catch (e: Exception) {
            logger.error("[COINSHOP] Log entry not saved ({}): {}", action, e.javaClass.simpleName)
        }
        // Target and detail can be a redeemable code or a character, so they stay in the protocol of the panel.
        logger.info("[COINSHOP] {} by {}", action.name, user.username)
    }

    fun protocol(page: Int): Page<CoinshopActionLog> =
        logRepository.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(page.coerceAtLeast(0), 50))

    /** Characters of the game DB by key, through the schema mapping (any framework). */
    private fun characters(identifiers: Collection<String>): Map<String, GameCharacter> {
        val ids = identifiers.mapNotNull(CharacterId::parse).distinct()
        if (ids.isEmpty()) return emptyMap()
        return ids.chunked(400).flatMap { characters.findAll(it).orEmpty() }.associateBy { it.id.value }
    }

    private fun charNames(identifiers: Collection<String>): Map<String, String> =
        characters(identifiers).mapValues { (_, c) -> "${c.firstName.trim()} ${c.lastName.trim()}".trim() }

    private fun charSeen(identifiers: Collection<String>): Map<String, LocalDateTime> =
        characters(identifiers).mapNotNull { (id, c) ->
            c.lastSeen?.let { runCatching { LocalDateTime.parse(it.take(19), TIME) }.getOrNull() }?.let(db::utc)?.let { id to it }
        }.toMap()

    /** Keys of the characters whose name or key contains [query]; `null` without a connection. */
    private fun searchCharacters(query: String, limit: Int): List<String>? =
        characters.searchByNameOrKey(query, limit)?.map { it.id.value }

    fun tables(): CoinshopTables? =
        db.onQuery(
            "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN (" +
                CoinshopTables.ALL.joinToString(",") { "'$it'" } + ")"
        ) { rs -> buildSet<String> { while (rs.next()) add(rs.getString(1).lowercase()) } }?.let { CoinshopTables(it) }

    fun meta(): Map<String, String> =
        db.onQuery("SELECT k, v FROM te_coinshop_meta") { rs -> buildMap<String, String> { while (rs.next()) put(rs.getString(1), rs.getString(2)) } }
            ?: emptyMap()

    fun stamp(tables: CoinshopTables): String? {
        val parts = buildList<String> {
            if (tables.catalog) {
                add("SELECT CONCAT_WS(',', COUNT(*), MAX(updated_at), SUM(publish_at <= NOW()), SUM(discount_until <= NOW())) FROM te_coinshop_items")
                add("SELECT CONCAT_WS(',', COUNT(*), MAX(updated_at), SUM(publish_at <= NOW())) FROM te_coinshop_categories")
            }
            if (tables.settings) add("SELECT CONCAT_WS(',', COUNT(*), MAX(updated_at)) FROM te_coinshop_settings")
            if (tables.packages) add("SELECT CONCAT_WS(',', COUNT(*), BIT_XOR(CRC32(CONCAT_WS(':', id, label, coins, enabled)))) FROM te_coinshop_packages")
            if (tables.codes) {
                add("SELECT CONCAT_WS(',', COUNT(*), BIT_XOR(CRC32(CONCAT_WS(':', code, coins, uses, note, expires_at)))) FROM te_coinshop_codes")
                add("SELECT COALESCE(MAX(id), 0) FROM te_coinshop_redeemed")
            }
            if (tables.accounts) {
                add("SELECT COALESCE(MAX(id), 0) FROM te_coinshop_ledger")
                add("SELECT COALESCE(MAX(id), 0) FROM te_coinshop_actions")
            }
        }
        if (parts.isEmpty()) return ""
        return db.onQuery("SELECT " + parts.joinToString(", ") { "($it)" }) { rs ->
            if (!rs.next()) null else (1..parts.size).joinToString("|") { rs.getString(it).orEmpty() }
        }
    }

    // ═════════════════════════════ Categories ═════════════════════════════

    fun categories(): List<CoinCategory>? =
        db.onQuery(
            """
            SELECT c.id, c.label, c.sort, c.enabled, ${at("c.publish_at", "pub")},
                   TIMESTAMPDIFF(SECOND, NOW(), c.publish_at) AS pub_in,
                   (SELECT COUNT(*) FROM te_coinshop_items i WHERE i.category_id = c.id) AS items
            FROM te_coinshop_categories c ORDER BY c.sort, c.id
            """.trimIndent()
        ) { rs ->
            buildList<CoinCategory> {
                while (rs.next()) add(CoinCategory(
                    id = rs.getInt("id"), label = rs.getString("label"), sort = rs.getInt("sort"),
                    enabled = rs.getBoolean("enabled"), publishAt = rs.time("pub"), publishIn = rs.longOrNull("pub_in"),
                    itemCount = rs.getInt("items"),
                ))
            }
        }

    private fun categoryLabel(id: Int): String? =
        db.onQueryPrepared("SELECT label FROM te_coinshop_categories WHERE id = ?", id) { rs -> if (rs.next()) rs.getString(1) else null }

    fun saveCategory(id: Int?, label: String, enabled: Boolean, publishAt: String?, user: User): CoinshopResult {
        val name = label.trim()
        if (name.isEmpty()) return fail(UiMessage("coinshop.error.name-missing"))
        if (name.length > 40) return fail(UiMessage("coinshop.error.name-max", 40))
        val pub = parseInputTime(publishAt).getOrElse { return fail(timeProblem(it)) }
        if (id == null) {
            val n = db.onUpdatePreparedCount(
                "INSERT INTO te_coinshop_categories (label, sort, enabled, publish_at) " +
                    "SELECT ?, COALESCE(MAX(sort), 0) + 10, ?, ? FROM te_coinshop_categories",
                name, if (enabled) 1 else 0, dbTime(pub),
            )
            if (n != 1) return dbError
            log(user, CoinshopActionType.CATEGORY_CREATE, name, pub?.let { StoredText.of("coinshop.log.publish-at", shown(it)) })
            return CoinshopResult(true, UiMessage("coinshop.category.created", name))
        }
        val old = categoryLabel(id) ?: return fail(UiMessage("coinshop.error.category-not-found"))
        val n = db.onUpdatePreparedCount(
            "UPDATE te_coinshop_categories SET label = ?, enabled = ?, publish_at = ? WHERE id = ?",
            name, if (enabled) 1 else 0, dbTime(pub), id,
        )
        if (n < 0) return dbError
        log(user, CoinshopActionType.CATEGORY_SAVE, "$name (#$id)",
            listOfNotNull(if (old != name) StoredText.of("coinshop.log.before", old) else null, onOff(enabled), pub?.let { StoredText.of("coinshop.log.from", shown(it)) }).joinToString(", "))
        return CoinshopResult(true, UiMessage("coinshop.category.saved", name))
    }

    fun deleteCategory(id: Int, user: User): CoinshopResult {
        val label = categoryLabel(id) ?: return fail(UiMessage("coinshop.error.category-not-found"))
        val count = db.onQueryPrepared("SELECT COUNT(*) FROM te_coinshop_items WHERE category_id = ?", id) { rs -> if (rs.next()) rs.getInt(1) else -1 }
            ?: return dbError
        if (count != 0) return fail(UiMessage("coinshop.error.category-not-empty", label, count))
        if (db.onUpdatePreparedCount("DELETE FROM te_coinshop_categories WHERE id = ?", id) != 1) return dbError
        log(user, CoinshopActionType.CATEGORY_DELETE, "$label (#$id)")
        queueReload(user, silent = true)
        return CoinshopResult(true, UiMessage("coinshop.category.deleted", label))
    }

    fun orderCategories(ids: List<Int>, user: User): CoinshopResult {
        val current = categories() ?: return dbError
        if (ids.toSet() != current.map { it.id }.toSet() || ids.size != current.size) {
            return fail(UiMessage("coinshop.error.order-changed"))
        }
        val ok = db.inTransaction { conn ->
            ids.forEachIndexed { i, id -> db.updateOn(conn, "UPDATE te_coinshop_categories SET sort = ? WHERE id = ?", i * 10, id) }
            true
        }
        if (ok != true) return dbError
        val names = current.associate { it.id to it.label }
        log(user, CoinshopActionType.CATEGORY_ORDER, "Kategorien", ids.joinToString(" › ") { names[it].orEmpty() })
        return CoinshopResult(true, UiMessage("coinshop.category.order-saved"))
    }

    // ═════════════════════════════ Vehicles ═════════════════════════════

    private val itemSelect = """
        SELECT id, category_id, model, label, vtype, price, discount, ${at("discount_until", "dis_until")},
               (discount_until IS NOT NULL AND discount_until <= NOW()) AS dis_ended,
               stock, image, storage, testdrive, enabled, ${at("publish_at", "pub")},
               TIMESTAMPDIFF(SECOND, NOW(), publish_at) AS pub_in, sort
        FROM te_coinshop_items
    """.trimIndent()

    private fun readItem(rs: ResultSet) = CoinItem(
        id = rs.getInt("id"), categoryId = rs.getInt("category_id"), model = rs.getString("model"),
        label = rs.getString("label"), vtype = rs.getString("vtype"), price = rs.getInt("price"),
        discount = rs.getInt("discount"), discountUntil = rs.time("dis_until"), discountEnded = rs.getBoolean("dis_ended"),
        stock = rs.getInt("stock"), image = rs.getString("image")?.takeIf { it.isNotBlank() }, storage = rs.getInt("storage"),
        testdrive = rs.getBoolean("testdrive"), enabled = rs.getBoolean("enabled"), publishAt = rs.time("pub"),
        publishIn = rs.longOrNull("pub_in"), sort = rs.getInt("sort"),
    )

    fun items(categoryId: Int?, q: String?): List<CoinItem>? {
        val where = mutableListOf<String>()
        val params = mutableListOf<Any>()
        if (categoryId != null) { where += "category_id = ?"; params += categoryId }
        if (!q.isNullOrBlank()) { where += "(label LIKE ? OR model LIKE ?)"; params += like(q); params += like(q) }
        val sql = itemSelect + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY category_id, sort, id"
        return db.onQueryPrepared(sql, *params.toTypedArray()) { rs -> buildList<CoinItem> { while (rs.next()) add(readItem(rs)) } }
    }

    fun item(id: Int): CoinItem? =
        db.onQueryPrepared("$itemSelect WHERE id = ?", id) { rs -> if (rs.next()) readItem(rs) else null }

    fun saveItem(
        id: Int?, categoryId: Int, model: String, label: String, price: Int, discount: Int, discountUntil: String?,
        stock: Int, image: String, storage: Int, testdrive: Boolean, enabled: Boolean, publishAt: String?, user: User,
    ): CoinshopResult {
        val m = model.trim()
        val name = label.trim()
        val img = image.trim()
        if (!MODEL.matches(m)) return fail(UiMessage("coinshop.error.model"))
        if (name.isEmpty()) return fail(UiMessage("coinshop.error.name-missing"))
        if (name.length > 80) return fail(UiMessage("coinshop.error.name-max", 80))
        if (price !in 0..MAX_PRICE) return fail(UiMessage("coinshop.error.price", MAX_PRICE))
        if (discount !in 0..100) return fail(UiMessage("coinshop.error.discount"))
        if (stock < -1) return fail(UiMessage("coinshop.error.stock"))
        if (storage !in 0..1_000_000) return fail(UiMessage("coinshop.error.storage", 1_000_000))
        if (img.isNotEmpty() && (img.length > 255 || !HTTPS.matches(img))) return fail(UiMessage("coinshop.error.image"))
        val disUntil = parseInputTime(discountUntil).getOrElse { return fail(timeProblem(it)) }
        val pub = parseInputTime(publishAt).getOrElse { return fail(timeProblem(it)) }
        val catName = categoryLabel(categoryId) ?: return fail(UiMessage("coinshop.error.category-not-found"))
        val dis = if (discount == 0) null else dbTime(disUntil)
        val imgValue = img.ifEmpty { null }

        if (id == null) {
            val n = db.onUpdatePreparedCount(
                """
                INSERT INTO te_coinshop_items (category_id, model, label, vtype, price, discount, discount_until, stock, image, storage, testdrive, enabled, publish_at, sort)
                SELECT ?, ?, ?, 'car', ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(MAX(sort), 0) + 10 FROM te_coinshop_items WHERE category_id = ?
                """.trimIndent(),
                categoryId, m, name, price, discount, dis, stock, imgValue, storage, if (testdrive) 1 else 0, if (enabled) 1 else 0, dbTime(pub), categoryId,
            )
            if (n != 1) return dbError
            log(user, CoinshopActionType.ITEM_CREATE, "$name ($m)", StoredText.of("coinshop.log.item-created", catName, price.toString()) + (pub?.let { ", " + StoredText.of("coinshop.log.from", shown(it)) } ?: ""))
            return CoinshopResult(true, UiMessage("coinshop.item.created", name))
        }
        val old = item(id) ?: return fail(UiMessage("coinshop.error.item-not-found"))
        val moved = old.categoryId != categoryId
        val n = db.onUpdatePreparedCount(
            """
            UPDATE te_coinshop_items SET category_id = ?, model = ?, label = ?, price = ?, discount = ?, discount_until = ?, stock = ?,
                   image = ?, storage = ?, testdrive = ?, enabled = ?, publish_at = ?,
                   sort = IF(?, (SELECT s FROM (SELECT COALESCE(MAX(sort), 0) + 10 AS s FROM te_coinshop_items WHERE category_id = ?) x), sort)
            WHERE id = ?
            """.trimIndent(),
            categoryId, m, name, price, discount, dis, stock, imgValue, storage, if (testdrive) 1 else 0, if (enabled) 1 else 0, dbTime(pub),
            if (moved) 1 else 0, categoryId, id,
        )
        if (n < 0) return dbError
        val changes = buildList<String> {
            if (old.label != name) add(StoredText.of("coinshop.log.name", old.label, name))
            if (old.model != m) add(StoredText.of("coinshop.log.model", old.model, m))
            if (moved) add(StoredText.of("coinshop.log.category", catName))
            if (old.price != price) add(StoredText.of("coinshop.log.price", old.price.toString(), price.toString()))
            if (old.discount != discount || old.discountUntil?.withSecond(0) != (if (discount == 0) null else disUntil?.withSecond(0)))
                add(StoredText.of("coinshop.log.discount", old.discount.toString(), discount.toString()) + (disUntil?.takeIf { discount > 0 }?.let { " " + StoredText.of("coinshop.log.until", shown(it)) } ?: ""))
            if (old.stock != stock) add(StoredText.of("coinshop.log.stock", old.stock.toString(), stock.toString()))
            if (old.image != imgValue) add(StoredText.of("coinshop.log.image-changed"))
            if (old.storage != storage) add(StoredText.of("coinshop.log.storage", old.storage.toString(), storage.toString()))
            if (old.testdrive != testdrive) add(StoredText.of(if (testdrive) "coinshop.log.testdrive-on" else "coinshop.log.testdrive-off"))
            if (old.enabled != enabled) add(onOff(enabled))
            if (old.publishAt?.withSecond(0) != pub?.withSecond(0)) add(pub?.let { StoredText.of("coinshop.log.publish-at", shown(it)) } ?: StoredText.of("coinshop.log.publish-now"))
        }
        log(user, CoinshopActionType.ITEM_SAVE, "$name ($m, #$id)", changes.joinToString(", ").ifEmpty { StoredText.of("coinshop.log.no-change") })
        return CoinshopResult(true, UiMessage("coinshop.item.saved", name))
    }

    fun deleteItem(id: Int, user: User): CoinshopResult {
        val old = item(id) ?: return fail(UiMessage("coinshop.error.item-not-found"))
        if (db.onUpdatePreparedCount("DELETE FROM te_coinshop_items WHERE id = ?", id) != 1) return dbError
        log(user, CoinshopActionType.ITEM_DELETE, "${old.label} (${old.model}, #$id)", StoredText.of("coinshop.log.coins", old.price.toString()))
        queueReload(user, silent = true)
        return CoinshopResult(true, UiMessage("coinshop.item.deleted", old.label))
    }

    fun orderItems(categoryId: Int, ids: List<Int>, user: User): CoinshopResult {
        val catName = categoryLabel(categoryId) ?: return fail(UiMessage("coinshop.error.category-not-found"))
        val current = items(categoryId, null) ?: return dbError
        if (ids.toSet() != current.map { it.id }.toSet() || ids.size != current.size) {
            return fail(UiMessage("coinshop.error.order-changed"))
        }
        val ok = db.inTransaction { conn ->
            ids.forEachIndexed { i, id ->
                db.updateOn(conn, "UPDATE te_coinshop_items SET sort = ? WHERE id = ? AND category_id = ?", (i + 1) * 10, id, categoryId)
            }
            true
        }
        if (ok != true) return dbError
        log(user, CoinshopActionType.ITEM_ORDER, catName, "${ids.size} Fahrzeuge")
        return CoinshopResult(true, UiMessage("coinshop.item.order-saved", catName))
    }

    // ═════════════════════════════ Drops ═════════════════════════════

    fun drops(): List<CoinDrop>? {
        val cats = db.onQuery(
            """
            SELECT id, label, enabled, ${at("publish_at", "pub")}, TIMESTAMPDIFF(SECOND, NOW(), publish_at) AS pub_in,
                   (SELECT COUNT(*) FROM te_coinshop_items i WHERE i.category_id = c.id) AS items
            FROM te_coinshop_categories c WHERE publish_at > NOW()
            """.trimIndent()
        ) { rs ->
            buildList<CoinDrop> {
                while (rs.next()) add(CoinDrop("category", rs.getInt("id"), rs.getString("label"), UiMessage("coinshop.drop.context.category", rs.getInt("items")),
                    rs.time("pub")!!, rs.getLong("pub_in"), rs.getBoolean("enabled")))
            }
        } ?: return null
        val names = categories()?.associate { it.id to it.label } ?: emptyMap()
        val items = db.onQuery(
            "SELECT id, category_id, label, model, enabled, ${at("publish_at", "pub")}, TIMESTAMPDIFF(SECOND, NOW(), publish_at) AS pub_in " +
                "FROM te_coinshop_items WHERE publish_at > NOW()"
        ) { rs ->
            buildList<CoinDrop> {
                while (rs.next()) add(CoinDrop("item", rs.getInt("id"), rs.getString("label"),
                    UiMessage("coinshop.drop.context.item", rs.getString("model"), names[rs.getInt("category_id")] ?: "?"), rs.time("pub")!!, rs.getLong("pub_in"), rs.getBoolean("enabled")))
            }
        } ?: return null
        return (cats + items).sortedWith(compareBy({ it.publishAt }, { it.kind }, { it.label }))
    }

    fun planDrop(itemIds: List<Int>, categoryIds: List<Int>, publishAt: String?, enable: Boolean, user: User): CoinshopResult {
        if (itemIds.isEmpty() && categoryIds.isEmpty()) return fail(UiMessage("coinshop.error.nothing-selected"))
        val pub = parseInputTime(publishAt).getOrElse { return fail(timeProblem(it)) }
            ?: return fail(UiMessage("coinshop.error.time-missing"))
        if (!pub.isAfter(utcNow().plusSeconds(30))) return fail(UiMessage("coinshop.error.time-past"))
        val t = dbTime(pub)
        val ok = db.inTransaction { conn ->
            var n = 0
            itemIds.distinct().forEach { id ->
                n += db.updateOn(conn, "UPDATE te_coinshop_items SET publish_at = ?, enabled = IF(?, 1, enabled) WHERE id = ?", t, if (enable) 1 else 0, id)
            }
            categoryIds.distinct().forEach { id ->
                n += db.updateOn(conn, "UPDATE te_coinshop_categories SET publish_at = ?, enabled = IF(?, 1, enabled) WHERE id = ?", t, if (enable) 1 else 0, id)
            }
            n
        } ?: return dbError
        log(user, CoinshopActionType.DROP_PLAN, StoredText.of("coinshop.log.drop-target", itemIds.size.toString(), categoryIds.size.toString()), StoredText.of("coinshop.log.from", shown(pub)))
        return CoinshopResult(true, UiMessage("coinshop.drop.planned", shown(pub), ok))
    }

    private fun dropTable(kind: String) = when (kind) {
        "item" -> "te_coinshop_items"
        "category" -> "te_coinshop_categories"
        else -> null
    }

    private fun dropTarget(kind: String, id: Int) = StoredText.of(if (kind == "item") "coinshop.log.drop-vehicle" else "coinshop.log.drop-category", id.toString())

    fun dropNow(kind: String, id: Int, user: User): CoinshopResult {
        val table = dropTable(kind) ?: return fail(UiMessage("coinshop.error.kind"))
        if (db.onUpdatePreparedCount("UPDATE $table SET publish_at = NOW(), enabled = 1 WHERE id = ?", id) != 1) return fail(UiMessage("coinshop.error.entry-not-found"))
        log(user, CoinshopActionType.DROP_NOW, dropTarget(kind, id))
        return CoinshopResult(true, UiMessage("coinshop.drop.published"))
    }

    fun dropCancel(kind: String, id: Int, user: User): CoinshopResult {
        val table = dropTable(kind) ?: return fail(UiMessage("coinshop.error.kind"))
        if (db.onUpdatePreparedCount("UPDATE $table SET publish_at = NULL, enabled = 0 WHERE id = ?", id) != 1) return fail(UiMessage("coinshop.error.entry-not-found"))
        log(user, CoinshopActionType.DROP_CANCEL, dropTarget(kind, id), StoredText.of("coinshop.log.drop-cancelled"))
        return CoinshopResult(true, UiMessage("coinshop.drop.cancelled"))
    }

    // ═════════════════════════════ Settings ═════════════════════════════

    fun settings(): CoinSettings? {
        val map = db.onQuery("SELECT k, v FROM te_coinshop_settings") { rs -> buildMap<String, String> { while (rs.next()) put(rs.getString(1), rs.getString(2)) } }
            ?: return null
        return CoinSettings(
            shopOpen = map["shop_open"] != "0",
            garage = map["garage"].orEmpty(),
            storeUrl = map["store_url"].orEmpty(),
            testdriveEnabled = map["testdrive_enabled"] != "0",
            testdriveSeconds = map["testdrive_seconds"]?.toIntOrNull() ?: 60,
        )
    }

    fun garageOptions(current: String?): List<CoinGarageOption> {
        val list = runCatching {
            // Garages that take a private car (the core directory knows the rules of a garage script, if any).
            garages.all()
                .filter { garages.rejectReason(it, "car", null) == null }
                .map { CoinGarageOption(it.key, it.label) }
                .sortedBy { it.label.lowercase() }
        }.getOrElse { emptyList() }
        return if (current.isNullOrBlank() || list.any { it.key == current }) list
        else listOf(CoinGarageOption(current, current, missing = true)) + list
    }

    fun saveSettings(shopOpen: Boolean, garage: String, storeUrl: String, testdriveEnabled: Boolean, testdriveSeconds: Int, user: User): CoinshopResult {
        val g = garage.trim()
        val url = storeUrl.trim()
        if (!GARAGE.matches(g)) return fail(UiMessage("coinshop.error.garage"))
        if (url.isNotEmpty() && (url.length > 255 || !HTTPS.matches(url))) return fail(UiMessage("coinshop.error.store-url"))
        if (testdriveSeconds !in 15..600) return fail(UiMessage("coinshop.error.testdrive"))
        val old = settings() ?: return dbError
        val values = linkedMapOf(
            "shop_open" to if (shopOpen) "1" else "0",
            "garage" to g,
            "store_url" to url,
            "testdrive_enabled" to if (testdriveEnabled) "1" else "0",
            "testdrive_seconds" to testdriveSeconds.toString(),
        )
        val ok = db.inTransaction { conn ->
            values.forEach { (k, v) ->
                db.updateOn(conn, "INSERT INTO te_coinshop_settings (k, v) VALUES (?, ?) ON DUPLICATE KEY UPDATE v = VALUES(v)", k, v)
            }
            true
        }
        if (ok != true) return dbError
        val changes = buildList<String> {
            if (old.shopOpen != shopOpen) add(StoredText.of(if (shopOpen) "coinshop.log.shop-open" else "coinshop.log.shop-closed"))
            if (old.garage != g) add(StoredText.of("coinshop.log.garage", old.garage, g))
            if (old.storeUrl != url) add(StoredText.of("coinshop.log.store-link-changed"))
            if (old.testdriveEnabled != testdriveEnabled) add(StoredText.of(if (testdriveEnabled) "coinshop.log.testdrive-on" else "coinshop.log.testdrive-off"))
            if (old.testdriveSeconds != testdriveSeconds) add(StoredText.of("coinshop.log.testdrive-seconds", old.testdriveSeconds.toString(), testdriveSeconds.toString()))
        }
        log(user, CoinshopActionType.SETTINGS_SAVE, StoredText.of("coinshop.log.settings"), changes.joinToString(", ").ifEmpty { StoredText.of("coinshop.log.no-change") })
        return CoinshopResult(true, UiMessage("coinshop.settings.saved"))
    }

    // ═════════════════════════════ Tebex packages ═════════════════════════════

    fun packages(): List<CoinPackage>? =
        db.onQuery("SELECT id, label, coins, enabled FROM te_coinshop_packages ORDER BY coins, id") { rs ->
            buildList<CoinPackage> { while (rs.next()) add(CoinPackage(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4))) }
        }

    fun savePackage(create: Boolean, id: Long, label: String, coins: Int, enabled: Boolean, user: User): CoinshopResult {
        val name = label.trim()
        if (id <= 0) return fail(UiMessage("coinshop.error.package-id"))
        if (name.isEmpty() || name.length > 80) return fail(UiMessage("coinshop.error.package-name"))
        if (coins !in 1..MAX_COINS) return fail(UiMessage("coinshop.error.coins", MAX_COINS))
        val exists = db.onQueryPrepared("SELECT 1 FROM te_coinshop_packages WHERE id = ?", id) { rs -> rs.next() } ?: return dbError
        if (create && exists) return fail(UiMessage("coinshop.error.package-exists", id.toString()))
        if (!create && !exists) return fail(UiMessage("coinshop.error.package-not-found-id", id.toString()))
        val n = if (create) {
            db.onUpdatePreparedCount("INSERT INTO te_coinshop_packages (id, label, coins, enabled) VALUES (?, ?, ?, ?)", id, name, coins, if (enabled) 1 else 0)
        } else {
            db.onUpdatePreparedCount("UPDATE te_coinshop_packages SET label = ?, coins = ?, enabled = ? WHERE id = ?", name, coins, if (enabled) 1 else 0, id)
        }
        if (n < 0) return dbError
        log(user, CoinshopActionType.PACKAGE_SAVE, "$name ($id)", StoredText.of("coinshop.log.coins", coins.toString()) + ", " + onOff(enabled))
        return CoinshopResult(true, UiMessage("coinshop.package.saved", name))
    }

    fun deletePackage(id: Long, user: User): CoinshopResult {
        if (db.onUpdatePreparedCount("DELETE FROM te_coinshop_packages WHERE id = ?", id) != 1) return fail(UiMessage("coinshop.error.package-not-found"))
        log(user, CoinshopActionType.PACKAGE_DELETE, "Paket $id")
        return CoinshopResult(true, UiMessage("coinshop.package.deleted", id.toString()))
    }

    // ═════════════════════════════ Vouchers ═════════════════════════════

    fun codes(showAll: Boolean): List<CoinCode>? {
        val used = db.onQuery("SELECT code, COUNT(*) FROM te_coinshop_redeemed WHERE source = 'code' GROUP BY code") { rs ->
            buildMap<String, Int> { while (rs.next()) put(rs.getString(1).lowercase(), rs.getInt(2)) }
        } ?: return null
        val filter = if (showAll) "" else " WHERE uses > 0 AND (expires_at IS NULL OR expires_at > NOW())"
        return db.onQuery(
            "SELECT code, coins, uses, note, created_by, ${at("expires_at", "exp")}, (expires_at IS NOT NULL AND expires_at <= NOW()) AS expired, " +
                "${at("created_at", "created")} FROM te_coinshop_codes$filter ORDER BY created_at DESC LIMIT 500"
        ) { rs ->
            buildList<CoinCode> {
                while (rs.next()) {
                    val code = rs.getString("code")
                    add(CoinCode(code, rs.getInt("coins"), rs.getInt("uses"), rs.getString("note"), rs.getString("created_by"),
                        rs.time("exp"), rs.getBoolean("expired"), rs.time("created"), used[code.lowercase()] ?: 0))
                }
            }
        }
    }

    private fun randomCode(): String {
        val prefix = branding.shortName.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        val blocks = (1..8).map { CODE_CHARS[random.nextInt(CODE_CHARS.length)] }.chunked(4).map { it.joinToString("") }
        return (listOf(prefix) + blocks).filter { it.isNotEmpty() }.joinToString("-")
    }

    fun createCode(code: String, coins: Int, uses: Int, note: String, expiresAt: String?, user: User): CoinshopResult {
        val c = code.trim().ifEmpty { randomCode() }
        val n = note.trim()
        if (!CODE.matches(c)) return fail(UiMessage("coinshop.error.code"))
        if (coins !in 1..MAX_COINS) return fail(UiMessage("coinshop.error.coins", MAX_COINS))
        if (uses !in 1..100_000) return fail(UiMessage("coinshop.error.uses", 100_000))
        if (n.length > 120) return fail(UiMessage("coinshop.error.note", 120))
        val exp = parseInputTime(expiresAt).getOrElse { return fail(timeProblem(it)) }
        if (exp != null && !exp.isAfter(utcNow())) return fail(UiMessage("coinshop.error.expiry-past"))
        val exists = db.onQueryPrepared("SELECT 1 FROM te_coinshop_codes WHERE code = ?", c) { rs -> rs.next() } ?: return dbError
        if (exists) return fail(UiMessage("coinshop.error.code-exists", c))
        val r = db.onUpdatePreparedCount(
            "INSERT INTO te_coinshop_codes (code, coins, uses, note, created_by, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
            c, coins, uses, n.ifEmpty { null }, "Panel: ${user.username}".take(120), dbTime(exp),
        )
        if (r != 1) return dbError
        log(user, CoinshopActionType.CODE_CREATE, c, StoredText.of("coinshop.log.code", coins.toString(), uses.toString()) + (exp?.let { ", " + StoredText.of("coinshop.log.until", shown(it)) } ?: "") + (n.takeIf { it.isNotEmpty() }?.let { ", $it" } ?: ""))
        return CoinshopResult(true, UiMessage("coinshop.code.created", c, coins, uses))
    }

    fun deleteCode(code: String, user: User): CoinshopResult {
        if (db.onUpdatePreparedCount("DELETE FROM te_coinshop_codes WHERE code = ?", code) != 1) return fail(UiMessage("coinshop.error.code-not-found"))
        log(user, CoinshopActionType.CODE_DELETE, code)
        return CoinshopResult(true, UiMessage("coinshop.code.deleted", code))
    }

    fun redemptions(code: String?, identifier: String?, page: Int): Pair<List<CoinRedemption>, Long>? {
        val where = mutableListOf<String>()
        val params = mutableListOf<Any>()
        if (!code.isNullOrBlank()) { where += "code = ?"; params += code.trim() }
        if (!identifier.isNullOrBlank()) { where += "identifier = ?"; params += identifier.trim() }
        val w = if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")
        val total = db.onQueryPrepared("SELECT COUNT(*) FROM te_coinshop_redeemed$w", *params.toTypedArray()) { rs -> if (rs.next()) rs.getLong(1) else 0L } ?: return null
        val rows = db.onQueryPrepared(
            "SELECT id, code, identifier, coins, source, ${at("created_at", "created")} FROM te_coinshop_redeemed$w ORDER BY id DESC LIMIT ? OFFSET ?",
            *(params + PAGE_SIZE + page.coerceAtLeast(0) * PAGE_SIZE).toTypedArray(),
        ) { rs ->
            buildList<List<Any?>> { while (rs.next()) add(listOf(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.time("created"))) }
        } ?: return null
        val names = charNames(rows.map { it[2] as String })
        return rows.map {
            CoinRedemption(it[0] as Int, it[1] as String, it[2] as String, names[it[2] as String], it[3] as Int, it[4] as String, it[5] as LocalDateTime?)
        } to total
    }

    // ═════════════════════════════ Accounts ═════════════════════════════

    private fun accountsFor(identifiers: List<String>): Map<String, Pair<Int, LocalDateTime?>> {
        if (identifiers.isEmpty()) return emptyMap()
        val out = HashMap<String, Pair<Int, LocalDateTime?>>()
        identifiers.distinct().chunked(400).forEach { chunk ->
            db.onQueryPrepared(
                "SELECT identifier, coins, ${at("updated_at", "upd")} FROM te_coinshop_accounts WHERE identifier IN (${marks(chunk.size)})",
                *chunk.toTypedArray(),
            ) { rs -> while (rs.next()) out[rs.getString(1)] = rs.getInt(2) to rs.time("upd") }
        }
        return out
    }

    fun searchAccounts(q: String?, page: Int): Pair<List<CoinAccount>, Long>? {
        val query = q?.trim().orEmpty()
        if (query.isEmpty()) {
            val total = db.onQuery("SELECT COUNT(*) FROM te_coinshop_accounts WHERE coins > 0") { rs -> if (rs.next()) rs.getLong(1) else 0L } ?: return null
            val rows = db.onQueryPrepared(
                "SELECT identifier, coins, ${at("updated_at", "upd")} FROM te_coinshop_accounts WHERE coins > 0 ORDER BY coins DESC, identifier LIMIT ? OFFSET ?",
                PAGE_SIZE, page.coerceAtLeast(0) * PAGE_SIZE,
            ) { rs -> buildList<Triple<String, Int, LocalDateTime?>> { while (rs.next()) add(Triple(rs.getString(1), rs.getInt(2), rs.time("upd"))) } } ?: return null
            val names = charNames(rows.map { it.first })
            val seen = charSeen(rows.map { it.first })
            return rows.map { CoinAccount(it.first, names[it.first], it.second, it.third, seen[it.first]) } to total
        }
        val ids: List<String> = searchCharacters(query, 100) ?: return null
        val names = charNames(ids)
        val acc = accountsFor(ids)
        val seen = charSeen(ids)
        val list = ids.map { CoinAccount(it, names[it], acc[it]?.first ?: 0, acc[it]?.second, seen[it]) }
            .sortedWith(compareByDescending<CoinAccount> { it.lastSeen ?: LocalDateTime.MIN }.thenByDescending { it.coins })
        return list to list.size.toLong()
    }

    fun account(identifier: String): CoinAccount? {
        val name = charNames(listOf(identifier))[identifier]
        val acc = accountsFor(listOf(identifier))[identifier]
        if (name == null && acc == null) return null
        return CoinAccount(identifier, name, acc?.first ?: 0, acc?.second, charSeen(listOf(identifier))[identifier])
    }

    fun purchases(q: String?, page: Int): Pair<List<CoinPurchase>, Long>? {
        val query = q?.trim().orEmpty()
        val where = mutableListOf("reason = 'purchase'")
        val params = mutableListOf<Any>()
        if (query.isNotEmpty()) {
            val ids = searchCharacters(query, 200) ?: return null
            val models = db.onQueryPrepared("SELECT model FROM te_coinshop_items WHERE label LIKE ? LIMIT 50", like(query)) { rs ->
                buildList<String> { while (rs.next()) add(rs.getString(1)) }
            }.orEmpty()
            val any = mutableListOf("ref LIKE ?", "identifier = ?")
            params += like(query); params += query
            if (ids.isNotEmpty()) { any += "identifier IN (${marks(ids.size)})"; params.addAll(ids) }
            models.forEach { any += "ref LIKE ?"; params += like(it).drop(1).dropLast(1) + " ·%" }
            where += "(" + any.joinToString(" OR ") + ")"
        }
        val w = " WHERE " + where.joinToString(" AND ")
        val total = db.onQueryPrepared("SELECT COUNT(*) FROM te_coinshop_ledger$w", *params.toTypedArray()) { rs -> if (rs.next()) rs.getLong(1) else 0L } ?: return null
        val rows = db.onQueryPrepared(
            "SELECT id, identifier, delta, balance, ref, ${at("created_at", "created")} FROM te_coinshop_ledger$w ORDER BY id DESC LIMIT ? OFFSET ?",
            *(params + PAGE_SIZE + page.coerceAtLeast(0) * PAGE_SIZE).toTypedArray(),
        ) { rs ->
            buildList<List<Any?>> { while (rs.next()) add(listOf(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.time("created"))) }
        } ?: return null
        val names = charNames(rows.map { it[1] as String })
        val parsed = rows.map { r ->
            val ref = (r[4] as String?).orEmpty()
            val model = ref.substringBefore(" · ").trim()
            val plate = ref.substringAfter(" · ", "").trim().ifEmpty { null }
            Triple(r, model, plate)
        }
        val modelNames = parsed.map { it.second }.filter { it.isNotEmpty() }.distinct()
        val labels = if (modelNames.isEmpty()) emptyMap() else db.onQueryPrepared(
            "SELECT model, label FROM te_coinshop_items WHERE model IN (${marks(modelNames.size)})", *modelNames.toTypedArray(),
        ) { rs -> buildMap<String, String> { while (rs.next()) put(rs.getString(1), rs.getString(2)) } }.orEmpty()
        return parsed.map { (r, model, plate) ->
            CoinPurchase(
                id = r[0] as Int, identifier = r[1] as String, name = names[r[1] as String], model = model.ifEmpty { "—" },
                label = labels[model], plate = plate, coins = -(r[2] as Int), balance = r[3] as Int,
                createdAt = r[5] as LocalDateTime?,
            )
        } to total
    }

    fun ledger(identifier: String, page: Int): Pair<List<CoinLedgerEntry>, Long>? {
        val total = db.onQueryPrepared("SELECT COUNT(*) FROM te_coinshop_ledger WHERE identifier = ?", identifier) { rs -> if (rs.next()) rs.getLong(1) else 0L }
            ?: return null
        val rows = db.onQueryPrepared(
            "SELECT id, delta, balance, reason, ref, actor, ${at("created_at", "created")} FROM te_coinshop_ledger WHERE identifier = ? ORDER BY id DESC LIMIT ? OFFSET ?",
            identifier, PAGE_SIZE, page.coerceAtLeast(0) * PAGE_SIZE,
        ) { rs ->
            buildList<CoinLedgerEntry> {
                while (rs.next()) add(CoinLedgerEntry(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.time("created")))
            }
        } ?: return null
        return rows to total
    }

    private fun readActions(rs: ResultSet): List<CoinAction> = buildList {
        while (rs.next()) add(CoinAction(
            id = rs.getInt("id"), action = rs.getString("action"), identifier = rs.getString("identifier"), name = null,
            amount = rs.getInt("amount").takeUnless { rs.wasNull() }, note = rs.getString("note"), actor = rs.getString("actor"),
            status = rs.getString("status"), result = rs.getString("result"), createdAt = rs.time("created"), doneAt = rs.time("done"),
        ))
    }

    private val actionSelect = "SELECT id, action, identifier, amount, note, actor, status, result, ${at("created_at", "created")}, ${at("done_at", "done")} FROM te_coinshop_actions"

    private fun withNames(list: List<CoinAction>): List<CoinAction> {
        val names = charNames(list.mapNotNull { it.identifier })
        return list.map { it.copy(name = it.identifier?.let(names::get)) }
    }

    fun actions(identifier: String?, limit: Int = 50): List<CoinAction>? {
        val rows = if (identifier == null) {
            db.onQueryPrepared("$actionSelect ORDER BY id DESC LIMIT ?", limit) { readActions(it) }
        } else {
            db.onQueryPrepared("$actionSelect WHERE identifier = ? ORDER BY id DESC LIMIT ?", identifier, limit) { readActions(it) }
        } ?: return null
        return withNames(rows)
    }

    fun action(id: Int): CoinAction? =
        db.onQueryPrepared("$actionSelect WHERE id = ?", id) { readActions(it).firstOrNull() }

    private fun insertAction(action: String, identifier: String?, amount: Int?, note: String?, user: User): Int? =
        db.inTransaction { conn ->
            db.updateOn(conn, "INSERT INTO te_coinshop_actions (action, identifier, amount, note, actor) VALUES (?, ?, ?, ?, ?)",
                action, identifier, amount, note, user.username.ifBlank { "Panel" }.take(120))
            db.queryOn(conn, "SELECT LAST_INSERT_ID()") { rs -> if (rs.next()) rs.getInt(1) else null }
        }

    fun queueCoins(action: String, identifier: String, amount: Int, note: String, user: User): Pair<CoinshopResult, Int?> {
        if (action !in COIN_ACTIONS) return fail(UiMessage("coinshop.error.action")) to null
        if (!characterIds.isKey(identifier)) return fail(UiMessage("coinshop.error.identifier", identifier)) to null
        val min = if (action == "set") 0 else 1
        if (amount !in min..MAX_COINS) return fail(UiMessage("coinshop.error.amount", min, MAX_COINS)) to null
        val reason = note.trim()
        if (reason.isEmpty()) return fail(UiMessage("coinshop.error.reason-missing")) to null
        if (reason.length > 120) return fail(UiMessage("coinshop.error.reason-max", 120)) to null
        val name = charNames(listOf(identifier))[identifier] ?: return fail(UiMessage("coinshop.error.character")) to null
        val id = insertAction(action, identifier, amount, reason, user) ?: return dbError to null
        val what = when (action) {
            "give" -> "$amount Coins geben"
            "remove" -> "$amount Coins abziehen"
            else -> "Stand auf $amount Coins setzen"
        }
        val whatToken = when (action) {
            "give" -> StoredText.of("coinshop.log.coins-give", amount.toString())
            "remove" -> StoredText.of("coinshop.log.coins-remove", amount.toString())
            else -> StoredText.of("coinshop.log.coins-set", amount.toString())
        }
        log(user, CoinshopActionType.COINS_ACTION, "$name ($identifier)", "$whatToken — $reason " + StoredText.of("coinshop.log.order", id.toString()))
        val hash = characterIds.playerLicenseHash(identifier)
        val characterId = CharacterId.orNull(identifier)
        if (hash != null && characterId != null) {
            characterChangeNoteService.note(hash, characterId, name, user, "Coin-Shop: $what — $reason")
        }
        val whatMessage = when (action) {
            "give" -> UiMessage("coinshop.coins.give", amount)
            "remove" -> UiMessage("coinshop.coins.remove", amount)
            else -> UiMessage("coinshop.coins.set", amount)
        }
        return CoinshopResult(true, UiMessage("coinshop.coins.queued", id.toString(), whatMessage)) to id
    }

    fun queueReload(user: User, silent: Boolean = false): Pair<CoinshopResult, Int?> {
        val pending = db.onQuery("SELECT id FROM te_coinshop_actions WHERE action = 'reload' AND status = 'pending' ORDER BY id LIMIT 1") { rs ->
            if (rs.next()) rs.getInt(1) else null
        }
        if (pending != null) return CoinshopResult(true, UiMessage("coinshop.reload.pending", pending.toString())) to pending
        val id = insertAction("reload", null, null, "Panel", user) ?: return dbError to null
        if (!silent) log(user, CoinshopActionType.RELOAD, "Shop", StoredText.of("coinshop.log.order", id.toString()))
        return CoinshopResult(true, UiMessage("coinshop.reload.queued", id.toString())) to id
    }
}
