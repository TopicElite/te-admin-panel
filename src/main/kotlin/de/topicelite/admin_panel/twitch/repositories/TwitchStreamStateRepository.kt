package de.topicelite.admin_panel.twitch.repositories

import de.topicelite.admin_panel.twitch.entities.TwitchStreamState
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Optional

interface TwitchStreamStateRepository : JpaRepository<TwitchStreamState, Long> {

    fun findByStreamer(streamer: TwitchStreamer): Optional<TwitchStreamState>

    /** Live-Rollen-Abgleich beim Start. */
    fun findByStatus(status: TwitchStreamStatus): List<TwitchStreamState>

    fun findByStatusNot(status: TwitchStreamStatus): List<TwitchStreamState>

    fun findByMessageIdLongIsNotNull(): List<TwitchStreamState>

    @Query(
        "SELECT st FROM TwitchStreamState st " +
            "LEFT JOIN FETCH st.streamer s LEFT JOIN FETCH s.user"
    )
    fun findAllWithStreamer(): List<TwitchStreamState>
}
