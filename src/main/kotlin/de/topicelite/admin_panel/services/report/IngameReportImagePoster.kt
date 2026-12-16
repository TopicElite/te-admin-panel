package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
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
 * Lädt die Screenshots gesammelt in den internen Thread. Alles läuft auf dem einen Thread
 * `ingame-report`; der serialisiert die Posts, zwei gleichzeitige Uploads posten deshalb nie dieselbe
 * Datei doppelt. Zeitgeber liegen nur im Speicher.
 */
internal class IngameReportImagePoster(
    private val reportRepository: IngameReportRepository,
    private val playerRepository: IngameReportPlayerRepository,
    private val discordGateway: DiscordGateway,
    private val logger: Logger,
) {
    private companion object {
        const val MAX_FILES_PER_MESSAGE = 10
    }

    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ingame-report").apply { isDaemon = true } }

    fun shutdown() {
        worker.shutdownNow()
    }

    /** Erster Post nach [IngameReportService.FIRST_POST_SECONDS], Schluss nach [IngameReportService.FINAL_SECONDS]. */
    fun scheduleFlushes(reportId: Long) {
        worker.schedule({ flushSafe(reportId, final = false) }, IngameReportService.FIRST_POST_SECONDS, TimeUnit.SECONDS)
        worker.schedule({ flushSafe(reportId, final = true) }, IngameReportService.FINAL_SECONDS, TimeUnit.SECONDS)
    }

    /** Alle da → sofort abschließen; nach dem ersten Post gehen Nachzügler gleich hinterher. */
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

    /** [final]: offene Bilder gelten als Zeitüberschreitung, die letzte Nachricht nennt alle Spieler ohne Bild. */
    private fun flush(reportId: Long, final: Boolean) {
        val report = reportRepository.findById(reportId).orElse(null) ?: return
        if (report.imagesFinalAt != null) return
        val players = playerRepository.findAllByReportId(reportId).sortedBy { it.distance }
        if (final) players.filter { it.screenshotStatus == IngameReportShot.PENDING }.forEach { it.screenshotStatus = IngameReportShot.TIMEOUT }

        val toPost = players.filter { it.screenshotStatus == IngameReportShot.OK && !it.screenshotPosted }
        val thread = report.threadId?.takeIf { discordGateway.sendsToDiscord() }?.let { discordGateway.requireGuild().getThreadChannelById(it) }
        if (thread != null && (toPost.isNotEmpty() || final)) {
            val missing = if (final) IngameReportTexts.missingLine(players) else null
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
            thread.sendMessage("📸 **Screenshots**\n$missing").setAllowedMentions(emptyList()).complete()
        }
        batches.forEachIndexed { i, files ->
            val head = buildString {
                append(if (firstPost && i == 0) "📸 **Screenshots**" else "📸 **Screenshots** (Fortsetzung)")
                if (!firstPost && i == 0) append(" — nachgereicht")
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

    /** Je Nachricht ≤ 10 Dateien und zusammen ≤ Upload-Limit; ein einzeln zu großes Bild geht nicht (Link im Panel). */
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
