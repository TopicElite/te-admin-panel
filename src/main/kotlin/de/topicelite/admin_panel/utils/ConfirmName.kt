package de.topicelite.admin_panel.utils

/**
 * Prueft den zur Bestaetigung eingetippten Namen gegen den echten.
 *
 * Warum serverseitig: die Sperre im Browser (deaktivierter Knopf, bis die Eingabe passt) ist
 * Bequemlichkeit. Wer die Route direkt aufruft — versehentlich aus einem Skript, einem alten
 * Lesezeichen oder einem doppelt abgeschickten Formular — umgeht sie muehelos. Ohne diese Pruefung
 * waere die dritte Stufe eine Attrappe.
 *
 * Gross-/Kleinschreibung und umgebende Leerzeichen werden ignoriert, mehrere Leerzeichen im Inneren
 * zaehlen als eins: das alles ist kein Schutz, sondern nur eine Huerde fuer den, der ohnehin richtig
 * liegt. Das Innere ist wichtig — ein Vorname mit Leerzeichen am Ende ("Olaf ") ergibt
 * "Olaf  Krombacher", die Seite zeigt aber nur EIN Leerzeichen (HTML fasst sie zusammen). Ohne die
 * Normalisierung war so ein Charakter nicht loeschbar. Gegenstueck im Browser: `teNormalizeConfirm`
 * in static/js/te-dialog.js.
 *
 * Identisch zur Pruefung in FiveMCharacterDeleteService, die dieselbe Aufgabe fuer das Loeschen
 * eines Charakters erledigt.
 */
object ConfirmName {

    fun matches(typed: String?, expected: String?): Boolean {
        if (expected.isNullOrBlank() || typed == null) return false
        return normalize(typed).equals(normalize(expected), ignoreCase = true)
    }

    private fun normalize(value: String): String = value.trim().replace(WHITESPACE, " ")

    private val WHITESPACE = Regex("\\s+")

    /**
     * Die Meldung landet bei FiveMCharacterDeleteService per URLEncoder in der Redirect-URL und
     * wird dort auf 400 Zeichen gekappt — sie bleibt deshalb bewusst kurz und nennt trotzdem den
     * erwarteten Namen, sonst raet der Nutzer.
     */
    fun mismatch(expected: String): String =
        "Bestätigungsname stimmt nicht überein (erwartet: \"$expected\")."
}
