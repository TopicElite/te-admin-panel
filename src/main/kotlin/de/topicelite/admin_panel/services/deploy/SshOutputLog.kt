package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.i18n.StoredText
import org.slf4j.Logger

/**
 * Ausgabezeilen von ssh/rsync ins Anwendungslog (und damit nach Loki), auch bei Erfolg: eine SSH-Warnung
 * bei erfolgreichem Transfer (Host-Key, Post-Quanten …) stünde sonst nur kurz im Live-Protokoll.
 */
object SshOutputLog {
    // "Warning: Permanently added …", "** WARNING: connection is not using a post-quantum …",
    // "@@@@ WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED! @@@@", "rsync: [sender] link_stat … failed".
    // \b statt contains: ein Dateiname wie warning_sign.ytd soll keine Warnung sein.
    private val warningRegex = Regex("""\bwarning\b|@@@|^rsync( error)?:""", RegexOption.IGNORE_CASE)

    fun isWarning(line: String): Boolean = warningRegex.containsMatchIn(line)

    /** Eine Zeile je Log-Eintrag: journald zerlegt mehrzeilige Meldungen, der Kontext ginge sonst verloren. */
    fun log(logger: Logger, context: String, line: String) {
        if (line.isBlank()) return
        if (isWarning(line)) logger.warn("{}: {}", context, line) else logger.info("{}: {}", context, line)
    }
}

/**
 * Sammelt das Protokoll eines Transfers für `deploy_request.transfer_log`. Die Spalte ist TEXT
 * (64 KB in MariaDB), rsync --info=name1 listet aber jede Datei — ein Kleidungspaket sprengt das.
 * Deshalb stehen Warnungen und Fehler vollständig vorneweg, das übrige Protokoll wird in der Mitte
 * gekürzt (Anfang und Ende bleiben). Vollständig steht es im Anwendungslog.
 */
class TransferLogCollector(private val maxBytes: Int = 60_000) {
    private val lines = mutableListOf<String>()
    private val warnings = mutableListOf<String>()

    fun add(line: String) {
        if (line.isBlank()) return
        lines += line
        if (line.startsWith("ERROR") || SshOutputLog.isWarning(line)) warnings += line
    }

    fun render(): String {
        val head = buildString {
            if (warnings.isNotEmpty()) {
                appendLine(StoredText.of(WARNINGS_KEY, warnings.size))
                warnings.take(MAX_WARNINGS).forEach { appendLine(it) }
                if (warnings.size > MAX_WARNINGS) appendLine(StoredText.of("js.deploy.log.more", warnings.size - MAX_WARNINGS))
                appendLine()
            }
            appendLine(StoredText.of("js.deploy.log.heading"))
        }
        val budget = maxBytes - bytes(head) - TRUNCATION_NOTE_RESERVE
        if (lines.sumOf { bytes(it) } <= budget) return head + lines.joinToString("\n")

        val first = takeWithin(lines, budget / 2)
        val last = takeWithin(lines.drop(first.size).asReversed(), budget / 2).asReversed()
        val skipped = lines.size - first.size - last.size
        return head + (first + StoredText.of("js.deploy.log.shortened", skipped) + last).joinToString("\n")
    }

    private fun takeWithin(source: List<String>, budget: Int): List<String> {
        var used = 0
        return source.takeWhile { used += bytes(it); used <= budget }
    }

    private fun bytes(s: String) = s.toByteArray(Charsets.UTF_8).size + 1

    companion object {
        /**
         * Key of the first line when there were warnings — `deploy/list.html` marks the entry by it (older logs
         * start with "Warnungen"). The lines are [StoredText] tokens, shown in the reader's language.
         */
        const val WARNINGS_KEY = "js.deploy.log.warnings"
        private const val MAX_WARNINGS = 100
        /** Platz für die Zeile „… gekürzt …“. */
        private const val TRUNCATION_NOTE_RESERVE = 200
    }
}
