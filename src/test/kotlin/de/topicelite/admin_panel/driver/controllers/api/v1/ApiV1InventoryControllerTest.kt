package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.InventoryPublishPaths
import de.topicelite.admin_panel.services.deploy.DeployRoute
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthentication
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.fivem.LuaFileWriteService
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.services.fivem.SellPriceSource
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.fivem.ItemDefinitionService
import de.topicelite.admin_panel.services.fivem.ItemLuaDeployService
import de.topicelite.admin_panel.services.fivem.ShopCraftingService
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Rechte je Aktion in den Inventar-Controllern: die Scope-Regel der Kette ist die erste Sicherung, das Browser-Recht
 * und Raw-Lua werden hier geprüft — bevor ein Service etwas speichert.
 */
class ApiV1InventoryControllerTest {

    private val itemService = mock(ItemDefinitionService::class.java)
    private val shopService = mock(ShopCraftingService::class.java)
    private val luaDeploy = mock(ItemLuaDeployService::class.java)
    private val deployRequests = mock(DeployRequestService::class.java)
    private val mainConfig = MainConfig()
    private val luaFiles = mock(LuaFileWriteService::class.java)
    private val routes = mock(DeployRoutes::class.java)
    private val publishPaths = mock(InventoryPublishPaths::class.java)

    private val inventory = ApiV1InventoryController(
        itemService, mock(ItemDefinitionRepository::class.java), shopService, luaDeploy,
        mock(InventoryWorkflowService::class.java), deployRequests, routes, mock(DeployRequestRepository::class.java),
        publishPaths, mock(PanelMessages::class.java), mock(PlaneDeploySyncService::class.java),
        mock(WebUserRepository::class.java), ApiTokenRateLimiter(), mainConfig, luaFiles,
    )
    private val shops = ApiV1ShopCraftingController(
        shopService, mock(SellPriceSource::class.java), mock(ItemDefinitionRepository::class.java), mock(WebUserRepository::class.java),
    )

    private fun auth(p: WebUserPermissions, admin: Boolean = false) = ApiTokenAuthentication(ApiPrincipal(
        1, "Test", "tep_abc", 7, "TE | Test", emptySet(), LocalDateTime.of(2026, 12, 1, 0, 0), p, admin,
    ))

    private fun error(block: () -> Unit): ApiRequestException = assertFailsWith<ApiRequestException> { block() }

    private val bread = mapOf<String, Any?>("name" to "bread", "label" to "Brot")

    @Test
    fun `ohne Items-Recht wird nichts gespeichert`() {
        val e = error { inventory.createItem(auth(WebUserPermissions(canManageShops = true)), bread, MockHttpServletRequest()) }
        assertEquals("NO_PERMISSION", e.code)
        verifyNoInteractions(itemService)
    }

    @Test
    fun `Raw-Lua ohne Recht ist 403 statt still uebergangen`() {
        val e = error {
            inventory.createItem(auth(WebUserPermissions(canManageItems = true)), bread + ("rawLua" to "consume = 0"), MockHttpServletRequest())
        }
        assertEquals(403, e.status)
        assertEquals("NO_PERMISSION", e.code)
        verifyNoInteractions(itemService)
    }

    @Test
    fun `unbekannte Felder wie publishState werden abgewiesen`() {
        val e = error {
            inventory.createItem(auth(WebUserPermissions(canManageItems = true)), bread + ("publishState" to "PUBLISHED"), MockHttpServletRequest())
        }
        assertEquals("UNKNOWN_FIELD", e.code)
        verifyNoInteractions(itemService)
    }

    @Test
    fun `Generieren nur mit Arbeitsserver und nur mit Inventar-Recht`() {
        assertEquals("NOT_CONFIGURED",
            error { inventory.generateDev(auth(WebUserPermissions(canManageItems = true)), null, MockHttpServletRequest()) }.code)
        assertEquals("NO_PERMISSION",
            error { inventory.generateDev(auth(WebUserPermissions(canCreateDeployRequest = true)), null, MockHttpServletRequest()) }.code)
        verifyNoInteractions(luaDeploy)
    }

    @Test
    fun `Generieren nimmt keine Felder an`() {
        assertEquals("UNKNOWN_FIELD", error {
            inventory.generateDev(auth(WebUserPermissions(canManageItems = true)), mapOf("server" to "prod"), MockHttpServletRequest())
        }.code)
        verifyNoInteractions(luaDeploy)
    }

    private val publishShops = mapOf<String, Any?>("area" to "shops", "changelogMessage" to "Neue Preise im Ammu-Nation")

    @Test
    fun `Veroeffentlichen braucht das Recht des Bereichs`() {
        val e = error { inventory.publish(auth(WebUserPermissions(canManageItems = true)), publishShops, MockHttpServletRequest()) }
        assertEquals("NO_PERMISSION", e.code)
        verifyNoInteractions(deployRequests)
    }

    @Test
    fun `ohne TESTING keine Deploy-Anfrage`() {
        val e = error { inventory.publish(auth(WebUserPermissions(canManageShops = true)), publishShops, MockHttpServletRequest()) }
        assertEquals(409, e.status)
        assertEquals("NOTHING_TESTING", e.code)
        verifyNoInteractions(deployRequests)
        assertTrue(mockingDetails(shopService).invocations.none { it.method.name == "publishShops" })
    }

    private val dev = GameServer(key = "dev", name = "Dev", kind = GameServerKind.TEST, id = 1)
    private val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 2)

    @Test
    fun `Items auf dem Datenbank-Weg ohne weitere Dateien legen keine leere Deploy-Anfrage an`() {
        val route = DeployRoute(dev, live)
        `when`(itemService.testingItems()).thenReturn(listOf(de.topicelite.admin_panel.entities.ItemDefinition(name = "bread", label = "Brot")))
        `when`(routes.publishing()).thenReturn(route)
        `when`(publishPaths.paths(InventoryFile.ITEMS, route)).thenReturn(emptyList())
        `when`(publishPaths.itemsViaDatabase(route)).thenReturn(true)
        val publishItems = mapOf<String, Any?>("area" to "items", "changelogMessage" to "Neues Brot")
        val e = error { inventory.publish(auth(WebUserPermissions(canManageItems = true)), publishItems, MockHttpServletRequest()) }
        assertEquals(409, e.status)
        assertEquals("DATABASE_ROUTE", e.code)
        verifyNoInteractions(deployRequests)
        assertTrue(mockingDetails(itemService).invocations.none { it.method.name == "publishTesting" })
    }

    @Test
    fun `ohne Dateipfad keine Deploy-Anfrage`() {
        val route = DeployRoute(dev, live)
        `when`(shopService.testingShops()).thenReturn(listOf(ShopDefinition(shopKey = "ammu", label = "Ammu", id = 4)))
        `when`(routes.publishing()).thenReturn(route)
        `when`(publishPaths.paths(InventoryFile.SHOPS, route)).thenReturn(emptyList())
        val e = error { inventory.publish(auth(WebUserPermissions(canManageShops = true)), publishShops, MockHttpServletRequest()) }
        assertEquals("NOT_CONFIGURED", e.code)
        verifyNoInteractions(deployRequests)
        assertTrue(mockingDetails(shopService).invocations.none { it.method.name == "publishShops" })
    }

    @Test
    fun `Rumpf von publish wird streng gelesen`() {
        assertEquals("UNKNOWN_FIELD", error { inventory.parsePublish(publishShops + ("transfer" to true)) }.code)
        assertEquals("INVALID_FIELD", error { inventory.parsePublish(publishShops + ("area" to "garages")) }.code)
        assertEquals("INVALID_FIELD", error { inventory.parsePublish(publishShops - "changelogMessage") }.code)
        assertEquals("INVALID_FIELD", error { inventory.parsePublish(publishShops + ("changelogMessage" to "x".repeat(201))) }.code)
        assertEquals("INVALID_FIELD", error { inventory.parsePublish(publishShops + ("planeTickets" to listOf("kein-ticket"))) }.code)
        val ok = inventory.parsePublish(publishShops + ("changelogInternal" to true) + ("planeTickets" to listOf("scripting-255")))
        assertEquals(ApiV1InventoryController.Area.SHOPS, ok.area)
        assertEquals(setOf("SCRIPTING-255"), ok.planeTickets)
        assertTrue(ok.changelogInternal)
    }

    @Test
    fun `neues Zusatz-Lua in einer Shop-Zeile ohne Recht ist 403`() {
        val shop = ShopDefinition(shopKey = "ammu", label = "Ammu", id = 3)
        `when`(shopService.allShops()).thenReturn(listOf(shop))
        `when`(shopService.shopItems(shop)).thenReturn(listOf(ShopItem(shop = shop, itemName = "radio", price = 50)))
        val body = mapOf<String, Any?>("items" to listOf(mapOf("item" to "radio", "price" to 50, "extraLua" to "os.execute('x')")))
        val e = error { shops.updateShop(auth(WebUserPermissions(canManageShops = true)), "ammu", body, MockHttpServletRequest()) }
        assertEquals(403, e.status)
        assertTrue(mockingDetails(shopService).invocations.none { it.method.name == "saveShop" })
    }

    @Test
    fun `Crafting ohne Crafting-Recht`() {
        val e = error {
            shops.createCategory(auth(WebUserPermissions(canManageShops = true)), mapOf("catKey" to "waffen", "label" to "Waffen"), MockHttpServletRequest())
        }
        assertEquals("NO_PERMISSION", e.code)
        verifyNoInteractions(shopService)
    }
}
