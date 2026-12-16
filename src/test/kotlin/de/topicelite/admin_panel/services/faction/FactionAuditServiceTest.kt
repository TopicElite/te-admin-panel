package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAuditEntry
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.repositories.FactionAuditEntryRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.springframework.context.i18n.LocaleContextHolder
import java.time.LocalDate
import kotlin.test.assertEquals

/** The faction history is stored language-neutral and shows in the reader's language; older German rows too. */
class FactionAuditServiceTest {
    private val faction = Faction(name = "Test")
    private val entries = mutableListOf<FactionAuditEntry>()
    private val repository: FactionAuditEntryRepository = mock(FactionAuditEntryRepository::class.java).also { r ->
        `when`(r.save(any(FactionAuditEntry::class.java))).thenAnswer { inv -> inv.getArgument<FactionAuditEntry>(0).also { entries += it } }
        `when`(r.findByFactionWithUser(faction)).thenAnswer { entries.toList() }
    }
    private val service = FactionAuditService(repository, PanelMessages(PanelMessageSource()))

    @AfterEach
    fun reset() = LocaleContextHolder.resetLocaleContext()

    private fun history(language: PanelLanguage): List<FactionAuditDto> {
        LocaleContextHolder.setLocale(language.locale)
        return service.getForFaction(faction)
    }

    @Test
    fun `new rows show label, phase and date in the reader's language`() {
        service.record(faction, "status", service.value(FactionStatus.DRAFT), service.value(FactionStatus.TEST_PHASE), null)
        service.record(faction, "trialEndAt", service.format(null), service.format(LocalDate.of(2026, 12, 24)), null)

        val english = history(PanelLanguage.ENGLISH)
        assertEquals(listOf("Phase", "Trial phase (end)"), english.map { it.label })
        assertEquals(listOf("Draft", "—"), english.map { it.oldValue })
        assertEquals(listOf("Trial phase", "2026-12-24"), english.map { it.newValue })
        assertEquals("System", english.first().changedByName)

        val german = history(PanelLanguage.GERMAN)
        assertEquals(listOf("Phase", "Testphase (Ende)"), german.map { it.label })
        assertEquals(listOf("Testphase", "24.12.2026"), german.map { it.newValue })
    }

    @Test
    fun `older German rows are translated`() {
        entries += FactionAuditEntry(faction = faction, field = "status", label = "Phase", oldValue = "Aktiv", newValue = "Aufgelöst (Inaktiv)")
        entries += FactionAuditEntry(faction = faction, field = "trialEndAt", label = "Testphase (Ende)", oldValue = "—", newValue = "24.12.2026")
        entries += FactionAuditEntry(faction = faction, field = "members", label = "Mitglieder", oldValue = "A, B", newValue = "alle entlassen")

        val english = history(PanelLanguage.ENGLISH)
        assertEquals(listOf("Phase", "Trial phase (end)", "Members"), english.map { it.label })
        assertEquals(listOf("Dissolved (Inaktiv)", "2026-12-24", "all dismissed"), english.map { it.newValue })
        assertEquals("Active", english.first().oldValue)
    }
}
