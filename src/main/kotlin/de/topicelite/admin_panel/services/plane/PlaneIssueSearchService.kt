package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.configs.PlaneConfig
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ticketsuche für das Feld „Plane-Tickets“ an der Deploy-Anfrage.
 *
 * Die Tickets der Deploy-Projekte liegen als Index im Speicher und werden höchstens alle
 * [INDEX_TTL_MS] neu geladen (etwa 8 Anfragen an Plane). Gesucht wird lokal.
 */
@Service
class PlaneIssueSearchService(
    private val planeConfig: PlaneConfig,
    private val planeApiService: PlaneApiService,
) {
    private val logger = LoggerFactory.getLogger(PlaneIssueSearchService::class.java)

    companion object {
        const val INDEX_TTL_MS = 3 * 60 * 1000L
        const val MIN_QUERY_LENGTH = 2
        private const val MIN_WORD_LENGTH = 4
        private const val RESOURCE_IN_TITLE_SCORE = 5
        private const val RESOURCE_WORD_SCORE = 2
        private const val SHARED_WORD_SCORE = 2
        private const val MIN_SUGGEST_SCORE = 4
        private const val MIN_SHARED_WORDS_CACHED = 2
        private val OPEN_GROUPS = setOf("backlog", "unstarted", "started")
        private val KEY_PATTERN = Regex("^([A-Za-z]+)-(\\d+)$")
        private val NUMBER_PATTERN = Regex("^#?(\\d+)$")
        private val WORD_SPLIT = Regex("[^\\p{L}\\p{N}_]+")
        private val STOPWORDS = setOf(
            "und", "oder", "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer",
            "mit", "von", "für", "fuer", "bei", "auf", "aus", "nach", "beim", "zum", "zur", "wird", "werden",
            "wurde", "wurden", "nicht", "jetzt", "neu", "neue", "neuer", "neues", "fix", "fixed", "bug",
            "gefixt", "behoben", "angepasst", "hinzugefügt", "entfernt", "geändert", "client", "server",
            "shared", "config", "html", "main", "lua", "resources", "script", "skript",
        )
    }

    data class TicketHit(
        val key: String,
        val title: String,
        val state: String,
        val open: Boolean,
        val url: String,
    )

    private data class Entry(val hit: TicketHit, val titleLower: String, val words: Set<String>)

    @Volatile private var index: List<Entry> = emptyList()
    @Volatile private var indexAt: Long = 0
    private val refreshLock = Any()
    private val refreshing = AtomicBoolean(false)

    fun search(query: String, limit: Int = 10): List<TicketHit> {
        val q = query.trim()
        if (q.length < MIN_QUERY_LENGTH) return emptyList()
        val entries = entries()

        KEY_PATTERN.matchEntire(q)?.let { m ->
            val key = "${m.groupValues[1].uppercase()}-${m.groupValues[2]}"
            entries.firstOrNull { it.hit.key == key }?.let { return listOf(it.hit) }
        }
        NUMBER_PATTERN.matchEntire(q)?.let { m ->
            val suffix = "-${m.groupValues[1]}"
            val byNumber = entries.filter { it.hit.key.endsWith(suffix) }
            if (byNumber.isNotEmpty()) return byNumber.map { it.hit }.take(limit)
        }

        val tokens = q.lowercase().split(WORD_SPLIT).filter { it.isNotBlank() }
        return entries
            .filter { e -> tokens.all { e.titleLower.contains(it) || e.hit.key.lowercase().startsWith(it) } }
            .sortedWith(compareByDescending<Entry> { it.hit.open }.thenByDescending { it.hit.key.substringAfter('-').toIntOrNull() ?: 0 })
            .take(limit)
            .map { it.hit }
    }

    /** Offene Tickets, die zu Changelog-Text oder Pfaden passen. */
    fun suggest(text: String, paths: List<String>, exclude: Set<String>, limit: Int = 3): List<TicketHit> {
        val resourceNames = paths.flatMap { resourceNamesOf(it) }.toSet()
        val textWords = words(text)
        if (resourceNames.isEmpty() && textWords.isEmpty()) return emptyList()
        return best(
            entries().asSequence().filter { it.hit.open && it.hit.key !in exclude },
            MIN_SUGGEST_SCORE, limit,
        ) { score(it, resourceNames, textWords) }
    }

    /** Ein Resource-Name aus den Pfaden im Titel zählt stark, gemeinsame Wörter schwächer. */
    private fun score(entry: Entry, resourceNames: Set<String>, textWords: Set<String>): Int {
        var score = 0
        resourceNames.forEach { r ->
            if (entry.titleLower.contains(r)) score += RESOURCE_IN_TITLE_SCORE
            else if (r.contains('_') && entry.words.contains(r.substringAfter('_'))) score += RESOURCE_WORD_SCORE
        }
        return score + textWords.count { it in entry.words } * SHARED_WORD_SCORE
    }

    /**
     * Doppelte für die Ticket-Übergabe, **ohne zu warten**: das Modal muss binnen 3 Sekunden raus.
     * Ein veralteter Index wird im Hintergrund neu geladen, diesmal gilt der vorhandene Stand.
     */
    fun suggestCached(text: String, limit: Int = 3): List<TicketHit> {
        if (System.currentTimeMillis() - indexAt >= INDEX_TTL_MS && refreshing.compareAndSet(false, true)) {
            refreshInBackground()
        }
        val textWords = words(text)
        if (textWords.isEmpty()) return emptyList()
        return best(index.asSequence().filter { it.hit.open }, MIN_SHARED_WORDS_CACHED, limit) { e ->
            textWords.count { it in e.words }
        }
    }

    private fun refreshInBackground() {
        Thread({
            try {
                entries()
            } catch (e: Exception) {
                logger.warn("Plane index not loaded in background: {}", e.message)
            } finally {
                refreshing.set(false)
            }
        }, "plane-index-refresh").apply { isDaemon = true }.start()
    }

    private fun best(candidates: Sequence<Entry>, minScore: Int, limit: Int, score: (Entry) -> Int): List<TicketHit> =
        candidates
            .map { it to score(it) }
            .filter { it.second >= minScore }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first.hit }
            .toList()

    fun findByKey(key: String): TicketHit? = entries().firstOrNull { it.hit.key == key }?.hit

    fun invalidate() {
        indexAt = 0
    }

    private fun entries(): List<Entry> {
        if (System.currentTimeMillis() - indexAt < INDEX_TTL_MS) return index
        synchronized(refreshLock) {
            if (System.currentTimeMillis() - indexAt < INDEX_TTL_MS) return index
            index = load()
            indexAt = System.currentTimeMillis()
            return index
        }
    }

    private fun load(): List<Entry> =
        planeConfig.deployProjects.flatMap { identifier ->
            try {
                loadProject(identifier)
            } catch (e: Exception) {
                logger.warn("Plane tickets from {} not loaded: {}", identifier, e.message)
                emptyList()
            }
        }

    private fun loadProject(identifier: String): List<Entry> {
        val projectId = planeApiService.resolveProjectId(identifier) ?: return emptyList()
        val states = planeApiService.projectStates(projectId).associateBy { it.id }
        return planeApiService.listIssues(projectId).map { issue ->
            val state = states[issue.state]
            Entry(
                hit = TicketHit(
                    "$identifier-${issue.sequenceId}", issue.name, state?.name.orEmpty(), isOpen(state),
                    planeApiService.issueUrl(identifier, issue.sequenceId),
                ),
                titleLower = issue.name.lowercase(),
                words = words(issue.name),
            )
        }
    }

    /** Offen = noch nicht begonnen/in Arbeit oder auf einem Schritt der Deploy-Rückmeldung vor „Live“. */
    private fun isOpen(state: PlaneApiService.StateEntry?): Boolean {
        if (state == null) return false
        val deploySteps = planeConfig.deployStates.let { setOfNotNull(it.testDone, it.deployOpen, it.deployed) }
        return state.group in OPEN_GROUPS || state.name in deploySteps
    }

    private fun words(text: String): Set<String> =
        text.lowercase().split(WORD_SPLIT)
            .filter { it.length >= MIN_WORD_LENGTH && it !in STOPWORDS && it.toIntOrNull() == null }
            .toSet()

    private fun resourceNamesOf(path: String): List<String> =
        path.split('/')
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("[") && !it.contains('.') }
            .take(1)
            .map { it.lowercase() }
            .filter { it.length >= MIN_WORD_LENGTH && it !in STOPWORDS }
}
