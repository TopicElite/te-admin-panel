package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.entities.IngameReportShot
import de.topicelite.admin_panel.repositories.IngameReportPlayerRepository
import de.topicelite.admin_panel.repositories.IngameReportRepository
import de.topicelite.admin_panel.time.utcNow
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.utils.FileUpload
import org.slf4j.Logger
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Posts the screenshots in batches into the internal thread. Everything runs on the single
 * `ingame-report` thread, which serializes the posts, so two concurrent uploads never post the same file
 * twice. Timers live in memory only.
 */
internal class IngameReportImagePoster(
    private val reportRepository: IngameReportRepository,
    private val playerRepository: IngameReportPlayerRepository,
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
    private val logger: Logger,
) {
    private companion object {
        const val MAX_FILES_PER_MESSAGE = 10
    }

    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ingame-report").apply { isDaemon = true } }

    fun shutdown() {
        worker.shutdownNow()
    }

    /** First post after [IngameReportService.FIRST_POST_SECONDS], final one after [IngameReportService.FINAL_SECONDS]. */
    fun scheduleFlushes(reportId: Long) {
        worker.schedule({ flushSafe(reportId, final = false) }, IngameReportService.FIRST_POST_SECONDS, TimeUnit.SECONDS)
        worker.schedule({ flushSafe(reportId, final = true) }, IngameReportService.FINAL_SECONDS, TimeUnit.SECONDS)
    }

    /** All present → finish immediately; after the first post, latecomers follow right away. */
    fun afterShot(reportId: Long, alreadyPosted: Boolean) {
        val pending = playerRepository.findAllByReportId(reportId).count { it.screenshotStatus == IngameReportShot.PENDING }
        when {
            pending == 0 -> worker.execute { flushSafe(reportId, final = true) }
            alreadyPosted -> worker.execute { flushSafe(reportId, final = false) }
        }
    }

    private fun flushSafe(reportId: Long, final: Boolean) {
        try { flush(reportId, final) } catch (e: Exception) { logger.error("Report #{}: images not posted", reportId, e) }
    }

    /** [final]: pending images count as timed out; the last message names all players without an image. */
    private fun flush(reportId: Long, final: Boolean) {
        val report = reportRepository.findById(reportId).orElse(null) ?: return
        if (report.imagesFinalAt != null) return
        val players = playerRepository.findAllByReportId(reportId).sortedBy { it.distance }
        if (final) players.filter { it.screenshotStatus == IngameReportShot.PENDING }.forEach { it.screenshotStatus = IngameReportShot.TIMEOUT }

        val toPost = players.filter { it.screenshotStatus == IngameReportShot.OK && !it.screenshotPosted }
        val thread = report.threadId?.takeIf { discordGateway.sendsToDiscord() }?.let { discordGateway.requireGuild().getThreadChannelById(it) }
        if (thread != null && (toPost.isNotEmpty() || final)) {
            val missing = if (final) IngameReportTexts.missingLine(players, bot) else null
            post(thread, report, toPost, missing)
        }
        if (toPost.isNotEmpty() || final) report.imagesPostedAt = report.imagesPostedAt ?: utcNow()
        if (final) report.imagesFinalAt = utcNow()
        playerRepository.saveAll(players)
        reportRepository.save(report)
    }

    private fun post(thread: ThreadChannel, report: IngameReport, toPost: List<IngameReportPlayer>, missing: String?) {
        val firstPost = report.imagesPostedAt == null
        val batches = batch(toPost)
        if (batches.isEmpty() && missing != null) {
            thread.sendMessage("📸 **${bot.get("bot.reports.images.heading")}**\n$missing").setAllowedMentions(emptyList()).complete()
        }
        batches.forEachIndexed { i, files ->
            val head = buildString {
                append("📸 **").append(bot.get("bot.reports.images.heading")).append("**")
                if (!(firstPost && i == 0)) append(' ').append(bot.get("bot.reports.images.continued"))
                if (!firstPost && i == 0) append(" — ").append(bot.get("bot.reports.images.late"))
                if (i == batches.lastIndex && missing != null) append('\n').append(missing)
            }
            thread.sendMessage(head).setAllowedMentions(emptyList()).addFiles(files.map(::upload)).complete()
            files.forEach { it.screenshotPosted = true }
        }
    }

    private fun upload(player: IngameReportPlayer): FileUpload {
        val path = Paths.get(player.screenshotPath!!)
        return FileUpload.fromData(Files.readAllBytes(path), IngameReportTexts.fileName(player, path.fileName.toString().substringAfterLast('.')))
    }

    /** Per message ≤ 10 files and ≤ the upload limit in total; a single oversized image is skipped (link in the panel). */
    private fun batch(players: List<IngameReportPlayer>): List<List<IngameReportPlayer>> {
        val limit = minOf(discordGateway.requireGuild().maxFileSize, IngameReportService.UPLOAD_BUDGET_BYTES)
        val result = mutableListOf<MutableList<IngameReportPlayer>>()
        var current = mutableListOf<IngameReportPlayer>()
        var size = 0L
        players.filter { it.screenshotBytes.toLong() in 1..limit }.forEach { p ->
            if (current.size == MAX_FILES_PER_MESSAGE || size + p.screenshotBytes > limit) {
                result.add(current); current = mutableListOf(); size = 0
            }
            current.add(p); size += p.screenshotBytes
        }
        if (current.isNotEmpty()) result.add(current)
        return result
    }
}
