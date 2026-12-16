package de.topicelite.admin_panel.gameschema

import org.springframework.stereotype.Component

/** One phone (lb-phone: a row of `phone_phones`): its number and the character it belongs to. */
data class GamePhone(val number: String, val owner: String)

/** Phones of the main server's game database through the mapping (entity `phone`). */
@Component
class GamePhoneRepository(private val sessions: GameSessions) {
    /** Phones whose number contains [digits], sorted by number. */
    fun searchByNumber(digits: String, limit: Int): List<GamePhone>? =
        sessions.onPrimary("Handynummer suchen") { PhoneQueries.searchByNumber(it, digits, limit) }
}

/** The queries behind [GamePhoneRepository], on any [GameSession]. */
object PhoneQueries {
    private const val P = "p"

    fun searchByNumber(s: GameSession, digits: String, limit: Int): List<GamePhone>? {
        require(digits.all(Char::isDigit)) { "Nur Ziffern" }
        val table = s.schema.table(PhoneEntity) ?: return null
        val number = s.schema.field(PhoneEntity.number, P) ?: return null
        val owner = s.schema.field(PhoneEntity.owner, P) ?: return null
        return s.sql.select(number.`as`("number"), owner.`as`("owner")).from(GameSql.table(table, P))
            .where(number.like("%$digits%")).orderBy(number).limit(limit).fetch()
            .mapNotNull { r -> GamePhone(r.textOf("number") ?: return@mapNotNull null, r.textOf("owner") ?: return@mapNotNull null) }
    }
}
