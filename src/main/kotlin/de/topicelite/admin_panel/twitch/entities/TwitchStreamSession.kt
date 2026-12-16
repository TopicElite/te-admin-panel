package de.topicelite.admin_panel.twitch.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Eine abgeschlossene oder laufende Stream-Session. Die **einzige** Quelle für alles Historische —
 * [TwitchStreamState] hält nur den Momentanzustand und setzt beim Offlinegehen `viewerCount` und
 * `startedAt` zurück.
 *
 * Bewusst ein Aggregat je Session statt einer Zeile je Messpunkt: bei einem 2-Minuten-Takt wären
 * das ~30 Zeilen pro Streamer und Stunde, ohne dass eine der Auswertungen die Einzelwerte braucht.
 *
 * Zuschauerzahlen lassen sich **nicht** nachträglich von Twitch holen (die Analytics-Endpunkte
 * verlangen einen Broadcaster-Token) — was hier nicht mitgeschrieben wurde, ist dauerhaft weg.
 */
@Entity
@Table(
    name = "twitch_stream_sessions",
    indexes = [Index(name = "idx_twitch_session_streamer_start", columnList = "streamer_id,startedAt")],
)
class TwitchStreamSession(

    @ManyToOne(fetch = FetchType.LAZY)
    var streamer: TwitchStreamer = TwitchStreamer(),

    /**
     * Startzeit aus Helix (`started_at`), nicht der Zeitpunkt unserer ersten Messung. Damit ist die
     * Gesamtdauer auf die Sekunde genau, auch wenn wir den Stream erst später bemerkt haben —
     * und sie dient zugleich als Identität: ein anderer `startedAt` ist ein anderer Stream.
     */
    var startedAt: LocalDateTime = utcNow(),

    /** null = läuft noch. */
    var endedAt: LocalDateTime? = null,

    /**
     * Zeitpunkt der letzten Messung. Beim Schliessen wird er zum [endedAt]: der Stream endete
     * irgendwann zwischen dieser Messung und der ersten, die ihn nicht mehr sah — die letzte
     * bestätigte Sichtung ist die belastbare Untergrenze.
     */
    var lastSeenAt: LocalDateTime = utcNow(),

    @Column(length = Length.LONG32)
    var firstTitle: String = "",
    @Column(length = Length.LONG32)
    var lastTitle: String = "",
    var lastGame: String = "",

    /**
     * Sekunden, in denen der Titel zur Whitelist passte — aufaddiert aus den Messabständen, nicht
     * aus `startedAt`/`endedAt`, weil der Titel mitten im Stream wechseln kann.
     */
    var matchedSeconds: Long = 0,

    /** Hat die Session je gepasst? Zählt für „Streams mit unserem Titel". */
    var matched: Boolean = false,

    var peakViewers: Int = 0,
    var viewerSum: Long = 0,
    var viewerSamples: Int = 0,

    var matchedPeakViewers: Int = 0,
    var matchedViewerSum: Long = 0,
    var matchedViewerSamples: Int = 0,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Laufende Sessions zählen bis zur letzten Sichtung — nie bis „jetzt". */
    val effectiveEnd: LocalDateTime get() = endedAt ?: lastSeenAt

    val running: Boolean get() = endedAt == null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TwitchStreamSession) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
