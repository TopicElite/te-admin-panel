package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.login.PanelOwners
import org.mockito.Mockito.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.ObjectProvider
import org.springframework.mock.env.MockEnvironment
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** States, dependencies, rights and landing page of the setup guide, with steps of its own. */
class SetupGuideTest {

    private class FakeStep(
        override val key: String,
        override val order: Int,
        var state: StepStatus = StepStatus.open(),
        override val requires: Set<String> = emptySet(),
        override val module: String? = null,
        override val ownerOnly: Boolean = false,
        var applicable: Boolean = true,
    ) : SetupGuideStep {
        override val docsLink = "/docs/admin#einrichtung-$key"
        override val fragment = "settings/guide-steps :: $key"
        override fun applies() = applicable
        override fun status() = state
    }

    private class FakeMemory : SetupGuideMemory {
        var skippedKeys = setOf<String>()
        var hiddenFlag = false
        override fun skipped() = skippedKeys
        override fun setSkipped(keys: Set<String>, actor: String) { skippedKeys = keys }
        override fun hidden() = hiddenFlag
        override fun setHidden(hidden: Boolean, actor: String) { hiddenFlag = hidden }
    }

    private val env = MockEnvironment()
    private val moduleService: ModuleService = mock(ModuleService::class.java)
    private val memory = FakeMemory()

    private val bot = FakeStep("bot", 30)
    private val roles = FakeStep("roles", 40, requires = setOf("bot"))
    private val modules = FakeStep("modules", 20)
    private val twitch = FakeStep("twitch", 70, module = "twitch")
    private val team = FakeStep("team", 80, ownerOnly = true)
    private val guide = SetupGuide(listOf(team, roles, bot, twitch, modules), moduleService, memory)

    private val owner = webUser(OWNER_ID)
    private val admin = webUser(ADMIN_ID, granted = true)
    private val member = webUser(MEMBER_ID)

    @BeforeTest
    fun setUp() {
        env.setProperty(PanelOwners.PROPERTY, "$OWNER_ID")
        PanelOwners.install(PanelOwners(env))
        `when`(moduleService.isEnabled(anyString())).thenReturn(true)
    }

    @AfterTest
    fun tearDown() = PanelOwners.install(null)

    private fun state(key: String) = guide.progress().find(key)!!.state

    @Test
    fun `steps come in their order, numbered from one`() {
        val entries = guide.progress().entries
        assertEquals(listOf("modules", "bot", "roles", "twitch", "team"), entries.map { it.step.key })
        assertEquals(listOf(1, 2, 3, 4, 5), entries.map { it.position })
    }

    @Test
    fun `a step of a switched-off module and a step that does not apply disappear`() {
        `when`(moduleService.isEnabled("twitch")).thenReturn(false)
        bot.applicable = false

        val keys = guide.progress().entries.map { it.step.key }

        assertEquals(listOf("modules", "roles", "team"), keys)
    }

    @Test
    fun `a step waits for the steps it requires`() {
        assertEquals(StepState.WAITING, state("roles"))
        assertEquals(UiMessage("guide.status.waiting", listOf(UiMessage("guide.step.bot"))), guide.progress().find("roles")!!.status.detail)

        bot.state = StepStatus.done()
        assertEquals(StepState.OPEN, state("roles"))
    }

    @Test
    fun `a skipped requirement still blocks, a skipped step stays skipped until it is done`() {
        memory.skippedKeys = setOf("bot", "roles")
        assertEquals(StepState.SKIPPED, state("bot"))
        assertEquals(StepState.SKIPPED, state("roles"))

        bot.state = StepStatus.done()
        roles.state = StepStatus.done()
        assertEquals(StepState.DONE, state("roles"), "done wins over skipped")
    }

    @Test
    fun `a failing step shows a problem instead of breaking the guide`() {
        val broken = object : SetupGuideStep by FakeStep("broken", 10) {
            override fun status(): StepStatus = error("database down")
        }
        val withBroken = SetupGuide(listOf(broken, modules), moduleService, memory)

        assertEquals(StepState.PROBLEM, withBroken.progress().find("broken")!!.state)
    }

    @Test
    fun `progress counts done and skipped and names the next step`() {
        modules.state = StepStatus.done()
        memory.skippedKeys = setOf("bot")
        val progress = guide.progress()

        assertEquals(5, progress.total)
        assertEquals(1, progress.done)
        assertEquals(1, progress.skipped)
        assertEquals(3, progress.unsettled)
        assertEquals("roles", progress.next!!.step.key)
        assertEquals("bot", progress.before("roles")!!.step.key)
        assertEquals("twitch", progress.after("roles")!!.step.key)
        assertNull(progress.after("team"))
    }

    @Test
    fun `the register rejects duplicate keys and requirements on later steps`() {
        assertFailsWith<IllegalArgumentException> { SetupGuide(listOf(FakeStep("a", 1), FakeStep("a", 2)), moduleService, memory) }
        assertFailsWith<IllegalArgumentException> {
            SetupGuide(listOf(FakeStep("a", 1, requires = setOf("b")), FakeStep("b", 2)), moduleService, memory)
        }
        assertFailsWith<IllegalArgumentException> { SetupGuide(listOf(FakeStep("Bad Key", 1)), moduleService, memory) }
    }

    @Test
    fun `admins cannot skip or change owner-only steps, owners can`() {
        assertFalse(guide.mayChange(team, admin))
        assertFalse(guide.skip("team", admin))
        assertEquals(StepState.OPEN, state("team"))

        assertTrue(guide.mayChange(bot, admin))
        assertTrue(guide.skip("team", owner))
        assertEquals(StepState.SKIPPED, state("team"))

        guide.resume("team", owner)
        assertEquals(StepState.OPEN, state("team"))
    }

    @Test
    fun `members without admin right change nothing`() {
        assertFalse(guide.mayChange(bot, member))
        assertFalse(guide.skip("bot", member))
        assertNull(guide.dashboardCard(member))
    }

    @Test
    fun `the owner lands on the guide only while nothing is set up`() {
        assertEquals(SetupGuide.PATH, guide.landingPageAfterLogin(owner))
        assertNull(guide.landingPageAfterLogin(admin), "admins land on the dashboard")

        modules.state = StepStatus.done()
        assertNull(guide.landingPageAfterLogin(owner))
    }

    @Test
    fun `a step the first-run setup settles does not keep the owner from the guide`() {
        val appearance = object : SetupGuideStep by FakeStep("appearance", 10, StepStatus.done()) {
            override val settledBySetup = true
        }
        val withAppearance = SetupGuide(listOf(appearance, modules, bot), moduleService, memory)
        assertEquals(SetupGuide.PATH, withAppearance.landingPageAfterLogin(owner), "language and time zone came from /setup")

        bot.state = StepStatus.done()
        assertNull(withAppearance.landingPageAfterLogin(owner))
    }

    @Test
    fun `a skipped step or a hidden guide also counts as set up`() {
        memory.skippedKeys = setOf("modules")
        assertNull(guide.landingPageAfterLogin(owner))

        memory.skippedKeys = emptySet()
        guide.setHidden(true, owner)
        assertNull(guide.landingPageAfterLogin(owner))
    }

    @Test
    fun `the dashboard card shows while something is open and the guide is not hidden`() {
        assertEquals(5, guide.dashboardCard(admin)!!.total)

        guide.setHidden(true, admin)
        assertNull(guide.dashboardCard(admin))

        guide.setHidden(false, admin)
        listOf(modules, bot, roles, twitch, team).forEach { it.state = StepStatus.done() }
        assertNull(guide.dashboardCard(owner))
    }

    @Test
    fun `forms return to a registered step only, and only from redirects into the settings`() {
        @Suppress("UNCHECKED_CAST")
        val provider = mock(ObjectProvider::class.java) as ObjectProvider<SetupGuide>
        `when`(provider.getObject()).thenReturn(guide)
        val back = SetupGuideReturn(provider)

        assertEquals("redirect:/settings/guide/bot", back.target("redirect:/settings/discord", "bot"))
        assertEquals("redirect:/settings/guide/twitch", back.target("redirect:/settings/servers/live", "twitch"))
        assertNull(back.target("redirect:/settings/discord", "https://evil.example"))
        assertNull(back.target("redirect:/settings/discord", null))
        assertNull(back.target("redirect:/dashboard?NoPermission", "bot"))
        assertNull(back.target("settings/server", "bot"), "a page rendered with errors stays")
    }

    private fun webUser(discordId: Long, granted: Boolean = false) =
        WebUser(user = User(username = "u$discordId", discordIdLong = discordId), administratorGranted = granted)

    private companion object {
        const val OWNER_ID = 111111111111111111L
        const val ADMIN_ID = 222222222222222222L
        const val MEMBER_ID = 333333333333333333L
    }
}
