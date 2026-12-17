package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.i18n.StoredText
import org.slf4j.Logger

/**
 * Output lines of ssh/rsync to the application log (and so to Loki), also on success: an SSH warning on a
 * successful transfer (host key, post-quantum …) would otherwise only show briefly in the live log.
 */
object SshOutputLog {
    // "Warning: Permanently added …", "** WARNING: connection is not using a post-quantum …",
    // "@@@@ WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED! @@@@", "rsync: [sender] link_stat … failed".
    // \b instead of contains: a file name like warning_sign.ytd is no warning.
    private val warningRegex = Regex("""\bwarning\b|@@@|^rsync( error)?:""", RegexOption.IGNORE_CASE)

    fun isWarning(line: String): Boolean = warningRegex.containsMatchIn(line)

    /** One line per log entry: journald splits multi-line messages, which would lose the context. */
    fun log(logger: Logger, context: String, line: String) {
        if (line.isBlank()) return
        if (isWarning(line)) logger.warn("{}: {}", context, line) else logger.info("{}: {}", context, line)
    }
}

/**
 * Collects a transfer's log for `deploy_request.transfer_log`. The column is TEXT (64 KB in MariaDB), but
 * rsync --info=name1 lists every file, and a clothing pack exceeds that. So warnings and errors come first
 * in full, the rest is shortened in the middle (start and end stay). The full log is in the application log.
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
        /** Room for the "… shortened …" line. */
        private const val TRUNCATION_NOTE_RESERVE = 200
    }
}
