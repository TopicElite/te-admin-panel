package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Bindings and the form of the settings page, without database and network. */
class DiscordBindingServiceTest {

    private val roleRepository = mock(DiscordRoleBindingRepository::class.java)
    private val channelRepository = mock(DiscordChannelBindingRepository::class.java)
    private val auditRepository = mock(PanelAuditEntryRepository::class.java)
    private val gateway = mock(DiscordGateway::class.java)
    private val moduleService = mock(ModuleService::class.java)
    private val published = mutableListOf<Any>()
    private val service = DiscordBindingService(roleRepository, channelRepository, auditRepository, gateway) { published += it }

    private fun bind(purpose: RoleBindingPurpose, vararg roleIds: Long) {
        `when`(roleRepository.findAll()).thenReturn(roleIds.map { DiscordRoleBinding(purpose, it) })
        `when`(roleRepository.findAllByPurpose(purpose)).thenReturn(roleIds.map { DiscordRoleBinding(purpose, it) })
    }

    private fun bind(event: ChannelBindingEvent, vararg channelIds: Long) {
        `when`(channelRepository.findAll()).thenReturn(channelIds.map { DiscordChannelBinding(event, it) })
    }

    private fun role(id: Long, name: String = "Role $id", position: Int = 1): Role = mock(Role::class.java).also {
        `when`(it.idLong).thenReturn(id)
        `when`(it.name).thenReturn(name)
        `when`(it.positionRaw).thenReturn(position)
    }

    private fun textChannel(id: Long): TextChannel = mock(TextChannel::class.java).also {
        `when`(it.idLong).thenReturn(id)
        `when`(it.name).thenReturn("channel-$id")
    }

    private fun connectedGuild(roles: List<Role> = emptyList(), textChannels: List<TextChannel> = emptyList()): Guild {
        val guild = mock(Guild::class.java)
        `when`(guild.roles).thenReturn(roles)
        `when`(guild.textChannels).thenReturn(textChannels)
        `when`(gateway.guild()).thenReturn(guild)
        return guild
    }

    @Test
    fun `any of the team roles counts as team`() {
        bind(RoleBindingPurpose.TEAM, 10, 20)

        assertTrue(service.isTeam(listOf(1L, 20L)))
        assertFalse(service.isTeam(listOf(1L)))
        assertEquals(setOf(20L), service.teamRolesOf(listOf(1L, 20L)))
    }

    @Test
    fun `unbound purposes and events give nothing`() {
        val member = mock(Member::class.java)
        val held = listOf(role(10))
        `when`(member.roles).thenReturn(held)

        assertFalse(service.isTeam(member))
        assertFalse(service.isTeam(null as Member?))
        assertFalse(service.isBound(RoleBindingPurpose.WHITELISTED))
        assertEquals("", service.mention(RoleBindingPurpose.TEAM_PING))
        assertNull(service.channel(ChannelBindingEvent.USER_BANNED))
        assertNull(service.textChannel(ChannelBindingEvent.USER_BANNED))
    }

    @Test
    fun `player roles follow their purpose`() {
        bind(RoleBindingPurpose.STREAMER, 30)

        assertEquals(mutableSetOf(DiscordUserRoles.STREAMER), service.userRolesOf(listOf(30L, 31L)))
        assertEquals(DiscordUserRoles.STREAMER, service.userRoleFor(30))
        assertNull(service.userRoleFor(31))
    }

    @Test
    fun `channels resolve only with a bot and only while they exist`() {
        bind(ChannelBindingEvent.USER_BANNED, 50)
        assertNull(service.textChannel(ChannelBindingEvent.USER_BANNED))

        val guild = connectedGuild()
        assertNull(service.textChannel(ChannelBindingEvent.USER_BANNED))

        val channel = textChannel(50)
        `when`(guild.getTextChannelById(50L)).thenReturn(channel)
        assertSame(channel, service.textChannel(ChannelBindingEvent.USER_BANNED))
    }

    @Test
    fun `system channels exclude the changelog`() {
        `when`(channelRepository.findAll()).thenReturn(listOf(
            DiscordChannelBinding(ChannelBindingEvent.CHANGELOG, 60),
            DiscordChannelBinding(ChannelBindingEvent.USER_WARNED, 61),
        ))

        assertEquals(setOf(61L), service.systemChannelIds())
    }

    @Test
    fun `replace changes the snapshot at once and reports only changed purposes`() {
        bind(RoleBindingPurpose.TEAM, 10)

        assertTrue(service.replace(
            roles = mapOf(RoleBindingPurpose.TEAM to listOf(10L), RoleBindingPurpose.STREAMER to listOf(30L, 31L)),
            channels = mapOf(ChannelBindingEvent.CHANGELOG to listOf(60L)),
            actor = "Admin",
        ))

        assertEquals(setOf(10L), service.roles(RoleBindingPurpose.TEAM))
        assertEquals(setOf(30L), service.roles(RoleBindingPurpose.STREAMER), "single-role purpose keeps one role")
        assertEquals(60L, service.channel(ChannelBindingEvent.CHANGELOG))
        assertEquals(listOf<Any>(RoleBindingsChangedEvent(setOf(RoleBindingPurpose.STREAMER))), published)

        assertFalse(service.replace(mapOf(RoleBindingPurpose.TEAM to listOf(10L)), emptyMap(), "Admin"))
    }

    // ── Form ─────────────────────────────────────────────────────────────────

    private val form = DiscordBindingForm(gateway, service, moduleService)

    private fun allModulesExcept(vararg off: String) {
        ModuleRegistry.modules.forEach { `when`(moduleService.isEnabled(it.key)).thenReturn(it.key !in off) }
    }

    @Test
    fun `without a bot there are no dropdowns and nothing is stored`() {
        allModulesExcept()

        assertTrue(form.sections().isEmpty())
        assertNotNull(form.save(mapOf("role.TEAM" to listOf("10")), "Admin"))
        assertTrue(published.isEmpty())
    }

    @Test
    fun `dropdowns list roles by position and keep a deleted bound role visible`() {
        allModulesExcept()
        bind(RoleBindingPurpose.TEAM, 10, 99)
        val roles = listOf(role(10, "Support", 1), role(11, "Lead", 5))
        connectedGuild(roles)

        val team = form.sections().flatMap { it.rows }.single { it.field == "role.TEAM" }

        assertEquals(listOf(99L, 11L, 10L), team.options.map { it.id })
        assertEquals(setOf(99L, 10L), team.options.filter { it.selected }.map { it.id }.toSet())
        assertTrue(team.multiple)
    }

    @Test
    fun `save ignores unknown ids, clears missing fields and leaves switched-off modules alone`() {
        allModulesExcept(PanelModules.SANCTIONS.key)
        `when`(channelRepository.findAll()).thenReturn(listOf(
            DiscordChannelBinding(ChannelBindingEvent.USER_BANNED, 50),
            DiscordChannelBinding(ChannelBindingEvent.CHANNEL_ORDER_AUDIT, 51),
        ))
        val roles = listOf(role(10))
        val channels = listOf(textChannel(52))
        connectedGuild(roles, channels)

        assertNull(form.save(
            mapOf("role.TEAM" to listOf("10", "12345", "abc"), "channel.CHANGELOG" to listOf("52")), "Admin",
        ))

        assertEquals(setOf(10L), service.roles(RoleBindingPurpose.TEAM))
        assertEquals(52L, service.channel(ChannelBindingEvent.CHANGELOG))
        assertNull(service.channel(ChannelBindingEvent.CHANNEL_ORDER_AUDIT), "visible but not submitted")
        assertEquals(50L, service.channel(ChannelBindingEvent.USER_BANNED), "hidden, must survive")
    }
}
