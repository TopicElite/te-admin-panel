package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import java.sql.ResultSet
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Creator codes of the resource `te_creatorcode`.
 *
 * Writes **directly** into the game DB of the connected server. That is enough because the resource reads
 * code and rewards fresh on every redemption; there is nothing to reload and no route over `FiveMApiService`.
 *
 * Codes are stored **lowercase** like in the resource (`code`); the display name is in `twitch_name`. The stats
 * count redemptions from `te_creatorcode_redemptions` (`LOWER(code)`, older rows have capitals) instead of
 * `redeem_count`: the counter starts at 0 again after delete and re-create, the redemptions remain.
 */
@Service
class FiveMCreatorCodeService(
    private val db: FiveMMySQLService,
    private val logRepository: CreatorCodeActionLogRepository,
    private val characters: GameCharacterRepository,
) {
    private val logger = LoggerFactory.getLogger(FiveMCreatorCodeService::class.java)

    companion object {
        /** Like the resource: `normalizeCode` = trim + lowercase, `code` is VARCHAR(50). */
        private val CODE = Regex("^[a-z0-9_]{2,50}$")
        private val ITEM = Regex("^[A-Za-z0-9_]{1,64}$")
        private val MODEL = Regex("^[A-Za-z0-9_]{1,40}$")
        private val DISCORD_ID = Regex("^[0-9]{5,25}$")
        val TIERS = 1..3
        private const val MAX_AMOUNT = 1_000
        private const val MAX_COINS = 10_000
        private const val MAX_VEHICLES = 5
        private const val MAX_REWARDS_PER_GROUP = 20
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /** Units of te_economy that the category multiplier scales. */
        private val SCALED_UNITS = setOf("usd", "usd_km", "usd_h")
    }

    private val dbError = CreatorCodeResult(false, UiMessage("creator-codes.error.db"))
    private fun fail(message: UiMessage) = CreatorCodeResult(false, message)

    private fun at(column: String, alias: String) = "DATE_FORMAT($column, '%Y-%m-%d %H:%i:%s') AS $alias"

    /** Wall clock of the game DB (read as text) as UTC value of the panel. */
    private fun ResultSet.time(alias: String): LocalDateTime? =
        getString(alias)?.let { runCatching { LocalDateTime.parse(it, TIME) }.getOrNull() }?.let(db::utc)

    fun normalizeCode(raw: String): String = raw.trim().lowercase()

    private fun log(user: User, action: CreatorCodeActionType, target: String, detail: String? = null) {
        try {
            logRepository.save(CreatorCodeActionLog(action = action.name, target = target, detail = detail, createdBy = user))
        } catch (e: Exception) {
            logger.error("[CREATORCODE] Log entry not saved ({} — {}): {}", action, target, e.message)
        }
        logger.info("[CREATORCODE] {} — {}{} by {}", action.name, target, detail?.let { " ($it)" } ?: "", user.username)
    }

    fun protocol(page: Int): Page<CreatorCodeActionLog> =
        logRepository.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(page.coerceAtLeast(0), 50))

    /** `null` = no connection to the game DB. */
    fun tables(): CreatorCodeTables? =
        db.onQuery(
            "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN (" +
                CreatorCodeTables.ALL.joinToString(",") { "'$it'" } + ")"
        ) { rs -> buildSet<String> { while (rs.next()) add(rs.getString(1).lowercase()) } }?.let { CreatorCodeTables(it) }

    /** Character names by key, through the schema mapping (any framework). */
    private fun charNames(identifiers: Collection<String>): Map<String, String> {
        val ids = identifiers.mapNotNull(CharacterId::parse).distinct()
        if (ids.isEmpty()) return emptyMap()
        return ids.chunked(400).flatMap { characters.findAll(it).orEmpty() }
            .associate { it.id.value to "${it.firstName.trim()} ${it.lastName.trim()}".trim() }
    }

    /**
     * Money of the reward [keys] as te_economy pays it: base value of `te_economy_item` (or of a seed not yet taken
     * over) times the clamped category multiplier, clamped to min/max, rounded to whole dollars, like `Price()` in
     * the resource. Keys without an entry, and every key without te_economy's tables, are missing: the resource then
     * pays the amount from its config.
     */
    fun catalogMoney(keys: Collection<String>): Map<String, Long> {
        if (keys.isEmpty()) return emptyMap()
        val present = db.onQuery(
            "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() " +
                "AND TABLE_NAME IN ('te_economy_item', 'te_economy_category', 'te_economy_seed')"
        ) { rs -> if (rs.next()) rs.getInt(1) else 0 } ?: 0
        if (present < 3) return emptyMap()
        val multipliers = db.onQuery("SELECT `key`, multiplier, min_multiplier, max_multiplier FROM te_economy_category") { rs ->
            buildMap<String, Double> {
                while (rs.next()) {
                    var m = rs.getDouble(2)
                    rs.getObject(3)?.let { m = maxOf(m, (it as Number).toDouble()) }
                    rs.getObject(4)?.let { m = minOf(m, (it as Number).toDouble()) }
                    put(rs.getString(1), m)
                }
            }
        } ?: return emptyMap()
        val list = keys.distinct()
        val marks = List(list.size) { "?" }.joinToString(",")
        val columns = "`key`, category, base_value, unit, min_value, max_value"
        val rows = db.onQueryPrepared(
            "SELECT $columns, 0 AS seed FROM te_economy_item WHERE `key` IN ($marks) " +
                "UNION ALL SELECT $columns, 1 AS seed FROM te_economy_seed WHERE adopted = 0 AND `key` IN ($marks)",
            *(list + list).toTypedArray(),
        ) { rs ->
            buildList<Pair<String, Long?>> {
                while (rs.next()) {
                    val key = rs.getString(1)
                    val unit = rs.getString(4)
                    var v = rs.getDouble(3)
                    if (unit in SCALED_UNITS) v *= multipliers[rs.getString(2)] ?: 1.0
                    rs.getObject(5)?.let { v = maxOf(v, (it as Number).toDouble()) }
                    rs.getObject(6)?.let { v = minOf(v, (it as Number).toDouble()) }
                    add(key to if (unit == "usd") Math.floor(v + 0.5 + 1e-9).toLong() else null)
                }
            }
        } ?: return emptyMap()
        // An item wins over a seed of the same key (the item rows come first)
        val out = LinkedHashMap<String, Long>()
        val seen = HashSet<String>()
        rows.forEach { (key, money) -> if (seen.add(key) && money != null) out[key] = money }
        return out
    }

    // ═════════════════════════════ Codes ═════════════════════════════

    private fun readCode(rs: ResultSet) = CreatorCode(
        id = rs.getInt("id"),
        code = rs.getString("code").orEmpty(),
        twitchName = rs.getString("twitch_name").orEmpty().ifBlank { rs.getString("code").orEmpty() },
        discordId = rs.getString("discord_id").orEmpty(),
        tier = rs.getInt("tier"),
        redeemCount = rs.getInt("redeem_count"),
    )

    private val codeColumns = "id, code, twitch_name, discord_id, tier, redeem_count"

    fun allCodes(): List<CreatorCode>? =
        db.onQuery("SELECT $codeColumns FROM te_creatorcode_codes ORDER BY twitch_name") { rs ->
            buildList { while (rs.next()) add(readCode(rs)) }
        }

    fun codeByDiscord(discordId: String): CreatorCode? =
        db.onQueryPrepared("SELECT $codeColumns FROM te_creatorcode_codes WHERE discord_id = ? LIMIT 1", discordId) { rs ->
            if (rs.next()) readCode(rs) else null
        }

    fun codeById(id: Int): CreatorCode? =
        db.onQueryPrepared("SELECT $codeColumns FROM te_creatorcode_codes WHERE id = ?", id) { rs ->
            if (rs.next()) readCode(rs) else null
        }

    /** Redemptions per code (lowercase), including codes that no longer exist. Newest redemption first. */
    fun usage(): List<CreatorCodeUsage>? =
        db.onQuery(
            "SELECT LOWER(code) AS c, COUNT(*) AS n, SUM(redeemed_at >= NOW() - INTERVAL 30 DAY) AS n30, " +
                "${at("MIN(redeemed_at)", "first_at")}, ${at("MAX(redeemed_at)", "last_at")} " +
                "FROM te_creatorcode_redemptions GROUP BY LOWER(code) ORDER BY MAX(redeemed_at) DESC"
        ) { rs ->
            buildList {
                while (rs.next()) add(CreatorCodeUsage(rs.getString("c"), rs.getLong("n"), rs.getLong("n30"), rs.time("first_at"), rs.time("last_at")))
            }
        }

    fun stats(code: CreatorCode, weekStart: LocalDateTime, weekEnd: LocalDateTime): CreatorCodeStats? {
        val c = code.code.lowercase()
        val head = db.onQueryPrepared(
            "SELECT COUNT(*) AS n, SUM(redeemed_at >= ? AND redeemed_at < ?) AS nw, SUM(redeemed_at >= NOW() - INTERVAL 30 DAY) AS n30, " +
                "${at("MIN(redeemed_at)", "first_at")}, ${at("MAX(redeemed_at)", "last_at")} " +
                "FROM te_creatorcode_redemptions WHERE LOWER(code) = ?",
            db.local(weekStart)!!.format(TIME), db.local(weekEnd)!!.format(TIME), c,
        ) { rs -> if (rs.next()) listOf(rs.getLong("n"), rs.getLong("nw"), rs.getLong("n30"), rs.time("first_at"), rs.time("last_at")) else null }
            ?: return null

        val recentRaw = db.onQueryPrepared(
            "SELECT identifier, code, ${at("redeemed_at", "at")} FROM te_creatorcode_redemptions WHERE LOWER(code) = ? ORDER BY redeemed_at DESC, id DESC LIMIT 15",
            c,
        ) { rs -> buildList { while (rs.next()) add(Triple(rs.getString(1), rs.getString(2), rs.time("at"))) } } ?: emptyList()
        val names = charNames(recentRaw.map { it.first })

        val pending = db.onQueryPrepared(
            "SELECT reward_type, COUNT(*), COALESCE(SUM(reward_amount), 0), COALESCE(SUM(reward_count), 0) " +
                "FROM te_creatorcode_pending WHERE creator_discord = ? AND claimed = 0 GROUP BY reward_type",
            "discord:${code.discordId}",
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val type = rs.getString(1)
                    val count = rs.getInt(2)
                    val amount = rs.getLong(3)
                    val items = rs.getLong(4)
                    val label = when (type) {
                        "money" -> UiMessage("creator-codes.pending.money", amount)
                        "coins" -> UiMessage("creator-codes.pending.coins", amount)
                        "item" -> UiMessage("creator-codes.pending.items", items)
                        "vehicle" -> UiMessage("creator-codes.pending.vehicles", count)
                        else -> UiMessage("creator-codes.pending.other", count, type)
                    }
                    add(CreatorCodePending(type, count, amount, label))
                }
            }
        } ?: emptyList()

        return CreatorCodeStats(
            total = head[0] as Long,
            inWeek = head[1] as Long,
            last30Days = head[2] as Long,
            firstAt = head[3] as LocalDateTime?,
            lastAt = head[4] as LocalDateTime?,
            recent = recentRaw.map { CreatorCodeRedemption(it.first, names[it.first], it.second, it.third) },
            pending = pending,
        )
    }

    /**
     * Creates a code. [account] comes from the linked Discord user of the streamer,
     * [tier] from the creator tier; the caller checks both.
     */
    fun create(rawCode: String, account: DiscordId, tier: Int, user: User): CreatorCodeResult {
        val discordId = account.toString()
        val display = rawCode.trim()
        val code = normalizeCode(display)
        if (!CODE.matches(code)) return fail(UiMessage("creator-codes.error.code-pattern"))
        if (!DISCORD_ID.matches(discordId)) return fail(UiMessage("creator-codes.error.discord-id"))
        if (tier !in TIERS) return fail(UiMessage("creator-codes.error.tier", tier.toString()))

        val clash = db.onQueryPrepared(
            "SELECT code, discord_id FROM te_creatorcode_codes WHERE code = ? OR discord_id = ? OR creator_discord = ? LIMIT 1",
            code, discordId, "discord:$discordId",
        ) { rs -> if (rs.next()) rs.getString(1) to rs.getString(2) else null }
        if (clash != null) {
            return if (clash.second == discordId) fail(UiMessage("creator-codes.error.user-has-code", clash.first))
            else fail(UiMessage("creator-codes.error.code-exists", code))
        }
        val r = db.onUpdatePreparedCount(
            "INSERT INTO te_creatorcode_codes (code, twitch_name, discord_id, creator_discord, tier) VALUES (?, ?, ?, ?, ?)",
            code, display, discordId, "discord:$discordId", tier,
        )
        if (r != 1) return dbError
        val earlier = db.onQueryPrepared("SELECT COUNT(*) FROM te_creatorcode_redemptions WHERE LOWER(code) = ?", code) { rs -> if (rs.next()) rs.getLong(1) else 0L } ?: 0L
        log(user, CreatorCodeActionType.CODE_CREATE, code, StoredText.of("creator-codes.log.tier-discord", tier.toString(), discordId))
        return CreatorCodeResult(
            true,
            if (earlier > 0) UiMessage("creator-codes.created.with-earlier", display, tier.toString(), earlier)
            else UiMessage("creator-codes.created", display, tier.toString()),
        )
    }

    /** Renaming carries the previous redemptions along, like `te_creatorcode:update`. */
    fun rename(id: Int, rawCode: String, user: User): CreatorCodeResult {
        val current = codeById(id) ?: return fail(UiMessage("creator-codes.error.not-found"))
        val display = rawCode.trim()
        val code = normalizeCode(display)
        if (!CODE.matches(code)) return fail(UiMessage("creator-codes.error.code-pattern"))
        if (code == current.code && display == current.twitchName) return fail(UiMessage("creator-codes.error.unchanged"))
        if (code != current.code) {
            val taken = db.onQueryPrepared("SELECT 1 FROM te_creatorcode_codes WHERE code = ? AND id <> ?", code, id) { rs -> rs.next() } ?: return dbError
            if (taken) return fail(UiMessage("creator-codes.error.code-exists", code))
            // Redemptions under the new name belonged to an earlier creator; otherwise they would
            // silently count for this streamer.
            val foreign = db.onQueryPrepared("SELECT COUNT(*) FROM te_creatorcode_redemptions WHERE LOWER(code) = ?", code) { rs -> if (rs.next()) rs.getLong(1) else 0L } ?: return dbError
            if (foreign > 0) return fail(UiMessage("creator-codes.error.foreign-redemptions", code, foreign))
        }
        val moved = db.inTransaction { conn ->
            val n = db.updateOn(conn, "UPDATE te_creatorcode_codes SET code = ?, twitch_name = ? WHERE id = ?", code, display, id)
            check(n == 1) { "te_creatorcode_codes id=$id not changed" }
            if (code != current.code) db.updateOn(conn, "UPDATE te_creatorcode_redemptions SET code = ? WHERE LOWER(code) = ?", code, current.code.lowercase()) else 0
        } ?: return dbError
        log(user, CreatorCodeActionType.CODE_RENAME, code, StoredText.of("creator-codes.log.before", current.code) + if (moved > 0) ", " + StoredText.of("creator-codes.log.redemptions-moved", moved.toString()) else "")
        return CreatorCodeResult(true, if (moved > 0) UiMessage("creator-codes.renamed.moved", display, moved) else UiMessage("creator-codes.renamed", display))
    }

    /**
     * Deletes only the code. Redemptions remain (a redeemer cannot redeem a second code) and pending
     * rewards are still paid at the next login of the creator.
     */
    fun delete(id: Int, user: User): CreatorCodeResult {
        val current = codeById(id) ?: return fail(UiMessage("creator-codes.error.not-found"))
        if (db.onUpdatePreparedCount("DELETE FROM te_creatorcode_codes WHERE id = ?", id) != 1) return dbError
        log(user, CreatorCodeActionType.CODE_DELETE, current.code, StoredText.of("creator-codes.log.tier-discord", current.tier.toString(), current.discordId))
        return CreatorCodeResult(true, UiMessage("creator-codes.deleted", current.twitchName))
    }

    /** Creator tier of the streamer changed → update the tier of the code. `null` = no code. */
    fun syncTier(discordId: String, tier: Int, user: User): CreatorCodeResult? {
        val current = codeByDiscord(discordId) ?: return null
        if (current.tier == tier) return null
        if (db.onUpdatePreparedCount("UPDATE te_creatorcode_codes SET tier = ? WHERE id = ?", tier, current.id) != 1) return dbError
        log(user, CreatorCodeActionType.CODE_TIER, current.code, StoredText.of("creator-codes.log.tier-change", current.tier.toString(), tier.toString()))
        return CreatorCodeResult(true, UiMessage("creator-codes.tier-synced", current.twitchName, tier.toString()))
    }

    /**
     * Discord link of the streamer changed → code and pending rewards move to the new user.
     * `null` = no code.
     */
    fun relink(oldDiscordId: String, newAccount: DiscordId, user: User): CreatorCodeResult? {
        val newDiscordId = newAccount.toString()
        val current = codeByDiscord(oldDiscordId) ?: return null
        if (!DISCORD_ID.matches(newDiscordId)) return fail(UiMessage("creator-codes.error.new-discord-id"))
        val taken = db.onQueryPrepared("SELECT code FROM te_creatorcode_codes WHERE (discord_id = ? OR creator_discord = ?) AND id <> ?", newDiscordId, "discord:$newDiscordId", current.id) { rs ->
            if (rs.next()) rs.getString(1) else null
        }
        if (taken != null) return fail(UiMessage("creator-codes.error.new-user-has-code", taken))
        val moved = db.inTransaction { conn ->
            check(db.updateOn(conn, "UPDATE te_creatorcode_codes SET discord_id = ?, creator_discord = ? WHERE id = ?", newDiscordId, "discord:$newDiscordId", current.id) == 1)
            db.updateOn(conn, "UPDATE te_creatorcode_pending SET creator_discord = ? WHERE creator_discord = ? AND claimed = 0", "discord:$newDiscordId", "discord:$oldDiscordId")
        } ?: return dbError
        log(user, CreatorCodeActionType.CODE_RELINK, current.code, StoredText.of("creator-codes.log.discord-change", oldDiscordId, newDiscordId) + if (moved > 0) ", " + StoredText.of("creator-codes.log.rewards-moved", moved.toString()) else "")
        return CreatorCodeResult(true, UiMessage("creator-codes.relinked", current.twitchName))
    }

    // ═════════════════════════════ Rewards ═════════════════════════════

    fun rewards(): List<CreatorCodeReward>? =
        db.onQuery(
            "SELECT id, tier, recipient, kind, name, amount, sort, updated_by, ${at("updated_at", "upd")} " +
                "FROM te_creatorcode_rewards ORDER BY tier, recipient, sort, id"
        ) { rs ->
            buildList {
                while (rs.next()) add(
                    CreatorCodeReward(
                        id = rs.getInt("id"), tier = rs.getInt("tier"), recipient = rs.getString("recipient"),
                        kind = rs.getString("kind"), name = rs.getString("name"), amount = rs.getInt("amount"),
                        sort = rs.getInt("sort"), updatedBy = rs.getString("updated_by"), updatedAt = rs.time("upd"),
                    )
                )
            }
        }

    private data class RewardInput(val name: String?, val amount: Int)

    /** Valid input, or the problem as [UiMessage]. */
    private fun validateReward(kind: String, rawName: String, amount: Int): Pair<RewardInput?, UiMessage?> {
        val name = rawName.trim()
        fun bad(problem: UiMessage) = null to problem
        return when (kind) {
            "item" -> when {
                !ITEM.matches(name) -> bad(UiMessage("creator-codes.error.item-name"))
                amount !in 1..MAX_AMOUNT -> bad(UiMessage("creator-codes.error.item-amount", MAX_AMOUNT))
                else -> RewardInput(name, amount) to null
            }
            "vehicle" -> when {
                !MODEL.matches(name) -> bad(UiMessage("creator-codes.error.vehicle-name"))
                amount !in 1..MAX_VEHICLES -> bad(UiMessage("creator-codes.error.vehicle-amount", MAX_VEHICLES))
                else -> RewardInput(name.lowercase(), amount) to null
            }
            "coins" -> when {
                amount !in 1..MAX_COINS -> bad(UiMessage("creator-codes.error.coins-amount", MAX_COINS))
                else -> RewardInput(null, amount) to null
            }
            else -> bad(UiMessage("creator-codes.error.kind", kind))
        }
    }

    /** The reward for the log as tokens ([StoredText]), shown later in the reader's language. */
    private fun rewardLabel(tier: Int, recipient: String, kind: String, name: String?, amount: Int) =
        StoredText.of("creator-codes.log.tier", tier.toString()) + ", " + StoredText.of(CreatorCodeRewardKinds.recipientKey(recipient)) + ": " +
            when (kind) {
                "coins" -> StoredText.of("creator-codes.reward.label.coins", amount.toString())
                "vehicle" -> StoredText.of("creator-codes.reward.label.vehicle", amount.toString(), name.orEmpty())
                else -> StoredText.of("creator-codes.reward.label.item", amount.toString(), name.orEmpty())
            }

    /** The same reward for the page, in the language of the request. */
    private fun rewardMessage(tier: Int, recipient: String, kind: String, name: String?, amount: Int) = UiMessage(
        "creator-codes.reward.label", tier.toString(), UiMessage(CreatorCodeRewardKinds.recipientKey(recipient)),
        when (kind) {
            "coins" -> UiMessage("creator-codes.reward.label.coins", amount)
            "vehicle" -> UiMessage("creator-codes.reward.label.vehicle", amount, name.orEmpty())
            else -> UiMessage("creator-codes.reward.label.item", amount, name.orEmpty())
        },
    )

    fun addReward(tier: Int, recipient: String, kind: String, name: String, amount: Int, user: User): CreatorCodeResult {
        if (tier !in TIERS) return fail(UiMessage("creator-codes.error.tier", tier.toString()))
        if (recipient !in CreatorCodeRewardKinds.RECIPIENTS) return fail(UiMessage("creator-codes.error.recipient", recipient))
        val (input, problem) = validateReward(kind, name, amount)
        if (input == null) return fail(problem ?: UiMessage("creator-codes.error.input"))
        val count = db.onQueryPrepared("SELECT COUNT(*), COALESCE(MAX(sort), 0) FROM te_creatorcode_rewards WHERE tier = ? AND recipient = ?", tier, recipient) { rs ->
            if (rs.next()) rs.getInt(1) to rs.getInt(2) else null
        } ?: return dbError
        if (count.first >= MAX_REWARDS_PER_GROUP) return fail(UiMessage("creator-codes.error.too-many", MAX_REWARDS_PER_GROUP))
        val r = db.onUpdatePreparedCount(
            "INSERT INTO te_creatorcode_rewards (tier, recipient, kind, name, amount, sort, updated_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
            tier, recipient, kind, input.name, input.amount, count.second + 1, "Panel: ${user.username}".take(120),
        )
        if (r != 1) return dbError
        log(user, CreatorCodeActionType.REWARD_CREATE, rewardLabel(tier, recipient, kind, input.name, input.amount))
        return CreatorCodeResult(true, UiMessage("creator-codes.reward.created", rewardMessage(tier, recipient, kind, input.name, input.amount)))
    }

    fun saveReward(id: Int, name: String, amount: Int, user: User): CreatorCodeResult {
        val current = rewards()?.firstOrNull { it.id == id } ?: return fail(UiMessage("creator-codes.error.reward-not-found"))
        val (input, problem) = validateReward(current.kind, name, amount)
        if (input == null) return fail(problem ?: UiMessage("creator-codes.error.input"))
        if (input.name == current.name && input.amount == current.amount) return fail(UiMessage("creator-codes.error.unchanged"))
        val r = db.onUpdatePreparedCount(
            "UPDATE te_creatorcode_rewards SET name = ?, amount = ?, updated_by = ? WHERE id = ?",
            input.name, input.amount, "Panel: ${user.username}".take(120), id,
        )
        if (r != 1) return dbError
        val before = rewardLabel(current.tier, current.recipient, current.kind, current.name, current.amount)
        val after = rewardLabel(current.tier, current.recipient, current.kind, input.name, input.amount)
        log(user, CreatorCodeActionType.REWARD_SAVE, after, StoredText.of("creator-codes.log.before-prefix") + " " + before)
        return CreatorCodeResult(true, UiMessage("creator-codes.reward.saved", rewardMessage(current.tier, current.recipient, current.kind, input.name, input.amount)))
    }

    fun deleteReward(id: Int, user: User): CreatorCodeResult {
        val current = rewards()?.firstOrNull { it.id == id } ?: return fail(UiMessage("creator-codes.error.reward-not-found"))
        if (db.onUpdatePreparedCount("DELETE FROM te_creatorcode_rewards WHERE id = ?", id) != 1) return dbError
        log(user, CreatorCodeActionType.REWARD_DELETE, rewardLabel(current.tier, current.recipient, current.kind, current.name, current.amount))
        return CreatorCodeResult(true, UiMessage("creator-codes.reward.deleted", rewardMessage(current.tier, current.recipient, current.kind, current.name, current.amount)))
    }
}
