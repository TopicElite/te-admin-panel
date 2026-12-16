package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedButtonDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedImageItemDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.repositories.EmbedTemplateRepository
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.components.MessageTopLevelComponentUnion
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.SelfUser
import net.dv8tion.jda.api.entities.User
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `readPayload` ist die Rückübersetzung von `buildComponents`. Verliert sie still einen Block,
 * schreibt „Nachricht aktualisieren" die verstümmelte Fassung nach Discord — deshalb hier ein
 * Roundtrip je Blocktyp: `readContainer(build(x)) == x`.
 *
 * Und umgekehrt: Was der Builder nicht erzeugen kann (Custom-ID-Buttons wie im Ticket-Panel,
 * Section mit Button), muss `null` liefern statt halb übernommen zu werden.
 */
class EmbedBuilderServiceReadPayloadTest {

    private val botId = 111L

    private val guild: Guild = mock(Guild::class.java).also { g ->
        val jda = mock(JDA::class.java)
        val self = mock(SelfUser::class.java)
        `when`(self.idLong).thenReturn(botId)
        `when`(jda.selfUser).thenReturn(self)
        `when`(g.jda).thenReturn(jda)
    }

    private val gateway: DiscordGateway = mock(DiscordGateway::class.java).also { gw ->
        `when`(gw.requireGuild()).thenReturn(guild)
        `when`(gw.guild()).thenReturn(guild)
    }

    private val service = EmbedBuilderService(
        gateway,
        mock(EmbedTemplateRepository::class.java),
        mock(EmbedChannelPermissionService::class.java),
    )

    private fun container(payload: EmbedPayloadDto): Container =
        Container.of(service.buildComponents(payload)).withAccentColor(service.parseColor(payload.accentColor))

    private fun roundtrip(payload: EmbedPayloadDto) =
        assertEquals(payload, service.readContainer(container(payload)))

    private fun message(container: Container, authorId: Long = botId): Message {
        val author = mock(User::class.java)
        `when`(author.idLong).thenReturn(authorId)
        val msg = mock(Message::class.java)
        `when`(msg.author).thenReturn(author)
        `when`(msg.isUsingComponentsV2).thenReturn(true)
        `when`(msg.contentRaw).thenReturn("")
        `when`(msg.attachments).thenReturn(emptyList())
        `when`(msg.embeds).thenReturn(emptyList())
        `when`(msg.stickers).thenReturn(emptyList())
        `when`(msg.components).thenReturn(listOf(container as MessageTopLevelComponentUnion))
        return msg
    }

    private fun payload(vararg blocks: EmbedComponentDto, color: String = "#5865F2") =
        EmbedPayloadDto(accentColor = color, components = blocks.toList())

    @Test
    fun `Text bleibt Text`() =
        roundtrip(payload(EmbedComponentDto(type = "text", content = "## Überschrift\nZeile **fett**")))

    @Test
    fun `Separator mit Abstand und Linie`() {
        roundtrip(payload(EmbedComponentDto(type = "separator", spacing = "SMALL", divider = true)))
        roundtrip(payload(EmbedComponentDto(type = "separator", spacing = "LARGE", divider = false)))
    }

    @Test
    fun `Bildergalerie mit mehreren Bildern`() = roundtrip(
        payload(
            EmbedComponentDto(
                type = "image",
                imageItems = listOf(EmbedImageItemDto("https://example.com/a.png"), EmbedImageItemDto("https://example.com/b.png")),
            ),
        ),
    )

    @Test
    fun `Section mit Thumbnail`() = roundtrip(
        payload(EmbedComponentDto(type = "section", content = "Text neben Bild", thumbnailUrl = "https://example.com/t.png")),
    )

    @Test
    fun `Link-Buttons`() = roundtrip(
        payload(
            EmbedComponentDto(
                type = "buttons",
                buttons = listOf(EmbedButtonDto("Regelwerk", "https://example.com/regeln"), EmbedButtonDto("Forum", "https://example.com/forum")),
            ),
        ),
    )

    @Test
    fun `alle Blocktypen gemischt samt Akzentfarbe`() = roundtrip(
        payload(
            EmbedComponentDto(type = "section", content = "# Titel", thumbnailUrl = "https://example.com/t.png"),
            EmbedComponentDto(type = "separator", spacing = "SMALL", divider = true),
            EmbedComponentDto(type = "text", content = "Beschreibung"),
            EmbedComponentDto(type = "image", imageItems = listOf(EmbedImageItemDto("https://example.com/a.png"))),
            EmbedComponentDto(type = "buttons", buttons = listOf(EmbedButtonDto("Link", "https://example.com"))),
            color = "#ED4245",
        ),
    )

    @Test
    fun `Bot-eigene V2-Nachricht wird gelesen`() {
        val p = payload(EmbedComponentDto(type = "text", content = "Hallo"), color = "#57F287")
        assertEquals(p, service.readPayload(message(container(p))))
    }

    @Test
    fun `fremde Nachricht wird abgelehnt`() {
        val p = payload(EmbedComponentDto(type = "text", content = "Hallo"))
        assertNull(service.readPayload(message(container(p), authorId = 222L)))
    }

    @Test
    fun `Button mit Custom-ID wie im Ticket-Panel wird abgelehnt`() {
        val c = Container.of(TextDisplay.of("Ticket öffnen"), ActionRow.of(Button.secondary("ticket_create_1", "Support")))
        assertNull(service.readContainer(c))
    }

    @Test
    fun `Section mit Button statt Thumbnail wird abgelehnt`() {
        val c = Container.of(Section.of(Button.link("https://example.com", "Link"), TextDisplay.of("Text")))
        assertNull(service.readContainer(c))
    }
}
