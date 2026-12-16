package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserBanRepository
import de.topicelite.admin_panel.repositories.UserDiscordSanctionRepository
import de.topicelite.admin_panel.repositories.UserNoteRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.UserTempBanRepository
import de.topicelite.admin_panel.repositories.UserWarnRepository
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Optional
import kotlin.test.assertEquals

/** Why the undo keeps a row is stored as a token, so the protocol reads in every language (scenario find P-001). */
class ImportUndoKeptTest {

    @Test
    fun `a player who joined since the import is kept, in the reader's language`() {
        val players = mock(FiveMUserRepository::class.java)
        val player = FiveMUser(user = User(username = "Devon"), lastJoin = utcNow())
        `when`(players.findById(7L)).thenReturn(Optional.of(player))
        val undo = ImportUndo(
            mock(UserRepository::class.java), players, mock(UserBanRepository::class.java), mock(UserTempBanRepository::class.java),
            mock(UserWarnRepository::class.java), mock(UserNoteRepository::class.java),
            mock(UserDiscordSanctionRepository::class.java), mock(EntityManager::class.java),
        )

        val kept = undo.undo(ImportEntry(kind = ImportEntityKind.FIVEM_USER, entityId = 7)).kept
        val messages = PanelMessages(PanelMessageSource())
        fun read(locale: java.util.Locale) = StoredText.resolve(kept) { messages.get(it, locale) }
        assertEquals("Kept: player data of Devon, was on the server since the import.", read(PanelLanguage.ENGLISH.locale))
        assertEquals("Behalten: Spielerdaten von Devon, war seit dem Import auf dem Server.", read(PanelLanguage.GERMAN.locale))
    }
}
