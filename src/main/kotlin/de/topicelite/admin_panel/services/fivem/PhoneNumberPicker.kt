package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.random.Random

/**
 * Wählt die Zielnummer eines Nummernwechsels: prüft eine Wunschnummer oder erzeugt eine freie im
 * Format des Bestands. Baut [FiveMPhoneNumberService] selbst.
 */
internal class PhoneNumberPicker(private val fiveMMySQLService: FiveMMySQLService) {

    /**
     * Wunschnummer prüfen oder eine freie erzeugen. Bewusst **keine** Mindestlänge; die einzige
     * Längengrenze ist die Spaltenbreite.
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
     * Häufigste Nummernlänge im Bestand — LB-Phone erzeugt alle Nummern nach demselben Muster.
     * Gilt nur für die **automatische** Vergabe; eine Wunschnummer darf davon abweichen.
     */
    private fun detectNumberLength(): Int {
        return fiveMMySQLService.onQuery(
            "SELECT LENGTH(phone_number) AS len FROM phone_phones GROUP BY 1 ORDER BY COUNT(*) DESC LIMIT 1"
        ) { rs -> if (rs.next()) rs.getInt("len") else 0 }?.takeIf { it > 0 } ?: DEFAULT_NUMBER_LENGTH
    }

    /**
     * Breite von `phone_phones.phone_number` — die harte Obergrenze einer Wunschnummer.
     *
     * Ohne sie liefe eine zu lange Eingabe erst beim `UPDATE` in einen SQL-Fehler, also **nach**
     * dem Backup; zusätzlich sieht der Verifikations-Scan nur Spalten bis
     * [PhoneNumberScan.SCAN_MAX_COLUMN_WIDTH] Zeichen. Lässt sich
     * die Breite nicht abfragen, gilt [DEFAULT_NUMBER_LENGTH] — dann bleibt es bei dem Format, das
     * LB-Phone ohnehin vergibt. Dies ist die **einzige** Längenprüfung der Wunschnummer.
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

    /** Die im Bestand vorkommenden Vorwahlen ([PREFIX_LENGTH] Ziffern) — nicht hartkodiert. */
    private fun existingPrefixes(): List<String> {
        return fiveMMySQLService.onQuery(
            "SELECT LEFT(phone_number, $PREFIX_LENGTH) AS p FROM phone_phones WHERE phone_number REGEXP '^[0-9]+$' GROUP BY 1"
        ) { rs -> buildList { while (rs.next()) rs.getString("p")?.takeIf { it.length == PREFIX_LENGTH }?.let { add(it) } } }
            ?: emptyList()
    }

    /** Im Zweifel „vergeben" — lieber ablehnen als kollidieren. */
    fun numberExists(number: String): Boolean {
        return fiveMMySQLService.onQueryPrepared(
            "SELECT 1 FROM phone_phones WHERE phone_number = ? LIMIT 1", number
        ) { rs -> rs.next() } ?: true
    }

    /** Erzeugt eine freie Nummer im Format des Bestands (vorhandene Vorwahl + Zufallsziffern). */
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
         * Format für die **automatisch erzeugte** Nummer, wenn sich aus dem Bestand keines ableiten
         * lässt (LB-Phone vergibt 10-stellige Nummern).
         *
         * ⚠️ Für eine **Wunschnummer** gilt es ausdrücklich **nicht**: dort ist jede Länge erlaubt,
         * `111` eingeschlossen. Geprüft werden nur „nur Ziffern" und die Spaltenbreite
         * ([detectNumberCapacity]).
         */
        const val DEFAULT_NUMBER_LENGTH = 10

        /** Versuche, eine freie Zufallsnummer zu finden, bevor aufgegeben wird. */
        const val GENERATE_ATTEMPTS = 25

        /** Länge der Vorwahl, die eine erzeugte Nummer aus dem Bestand übernimmt. */
        const val PREFIX_LENGTH = 3

        val DIGITS = Regex("^[0-9]+$")
    }
}
