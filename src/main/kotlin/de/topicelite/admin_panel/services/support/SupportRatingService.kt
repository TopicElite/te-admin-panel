package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.repositories.VoiceSupportParticipantRepository
import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.entities.SupportRatingSupporter
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingStatus
import de.topicelite.admin_panel.enums.SupportRatingTag
import de.topicelite.admin_panel.repositories.SupportRatingRepository
import de.topicelite.admin_panel.repositories.SupportRatingSupporterRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/**
 * Domain logic of support ratings: create requests, store stars and review, evaluation. Discord side
 * (thread, buttons): `SupportRatingDiscordService`.
 */
@Service
@Transactional
class SupportRatingService(
    private val supportRatingRepository: SupportRatingRepository,
    private val supportRatingSupporterRepository: SupportRatingSupporterRepository,
    private val voiceSupportParticipantRepository: VoiceSupportParticipantRepository,
    private val userRepository: UserRepository,
    private val settings: SettingsService,
) {
    private val logger = LoggerFactory.getLogger(SupportRatingService::class.java)

    companion object {
        /** How long the thread stays open without the setting `support-ratings.deadline-hours`. */
        const val DEFAULT_EXPIRY_HOURS = 72L
        /** Number of reminders before the deadline. */
        const val REMINDER_COUNT = 3

        /** Reminders after a third, two thirds and five sixths of the deadline (72 h: 24 h, 48 h, 60 h). */
        fun reminderHours(expiryHours: Long): List<Long> = listOf(expiryHours / 3, expiryHours * 2 / 3, expiryHours * 5 / 6)
        const val COMMENT_MAX_LENGTH = 1000
        private const val MIN_STARS = 1
        private const val MAX_STARS = 5
        private const val NAME_MAX_LENGTH = 255

        private val FILTER_MIN: LocalDateTime = LocalDateTime.of(2000, 1, 1, 0, 0)
        private val FILTER_MAX: LocalDateTime = LocalDateTime.of(2999, 1, 1, 0, 0)

        /**
         * Which reminder stage (1–3) is due at [now]? `null` if no new one is due.
         *
         * Deliberately returns only the **latest** due stage: if the panel was down for a while, it sends
         * exactly one reminder instead of catching up on every missed one.
         */
        fun dueReminderStage(createdAt: LocalDateTime, remindersSent: Int, now: LocalDateTime, expiryHours: Long = DEFAULT_EXPIRY_HOURS): Int? {
            val hours = Duration.between(createdAt, now).toHours()
            val stage = reminderHours(expiryHours).count { hours >= it }
            return if (stage > remindersSent) stage else null
        }

        fun isExpired(createdAt: LocalDateTime, now: LocalDateTime, expiryHours: Long = DEFAULT_EXPIRY_HOURS): Boolean =
            !now.isBefore(createdAt.plusHours(expiryHours))
    }

    /** Hours a rating stays open (setting `support-ratings.deadline-hours`, read live). */
    fun expiryHours(): Long = settings.get(HouseRuleSettings.SUPPORT_RATING_DEADLINE_HOURS).toLong()

    fun now(): LocalDateTime = utcNow()

    fun findById(id: Long): SupportRating? = supportRatingRepository.findById(id).orElse(null)

    /**
     * Creates the request for (channel, player), or returns `null` if it already exists or no staff
     * member was in the channel. The row is created **before** the thread, so leaving the same channel
     * a second time does not trigger a second thread.
     */
    fun createRequest(channelIdLong: Long, player: DiscordId, playerName: String): SupportRating? {
        val participants = voiceSupportParticipantRepository.findByChannelIdLong(channelIdLong)
        // Someone who was in the channel as a supporter does not rate.
        if (participants.any { it.discordIdLong == player.value && it.isSupporter }) return null
        if (participants.none { it.isSupporter && it.discordIdLong != player.value }) return null
        if (supportRatingRepository.existsByChannelIdLongAndPlayerDiscordIdLong(channelIdLong, player.value)) return null

        return supportRatingRepository.save(
            SupportRating(
                channelIdLong = channelIdLong,
                playerDiscordIdLong = player.value,
                playerName = playerName.take(NAME_MAX_LENGTH),
                createdAt = now(),
            )
        )
    }

    /**
     * Discord IDs of the staff members who were in the channel with the player. Once rated, the recorded
     * state counts; before that the current one from `voice_support_participant`.
     */
    fun getSupporterDiscordIds(rating: SupportRating): List<Long> {
        val fixed = supportRatingSupporterRepository.findByRatingIn(listOf(rating)).map { it.supporterDiscordIdLong }
        if (fixed.isNotEmpty()) return fixed
        // For tickets the assignee is fixed at creation (or it is a team rating).
        if (rating.source == SupportRatingSource.TICKET) return emptyList()
        return voiceSupportParticipantRepository.findByChannelIdLong(rating.channelIdLong)
            .filter { it.isSupporter && it.discordIdLong != rating.playerDiscordIdLong }
            .map { it.discordIdLong }
            .distinct()
    }

    /**
     * Request for a closed ticket. [supporter] is the staff member the ticket was assigned to, `null`
     * for a team rating, in which case nobody is recorded. Returns `null` if a request for (ticket
     * channel, player) already exists (reopening and closing again does not ask twice).
     */
    fun createTicketRequest(
        ticketId: Long,
        ticketNumber: Long,
        ticketCategory: String,
        channelIdLong: Long,
        player: DiscordId,
        playerName: String,
        supporter: DiscordId?,
    ): SupportRating? {
        if (supporter == player) return null
        if (supportRatingRepository.existsByChannelIdLongAndPlayerDiscordIdLong(channelIdLong, player.value)) return null

        val rating = supportRatingRepository.save(
            SupportRating(
                channelIdLong = channelIdLong,
                source = SupportRatingSource.TICKET,
                ticketId = ticketId,
                ticketNumber = ticketNumber,
                ticketCategory = ticketCategory.take(NAME_MAX_LENGTH),
                teamRating = supporter == null,
                playerDiscordIdLong = player.value,
                playerName = playerName.take(NAME_MAX_LENGTH),
                createdAt = now(),
            )
        )
        if (supporter != null) {
            supportRatingSupporterRepository.save(
                SupportRatingSupporter(rating = rating, supporterDiscordIdLong = supporter.value)
            )
        }
        return rating
    }

    fun attachThread(id: Long, threadIdLong: Long) {
        val rating = findById(id) ?: return
        rating.threadIdLong = threadIdLong
        supportRatingRepository.save(rating)
    }

    fun attachMessage(id: Long, messageIdLong: Long) {
        val rating = findById(id) ?: return
        rating.messageIdLong = messageIdLong
        supportRatingRepository.save(rating)
    }

    /** Stores the stars. The first time, the participating staff members are recorded. */
    fun rate(id: Long, stars: Int): SupportRating? {
        require(stars in MIN_STARS..MAX_STARS) { "Stars must be between 1 and 5." }
        val rating = findById(id) ?: return null
        if (rating.threadClosedAt != null || rating.deleted) return null

        rating.stars = stars
        rating.status = SupportRatingStatus.RATED
        if (rating.ratedAt == null) rating.ratedAt = now()
        val saved = supportRatingRepository.save(rating)

        if (saved.source == SupportRatingSource.VOICE && !supportRatingSupporterRepository.existsByRating(saved)) {
            supportRatingSupporterRepository.saveAll(
                getSupporterDiscordIds(saved).map { SupportRatingSupporter(rating = saved, supporterDiscordIdLong = it) }
            )
        }
        return saved
    }

    /**
     * Stores the submitted rating form: stars (like [rate], including recording the staff members),
     * "problem solved?", tags and review. `null` if the rating is already closed or deleted. An empty
     * review deletes an earlier one.
     */
    fun submitDetails(
        id: Long,
        stars: Int,
        resolution: SupportRatingResolution?,
        tags: Collection<SupportRatingTag>,
        comment: String,
    ): SupportRating? {
        val rated = rate(id, stars) ?: return null
        rated.resolution = resolution
        rated.tags = SupportRatingTag.join(tags)
        rated.comment = comment.trim().take(COMMENT_MAX_LENGTH).ifBlank { null }
        return supportRatingRepository.save(rated)
    }

    /** "Do not rate": closes the request. Stars already given stay untouched. */
    fun decline(id: Long): SupportRating? {
        val rating = findById(id) ?: return null
        if (rating.status == SupportRatingStatus.OPEN) rating.status = SupportRatingStatus.DECLINED
        rating.threadClosedAt = now()
        return supportRatingRepository.save(rating)
    }

    /** Thread is gone (deadline, "done", deleted by hand, never created). Without stars = expired. */
    fun markThreadClosed(id: Long) {
        val rating = findById(id) ?: return
        if (rating.status == SupportRatingStatus.OPEN) rating.status = SupportRatingStatus.EXPIRED
        if (rating.threadClosedAt == null) rating.threadClosedAt = now()
        supportRatingRepository.save(rating)
    }

    fun markReminderSent(id: Long, stage: Int) {
        val rating = findById(id) ?: return
        rating.remindersSent = stage
        supportRatingRepository.save(rating)
    }

    fun findWithOpenThread(): List<SupportRating> =
        supportRatingRepository.findByThreadClosedAtIsNullAndThreadIdLongIsNotNull()

    /**
     * Soft delete. Returns the rating so the caller can delete a still open thread too; `null` if it does
     * not exist or is already deleted.
     */
    fun softDelete(id: Long, actor: User): SupportRating? {
        val rating = findById(id) ?: return null
        if (rating.deleted) return null
        rating.deleted = true
        rating.deletedBy = actor
        rating.deletedDateTime = now()
        val saved = supportRatingRepository.save(rating)
        logger.info(
            "[RATING] {} deleted by {} — player {}, {} stars",
            saved.id, actor.username, saved.playerDiscordIdLong, saved.stars
        )
        return saved
    }

    /** Filter parameters of the three queries; `any…` disables a filter. */
    private class RatingQuery(filter: SupportRatingFilter) {
        val starsMin = filter.stars ?: MIN_STARS
        val starsMax = filter.stars ?: MAX_STARS
        val from = filter.from ?: FILTER_MIN
        val to = filter.to ?: FILTER_MAX
        val withComment = filter.withComment
        val anySource = filter.source == null
        val source = filter.source ?: SupportRatingSource.VOICE
        val anySupporter = filter.supporterDiscordIdLong == null
        val supporter = filter.supporterDiscordIdLong ?: 0L
    }

    fun search(filter: SupportRatingFilter, page: Int, pageSize: Int): Page<SupportRating> {
        val q = RatingQuery(filter)
        return supportRatingRepository.search(
            q.starsMin, q.starsMax, q.from, q.to, q.withComment, q.anySource, q.source, q.anySupporter, q.supporter,
            pageable = PageRequest.of(page.coerceAtLeast(0), pageSize),
        )
    }

    fun overview(filter: SupportRatingFilter): SupportRatingOverview {
        val q = RatingQuery(filter)
        val stats = supportRatingRepository.stats(
            q.starsMin, q.starsMax, q.from, q.to, q.withComment, q.anySource, q.source, q.anySupporter, q.supporter,
        )
        val details = supportRatingRepository.details(
            q.starsMin, q.starsMax, q.from, q.to, q.withComment, q.anySource, q.source, q.anySupporter, q.supporter,
        )
        return SupportRatingOverview(
            average = stats.average,
            count = stats.total,
            requested = supportRatingRepository
                .countByDeletedFalseAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(q.from, q.to),
            answered = supportRatingRepository
                .countByDeletedFalseAndStarsIsNotNullAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(q.from, q.to),
            withDetails = details.size,
            resolutionCounts = SupportRatingResolution.entries.associateWith { r -> details.count { it.resolution == r } },
            tagCounts = tagCounts(details.flatMap { SupportRatingTag.parse(it.tags) }),
        )
    }

    /** Most frequent first, ties in enum order. */
    private fun tagCounts(tags: List<SupportRatingTag>): List<SupportRatingTagCount> =
        tags.groupingBy { it }.eachCount()
            .map { (tag, count) -> SupportRatingTagCount(tag, count) }
            .sortedWith(compareByDescending<SupportRatingTagCount> { it.count }.thenBy { it.tag.ordinal })

    /** Enriches ratings with staff names and whether the player has a user record. */
    fun toRows(ratings: List<SupportRating>): List<SupportRatingRow> {
        if (ratings.isEmpty()) return emptyList()
        val supporterIdsByRating = supportRatingSupporterRepository.findByRatingIn(ratings)
            .groupBy({ it.rating?.id }, { it.supporterDiscordIdLong })

        val discordIds = (ratings.map { it.playerDiscordIdLong } + supporterIdsByRating.values.flatten()).distinct()
        val usersByDiscordId = userRepository.findByDiscordIdLongIn(discordIds).associateBy { it.discordIdLong }

        return ratings.map { rating ->
            SupportRatingRow(
                rating = rating,
                playerKnown = usersByDiscordId.containsKey(rating.playerDiscordIdLong),
                supporters = supporterIdsByRating[rating.id].orEmpty().map { discordId ->
                    val user = usersByDiscordId[discordId]
                    RatingSupporterRef(
                        name = user?.username?.ifBlank { null } ?: discordId.toString(),
                        webUserId = user?.webUser?.id,
                    )
                },
                tags = SupportRatingTag.parse(rating.tags),
            )
        }
    }

    /**
     * Average stars per WebUser in the period `[from, to)`, counted by the time of support. One aggregate
     * query for the whole team; the same method serves the overview and the WebUser support tab so the
     * two never diverge.
     */
    fun getRatingAverageGrouped(webUsers: List<WebUser>, from: LocalDateTime, to: LocalDateTime): Map<Long, RatingAverage> {
        val webUserIdByDiscordId = webUserIdsByDiscordId(webUsers)
        val result = HashMap<Long, RatingAverage>()
        supportRatingSupporterRepository.aggregateBySupporter(from, to).forEach { aggregate ->
            val webUserId = webUserIdByDiscordId[aggregate.discordId] ?: return@forEach
            result[webUserId] = RatingAverage(aggregate.average, aggregate.total.toInt())
        }
        return result
    }

    fun getSupporterSummary(supporter: DiscordId): SupporterRatingSummary {
        val counts = supportRatingSupporterRepository.starDistribution(supporter.value)
            .associate { it.stars to it.total.toInt() }
        val total = counts.values.sum()
        return SupporterRatingSummary(
            average = if (total == 0) null else counts.entries.sumOf { it.key * it.value }.toDouble() / total,
            count = total,
            distribution = (MAX_STARS downTo MIN_STARS).associateWith { counts[it] ?: 0 },
        )
    }
}
