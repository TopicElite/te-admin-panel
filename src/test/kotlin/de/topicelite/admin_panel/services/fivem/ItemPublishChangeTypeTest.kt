package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.PendingRemoval
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.mockito.Mockito.mock
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A deploy request with only items handed over for the first time is "New", anything else "Changed". */
class ItemPublishChangeTypeTest {
    private val items = mutableListOf<ItemDefinition>()
    private val repository = mock(ItemDefinitionRepository::class.java).also { repo ->
        Mockito.`when`(repo.findAllByPublishState(PublishState.TESTING)).thenAnswer { items.filter { it.publishState == PublishState.TESTING } }
    }
    private val removals = mock(PendingRemovalService::class.java).also {
        Mockito.`when`(it.testing(RemovalScope.ITEM)).thenReturn(emptyList())
    }
    private val service = ItemDefinitionService(repository, removals)

    @Test
    fun `only new items make the request new, and publishing marks them`() {
        items += ItemDefinition(name = "burger", publishState = PublishState.TESTING)
        assertEquals(DeployChangeType.NEW, service.testingChangeType())

        service.publishTesting()
        assertTrue(items.single().publishedOnce)

        items.single().publishState = PublishState.TESTING
        assertEquals(DeployChangeType.CHANGED, service.testingChangeType())

        items += ItemDefinition(name = "water", publishState = PublishState.TESTING)
        assertEquals(DeployChangeType.CHANGED, service.testingChangeType(), "one known item makes it a change")
    }

    @Test
    fun `only removals make the request removed, removals with new items a change`() {
        Mockito.`when`(removals.testing(RemovalScope.ITEM)).thenReturn(
            listOf(PendingRemoval(scope = RemovalScope.ITEM, entryKey = "old", publishState = PublishState.TESTING)),
        )
        assertEquals(DeployChangeType.REMOVED, service.testingChangeType())

        items += ItemDefinition(name = "burger", publishState = PublishState.TESTING)
        assertEquals(DeployChangeType.CHANGED, service.testingChangeType())
    }
}
