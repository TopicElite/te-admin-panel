package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.services.fivem.LuaFileWriteService
import de.topicelite.admin_panel.services.fivem.PendingRemovalService
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Test-server generation of the garage config: builds `te_garage/config/garages.lua` (including drafts)
 * and writes it to the **test** server via [LuaFileWriteService]. Test → live then goes through the
 * regular deploy request / transfer flow.
 *
 * Separate from `ItemLuaDeployService` on purpose: the inventory is generated as one unit, the garages
 * are a standalone file with their own publish state. A shared "generate" button would push all item
 * drafts to the test server on every garage click.
 */
@Service
class GarageLuaDeployService(
    private val garageConfig: GarageConfig,
    private val generator: GarageLuaGenerator,
    private val luaFileWriteService: LuaFileWriteService,
    private val garageRepository: GarageDefinitionRepository,
    private val pendingRemovalService: PendingRemovalService,
) {
    private val logger = LoggerFactory.getLogger(GarageLuaDeployService::class.java)

    data class DevWriteResult(val written: Boolean, val message: UiMessage)

    /**
     * Generates `garages.lua` (including drafts) and writes it to the test server. Returns a result with a
     * message; throws only `IllegalArgumentException` when the generator rejects a value (not a number),
     * in which case nothing is written. On success moves all DRAFT entries and pending removals to TESTING.
     */
    @Transactional
    fun regenerateDev(): DevWriteResult {
        val target = luaFileWriteService.target()
            ?: return DevWriteResult(false, UiMessage("garages.generate.no-target"))

        val garages = garageRepository.findAll()
        val lua = generator.generateGarages(garages, includeDrafts = true)

        return try {
            luaFileWriteService.write(target, garageConfig.garagesRelativePath, lua)
            val drafts = garages.filter { it.publishState == PublishState.DRAFT }
            drafts.forEach { it.publishState = PublishState.TESTING }
            garageRepository.saveAll(drafts)
            pendingRemovalService.markTesting(setOf(RemovalScope.GARAGE))
            logger.info(
                "Garage Lua written ({} garages, {} of them new in testing) → {}: {}",
                garages.size, drafts.size, target.name, garageConfig.garagesRelativePath,
            )
            DevWriteResult(true, UiMessage("garages.generate.written", target.name, garages.size))
        } catch (e: Exception) {
            logger.error("Writing the garage Lua failed: {}", e.message, e)
            DevWriteResult(false, UiMessage("garages.generate.failed", e.message.orEmpty()))
        }
    }
}
