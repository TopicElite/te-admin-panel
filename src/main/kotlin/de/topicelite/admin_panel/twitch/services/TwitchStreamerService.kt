package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.repositories.TwitchStreamerRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Optional

@Service
@Transactional
class TwitchStreamerService(
    private val streamerRepository: TwitchStreamerRepository,
) {

    @Transactional(readOnly = true)
    fun getAll(): List<TwitchStreamer> = streamerRepository.findAllWithUser()

    @Transactional(readOnly = true)
    fun getEnabled(): List<TwitchStreamer> = streamerRepository.findByEnabledTrue()

    @Transactional(readOnly = true)
    fun findById(id: Long): Optional<TwitchStreamer> = streamerRepository.findById(id)

    /** Für Views, die `user` anfassen — siehe Kommentar am Repository (open-in-view ist aus). */
    @Transactional(readOnly = true)
    fun findByIdWithUser(id: Long): Optional<TwitchStreamer> = streamerRepository.findByIdWithUser(id)

    @Transactional(readOnly = true)
    fun findByLogin(loginName: String): Optional<TwitchStreamer> =
        streamerRepository.findByLoginNameIgnoreCase(loginName)

    @Transactional(readOnly = true)
    fun findByUser(user: User): List<TwitchStreamer> = streamerRepository.findByUser(user)

    /** Maximal 20 Treffer — die Liste ist eine Auswahlhilfe, keine Benutzerverwaltung. */
    @Transactional(readOnly = true)
    fun searchUsers(search: String): List<User> {
        val term = search.trim()
        if (term.length < 2) return emptyList()
        return streamerRepository.searchUsers(term, PageRequest.of(0, 20))
    }

    fun save(streamer: TwitchStreamer): TwitchStreamer = streamerRepository.save(streamer)

    fun delete(streamer: TwitchStreamer) = streamerRepository.delete(streamer)
}
