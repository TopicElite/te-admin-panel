package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.entities.VoiceSupportParticipant
import de.topicelite.admin_panel.discord.repositories.TemporaryVoiceChannelRepository
import de.topicelite.admin_panel.discord.repositories.VoiceSupportParticipantRepository
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService
import de.topicelite.admin_panel.discord.services.VoiceChannelService
import de.topicelite.admin_panel.services.database.WebUserService
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Service

@BelongsToModule("voice-support")
@Service
class VoiceChannelListener(
    private val voiceChannelService: VoiceChannelService,
    private val temporaryVoiceChannelRepository: TemporaryVoiceChannelRepository,
    private val voiceSupportParticipantRepository: VoiceSupportParticipantRepository,
    private val webUserService: WebUserService,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val supportRatingDiscordService: SupportRatingDiscordService,
): ListenerAdapter() {

    private fun trackJoin(channelIdLong: Long, member: Member) {
        if (temporaryVoiceChannelRepository.findByChannelId(channelIdLong) == null) return
        // Team-Rolle zählt auch ohne Panel-Konto
        val isSupp = discordBindingService.isTeam(member)
                  || webUserService.isActiveSupporter(member.discordId)
        val existing = voiceSupportParticipantRepository.findByChannelIdLongAndDiscordIdLong(channelIdLong, member.idLong)
        if (existing.isPresent) {
            existing.get().leftAt = null
            voiceSupportParticipantRepository.save(existing.get())
        } else {
            voiceSupportParticipantRepository.save(
                VoiceSupportParticipant(
                    channelIdLong = channelIdLong,
                    discordIdLong = member.idLong,
                    isSupporter = isSupp,
                    joinedAt = utcNow()
                )
            )
        }
    }

    private fun trackLeave(channelIdLong: Long, member: Member) {
        voiceSupportParticipantRepository.findByChannelIdLongAndDiscordIdLong(channelIdLong, member.idLong)
            .ifPresent {
                it.leftAt = utcNow()
                voiceSupportParticipantRepository.save(it)
            }
    }

    /**
     * Muss VOR dem `VoiceChannelService`-Aufruf gelesen werden: wird der Kanal durch das Verlassen
     * leer, löscht der Service die `temporary_voice_channel`-Zeile — danach ist nicht mehr
     * erkennbar, ob es ein Support- oder ein Analyse-Kanal war.
     */
    private fun isSupportChannel(channelIdLong: Long): Boolean =
        temporaryVoiceChannelRepository.findByChannelId(channelIdLong)?.isSupportChannel == true

    override fun onGuildVoiceUpdate(event: GuildVoiceUpdateEvent) {
        if (!discordGateway.sendsToDiscord()) return

        val leftChannelId = event.channelLeft?.idLong
        val leftSupport = leftChannelId != null && isSupportChannel(leftChannelId)

        if (event.channelJoined != null && event.channelLeft != null) {
            voiceChannelService.discordUserMoveChannel(event)
            event.channelLeft?.let { trackLeave(it.idLong, event.member) }
            event.channelJoined?.let { trackJoin(it.idLong, event.member) }
            if (leftSupport) supportRatingDiscordService.requestRating(leftChannelId, event.member)
            return
        }

        if (event.channelLeft != null) {
            voiceChannelService.discordUserLeftChannel(event)
            event.channelLeft?.let { trackLeave(it.idLong, event.member) }
            if (leftSupport) supportRatingDiscordService.requestRating(leftChannelId, event.member)
            return
        }

        if (event.channelJoined != null) {
            voiceChannelService.discordUserJoinedChannel(event)
            event.channelJoined?.let { trackJoin(it.idLong, event.member) }
            return
        }
    }

}
