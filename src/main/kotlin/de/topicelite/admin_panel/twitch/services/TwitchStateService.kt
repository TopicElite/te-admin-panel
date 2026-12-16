package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.twitch.entities.TwitchStreamState
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import de.topicelite.admin_panel.twitch.repositories.TwitchStreamStateRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Kapselt sämtliche Schreibzugriffe auf den Stream-Zustand. Bewusst als eigener Bean:
 * [TwitchNotifyService] ruft die Methoden aus JDA-Callbacks heraus auf — also aus einem fremden
 * Thread ohne laufende Transaktion. Ein Self-Invocation-Aufruf innerhalb desselben Beans würde
 * am Proxy vorbeilaufen und wäre nicht transaktional.
 */
@Service
@Transactional
class TwitchStateService(
    private val stateRepository: TwitchStreamStateRepository,
) {

    fun getOrCreate(streamer: TwitchStreamer): TwitchStreamState =
        stateRepository.findByStreamer(streamer)
            .orElseGet { stateRepository.save(TwitchStreamState(streamer = streamer)) }

    @Transactional(readOnly = true)
    fun findAllWithStreamer(): List<TwitchStreamState> = stateRepository.findAllWithStreamer()

    @Transactional(readOnly = true)
    fun findPosted(): List<TwitchStreamState> =
        stateRepository.findByStatus(TwitchStreamStatus.LIVE_POSTED)

    fun deleteFor(streamer: TwitchStreamer) {
        stateRepository.findByStreamer(streamer).ifPresent { stateRepository.delete(it) }
    }

    /** Erster Post einer Session bzw. Repost nach Titel-Korrektur. */
    fun applyPosted(
        stateId: Long,
        messageIdLong: Long,
        channelIdLong: Long,
        snapshot: TwitchStreamSnapshot,
        markPinged: Boolean,
    ) = update(stateId) { state ->
        state.status = TwitchStreamStatus.LIVE_POSTED
        state.messageIdLong = messageIdLong
        state.channelIdLong = channelIdLong
        if (markPinged && state.pingedAt == null) state.pingedAt = utcNow()
        state.applySnapshot(snapshot)
    }

    fun applyEdited(stateId: Long, snapshot: TwitchStreamSnapshot) = update(stateId) { state ->
        state.status = TwitchStreamStatus.LIVE_POSTED
        state.applySnapshot(snapshot)
    }

    /** Live, aber Titel passt nicht — Nachricht ist weg, die Session (und damit `pingedAt`) bleibt. */
    fun applySuppressed(stateId: Long, snapshot: TwitchStreamSnapshot) = update(stateId) { state ->
        state.status = TwitchStreamStatus.LIVE_SUPPRESSED
        state.messageIdLong = null
        state.channelIdLong = null
        state.applySnapshot(snapshot)
    }

    /** Session zu Ende: Nachrichtenbezug und Ping-Sperre werden zurückgesetzt. */
    fun applyOffline(stateId: Long) = update(stateId) { state ->
        state.status = TwitchStreamStatus.OFFLINE
        state.messageIdLong = null
        state.channelIdLong = null
        state.pingedAt = null
        state.viewerCount = 0
        state.startedAt = null
        state.lastUpdatedAt = utcNow()
    }

    /** Nachricht existiert nicht mehr (manuell gelöscht) — Bezug lösen, damit neu gepostet wird. */
    fun clearMessageReference(stateId: Long) = update(stateId) { state ->
        state.messageIdLong = null
        state.channelIdLong = null
    }

    private fun update(stateId: Long, block: (TwitchStreamState) -> Unit) {
        val state = stateRepository.findById(stateId).orElse(null) ?: return
        block(state)
        stateRepository.save(state)
    }

    private fun TwitchStreamState.applySnapshot(snapshot: TwitchStreamSnapshot) {
        currentTitle = snapshot.title
        currentGame = snapshot.gameName
        viewerCount = snapshot.viewerCount
        thumbnailUrl = snapshot.thumbnailUrl
        startedAt = snapshot.startedAt ?: startedAt
        lastUpdatedAt = utcNow()
    }
}
