package de.topicelite.admin_panel.services.fivem

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Death stage from the status document of QBCore/Qbox (`players.metadata`), where no `ems_deaths` table exists. */
class MetadataDeathStageTest {
    @Test
    fun `isdead wins over inlaststand, standing characters and other documents have no stage`() {
        assertEquals("dead", metadataDeathStage("""{"isdead":true,"inlaststand":true}"""))
        assertEquals("downed", metadataDeathStage("""{"isdead":false,"inlaststand":true,"armor":20}"""))
        assertNull(metadataDeathStage("""{"isdead":false,"inlaststand":false}"""))
        assertNull(metadataDeathStage("""{"health":200,"armor":0}"""), "ESX metadata knows neither")
        assertNull(metadataDeathStage("[]"))
        assertNull(metadataDeathStage("not json"))
        assertNull(metadataDeathStage(null))
    }
}
