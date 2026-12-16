package de.topicelite.admin_panel.gameschema

import org.jooq.Field
import org.jooq.Record
import org.jooq.Table
import org.jooq.impl.DSL

/**
 * Character slots per player (`characterSlots` of the mapping) on any [GameSession]; `FiveMCharSlotService` uses
 * them on the main server, the tests on their own. The license sits in the column with or without `license:`
 * (esx_multicharacter without, ZSX_Multicharacter with): read are both spellings, a new row takes the spelling the
 * table already uses (empty table: `license:<hash>`).
 */
object CharacterSlotQueries {
    /** Slots on this server: several characters possible and the slot table mapped. */
    fun available(schema: GameSchema): Boolean =
        schema.characterIdFormat.multiCharacter && fields(schema) != null

    /** Highest amount of the [hashes]; `null` without a row (the resource uses its default) or without the mapping. */
    fun get(s: GameSession, hashes: Collection<String>): Int? {
        val (table, license, amount) = fields(s.schema) ?: return null
        val forms = hashes.distinct().flatMap(LicenseIds::forms)
        if (forms.isEmpty()) return null
        return s.sql.select(DSL.max(amount)).from(table).where(license.`in`(forms)).fetchOne()?.value1()
    }

    /** Sets [amount] for one license hash: changes existing rows (both spellings), else adds one. `false` without the mapping. */
    fun set(s: GameSession, hash: String, amount: Int): Boolean {
        val (table, license, amountField) = fields(s.schema) ?: return false
        val updated = s.sql.update(table).set(amountField, amount).where(license.`in`(LicenseIds.forms(hash))).execute()
        if (updated == 0) {
            val bare = s.sql.selectCount().from(table).where(license.notLike(LicenseIds.PREFIX + "%")).fetchOne(0, Int::class.java) ?: 0
            val prefixed = s.sql.selectCount().from(table).where(license.like(LicenseIds.PREFIX + "%")).fetchOne(0, Int::class.java) ?: 0
            val value = if (bare > prefixed) hash else LicenseIds.PREFIX + hash
            s.sql.insertInto(table).columns(license, amountField).values(value, amount).execute()
        }
        return true
    }

    private data class SlotFields(val table: Table<Record>, val license: Field<String>, val amount: Field<Int>)

    private fun fields(schema: GameSchema): SlotFields? {
        val table = schema.table(CharacterSlotsEntity) ?: return null
        val license = schema.resolve(CharacterSlotsEntity.license)?.takeIf { it.json == null } ?: return null
        val amount = schema.resolve(CharacterSlotsEntity.amount)?.takeIf { it.json == null } ?: return null
        return SlotFields(
            GameSql.table(table),
            DSL.field(DSL.name(license.column.name), String::class.java),
            DSL.field(DSL.name(amount.column.name), Int::class.javaObjectType),
        )
    }
}
