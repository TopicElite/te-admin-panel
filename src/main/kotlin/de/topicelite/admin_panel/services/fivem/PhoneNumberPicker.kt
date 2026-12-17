package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.random.Random

/**
 * Picks the target number of a number change: checks a requested number or generates a free one in the format of
 * the existing numbers. Built by [FiveMPhoneNumberService].
 */
internal class PhoneNumberPicker(private val fiveMMySQLService: FiveMMySQLService) {

    /**
     * Checks a requested number or generates a free one. Deliberately **no** minimum length; the only length limit is
     * the column width.
     */
    fun choose(requestedNumber: String?): TargetNumber {
        val requested = requestedNumber?.trim().orEmpty()
        val maxLength = detectNumberCapacity()
        if (requested.isEmpty()) {
            return generateFreeNumber(detectNumberLength().coerceAtMost(maxLength))?.let { TargetNumber.Chosen(it) }
                ?: TargetNumber.Refused(UiMessage("fivem.phone-number.no-free"))
        }
        return when {
            !requested.matches(DIGITS) -> TargetNumber.Refused(UiMessage("fivem.phone-number.digits-only"))
            requested.length > maxLength ->
                TargetNumber.Refused(UiMessage("fivem.phone-number.too-long", maxLength, requested.length))
            else -> TargetNumber.Chosen(requested)
        }
    }

    sealed interface TargetNumber {
        data class Chosen(val number: String) : TargetNumber
        data class Refused(val message: UiMessage) : TargetNumber
    }

    /**
     * Most common number length in the data; LB-Phone generates all numbers by the same pattern. Applies only to
     * **automatic** assignment; a requested number may differ.
     */
    private fun detectNumberLength(): Int {
        return fiveMMySQLService.onQuery(
            "SELECT LENGTH(phone_number) AS len FROM phone_phones GROUP BY 1 ORDER BY COUNT(*) DESC LIMIT 1"
        ) { rs -> if (rs.next()) rs.getInt("len") else 0 }?.takeIf { it > 0 } ?: DEFAULT_NUMBER_LENGTH
    }

    /**
     * Width of `phone_phones.phone_number`, the hard upper limit of a requested number.
     *
     * Without it a too long input would only fail with an SQL error at the `UPDATE`, that is **after** the backup;
     * also the verification scan only sees columns up to [PhoneNumberScan.SCAN_MAX_COLUMN_WIDTH] characters. When the
     * width cannot be queried, [DEFAULT_NUMBER_LENGTH] applies, the format LB-Phone assigns anyway. This is the
     * **only** length check of a requested number.
     */
    private fun detectNumberCapacity(): Int {
        return fiveMMySQLService.onQuery(
            """
            SELECT CHARACTER_MAXIMUM_LENGTH AS len
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND TABLE_NAME = 'phone_phones'
              AND COLUMN_NAME = 'phone_number'
            """.trimIndent()
        ) { rs -> if (rs.next()) rs.getInt("len") else 0 }?.takeIf { it > 0 }
            ?: DEFAULT_NUMBER_LENGTH
    }

    /** The prefixes ([PREFIX_LENGTH] digits) found in the data, not hard-coded. */
    private fun existingPrefixes(): List<String> {
        return fiveMMySQLService.onQuery(
            "SELECT LEFT(phone_number, $PREFIX_LENGTH) AS p FROM phone_phones WHERE phone_number REGEXP '^[0-9]+$' GROUP BY 1"
        ) { rs -> buildList { while (rs.next()) rs.getString("p")?.takeIf { it.length == PREFIX_LENGTH }?.let { add(it) } } }
            ?: emptyList()
    }

    /** When in doubt "taken": better refuse than collide. */
    fun numberExists(number: String): Boolean {
        return fiveMMySQLService.onQueryPrepared(
            "SELECT 1 FROM phone_phones WHERE phone_number = ? LIMIT 1", number
        ) { rs -> rs.next() } ?: true
    }

    /** Generates a free number in the format of the data (existing prefix + random digits). */
    private fun generateFreeNumber(length: Int): String? {
        val prefixes = existingPrefixes()
        repeat(GENERATE_ATTEMPTS) {
            val prefix = prefixes.randomOrNull() ?: ""
            val remaining = length - prefix.length
            if (remaining <= 0) return null
            val candidate = prefix + (1..remaining).joinToString("") { Random.nextInt(0, 10).toString() }
            if (!numberExists(candidate)) return candidate
        }
        return null
    }

    private companion object {
        /**
         * Format of the **generated** number when none can be derived from the data (LB-Phone assigns 10 digits).
         *
         * ⚠️ Explicitly **not** for a requested number: any length is allowed there, `111` included. Only "digits only"
         * and the column width ([detectNumberCapacity]) are checked.
         */
        const val DEFAULT_NUMBER_LENGTH = 10

        /** Attempts to find a free random number before giving up. */
        const val GENERATE_ATTEMPTS = 25

        /** Length of the prefix a generated number takes from the data. */
        const val PREFIX_LENGTH = 3

        val DIGITS = Regex("^[0-9]+$")
    }
}
