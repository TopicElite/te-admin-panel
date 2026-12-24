package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import net.dv8tion.jda.api.events.GenericEvent
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.Guild
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Gateway states without network: the connector hands out mocked JDA instances, connecting runs
 * synchronously (no executor).
 */
class DiscordGatewayTest {

    private var credentials: DiscordCredentials? = null
    private val connected = mutableListOf<String>()
    private val jdaByToken = mutableMapOf<String, JDA>()
    private var readyCalls = 0

    private fun jdaWithGuild(guildId: Long): Pair<JDA, Guild> {
        val jda = mock(JDA::class.java)
        val guild = mock(Guild::class.java)
        `when`(jda.getGuildById(guildId)).thenReturn(guild)
        return jda to guild
    }

    private fun gateway(connector: JdaConnector = JdaConnector { token ->
        connected += token
        jdaByToken[token] ?: error("no JDA for $token")
    }) = DiscordGateway(
        credentials = { credentials },
        sendsToDiscordSetting = { true },
        connector = connector,
        listeners = { emptyList() },
        readyCallbacks = { listOf(object : JdaReadyCallback { override fun onJdaReady() { readyCalls++ } }) },
        executor = null,
    )

    @Test
    fun `without token the gateway is not configured and never connects`() {
        val gateway = gateway()
        gateway.reconnect()

        assertEquals(DiscordGatewayStatus.NOT_CONFIGURED, gateway.status)
        assertNull(gateway.guild())
        assertTrue(connected.isEmpty())
        val e = assertThrows<DiscordUnavailableException> { gateway.requireGuild() }
        assertEquals(DiscordGatewayStatus.NOT_CONFIGURED, e.status)
        assertNull(gateway.guildOrSkip("Test"))
    }

    @Test
    fun `with token and guild the gateway is ready and runs the ready callbacks`() {
        val (jda, guild) = jdaWithGuild(42L)
        jdaByToken["token-a"] = jda
        credentials = DiscordCredentials("token-a", 42L)

        val gateway = gateway()
        gateway.reconnect()

        assertEquals(DiscordGatewayStatus.READY, gateway.status)
        assertSame(guild, gateway.guild())
        assertSame(guild, gateway.requireGuild())
        assertTrue(gateway.isReady())
        assertEquals(1, readyCalls)
    }

    @Test
    fun `changing the token shuts the old connection down and connects anew`() {
        val (jdaA, _) = jdaWithGuild(42L)
        val (jdaB, guildB) = jdaWithGuild(42L)
        jdaByToken["token-a"] = jdaA
        jdaByToken["token-b"] = jdaB
        credentials = DiscordCredentials("token-a", 42L)
        val gateway = gateway()
        gateway.reconnect()

        credentials = DiscordCredentials("token-b", 42L)
        gateway.onSettingChanged(de.topicelite.admin_panel.settings.SettingChangedEvent(
            "discord.bot-token", de.topicelite.admin_panel.settings.Applies.RECONNECT, true))

        verify(jdaA).shutdown()
        assertSame(guildB, gateway.guild())
        assertEquals(listOf("token-a", "token-b"), connected)
        assertEquals(2, readyCalls)
    }

    @Test
    fun `clearing the token disconnects`() {
        val (jda, _) = jdaWithGuild(42L)
        jdaByToken["token-a"] = jda
        credentials = DiscordCredentials("token-a", 42L)
        val gateway = gateway()
        gateway.reconnect()

        credentials = null
        gateway.reconnect()

        verify(jda).shutdown()
        assertEquals(DiscordGatewayStatus.NOT_CONFIGURED, gateway.status)
        assertNull(gateway.guild())
    }

    @Test
    fun `unrelated settings do not reconnect`() {
        val (jda, _) = jdaWithGuild(42L)
        jdaByToken["token-a"] = jda
        credentials = DiscordCredentials("token-a", 42L)
        val gateway = gateway()
        gateway.reconnect()

        gateway.onSettingChanged(de.topicelite.admin_panel.settings.SettingChangedEvent(
            "general.panel-name", de.topicelite.admin_panel.settings.Applies.LIVE, false))

        verify(jda, never()).shutdown()
        assertEquals(1, connected.size)
    }

    @Test
    fun `a bot that is not member of the guild fails`() {
        val (jda, _) = jdaWithGuild(42L)
        jdaByToken["token-a"] = jda
        credentials = DiscordCredentials("token-a", 7L)

        val gateway = gateway()
        gateway.reconnect()

        assertEquals(DiscordGatewayStatus.FAILED, gateway.status)
        assertNotNull(gateway.failure)
        assertNull(gateway.guild())
        assertEquals(0, readyCalls)
    }

    @Test
    fun `an invalid token fails without throwing and without leaking the token`() {
        credentials = DiscordCredentials("secret-token", 42L)
        val gateway = gateway(JdaConnector { throw IllegalArgumentException("The provided token is invalid!") })

        gateway.reconnect()

        assertEquals(DiscordGatewayStatus.FAILED, gateway.status)
        assertFalse(gateway.failure!!.args.any { it.toString().contains("secret-token") })
        assertFalse(gateway.isReady())
    }

    @BelongsToModule("twitch")
    class TwitchCallback : JdaReadyCallback {
        var calls = 0
        override fun onJdaReady() { calls++ }
    }

    @Test
    fun `switching a module on runs its ready callbacks again`() {
        jdaByToken["token-a"] = jdaWithGuild(42L).first
        credentials = DiscordCredentials("token-a", 42L)
        val callback = TwitchCallback()
        val gateway = DiscordGateway(
            credentials = { credentials }, sendsToDiscordSetting = { true },
            connector = { token -> jdaByToken.getValue(token) },
            listeners = { emptyList() }, readyCallbacks = { listOf(callback) }, executor = null,
        )
        gateway.reconnect()
        assertEquals(1, callback.calls)

        gateway.onModuleToggled(ModuleToggledEvent("plane", true))
        gateway.onModuleToggled(ModuleToggledEvent("twitch", false))
        assertEquals(1, callback.calls)

        gateway.onModuleToggled(ModuleToggledEvent("twitch", true))
        assertEquals(2, callback.calls)
    }

    @Test
    fun `a gated listener gets events only while its module is on`() {
        var on = false
        val received = mutableListOf<GenericEvent>()
        val listener = ModuleGatedListener({ received += it }) { on }
        val event = mock(GenericEvent::class.java)

        listener.onEvent(event)
        on = true
        listener.onEvent(event)

        assertEquals(listOf(event), received)
    }
}
