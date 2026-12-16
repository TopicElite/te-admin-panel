package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.utils.SafePath
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/**
 * Source data between preview and run, below `<panel.data-dir>/import/<token>/`: the run uses exactly
 * what the preview showed, even if the server file changes in between. Kept for [MAX_AGE], deleted when
 * the run starts.
 */
@Component
class ImportStaging(private val dataDir: PanelDataDir) {

    private val logger = LoggerFactory.getLogger(ImportStaging::class.java)
    private val mapper = jacksonObjectMapper().findAndRegisterModules()
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

    data class Staged(
        val token: String,
        val source: ImportSource,
        val label: String,
        val createdByUserId: Long,
        val createdAt: LocalDateTime,
        /** File import: the raw file waits for its field mapping. */
        val needsMapping: Boolean = false,
    )

    class StagingException(ui: UiMessage) : ImportProblem(ui)

    /** Stages ready [records] (txAdmin, Discord) and the txAdmin admin accounts that come with them. */
    fun stage(source: ImportSource, label: String, createdByUserId: Long, records: List<ImportRecord>, admins: List<TxAdminFiles.AdminAccount> = emptyList()): String {
        val token = create(Staged(newToken(), source, label, createdByUserId, utcNow()))
        write(token, RECORDS, mapper.writeValueAsBytes(records))
        write(token, ADMINS, mapper.writeValueAsBytes(admins))
        return token
    }

    /** Stages a CSV/JSON file; records follow once the mapping is chosen ([applyMapping]). */
    fun stageFile(label: String, createdByUserId: Long, bytes: ByteArray): String {
        val token = create(Staged(newToken(), ImportSource.FILE, label, createdByUserId, utcNow(), needsMapping = true))
        write(token, RAW, bytes)
        return token
    }

    fun applyMapping(token: String, mapping: FieldMapping, records: List<ImportRecord>) {
        write(token, RECORDS, mapper.writeValueAsBytes(records))
        write(token, MAPPING, mapping.toJson().toByteArray())
        write(token, META, mapper.writeValueAsBytes(meta(token).copy(needsMapping = false)))
    }

    /** Throws [StagingException] for unknown or expired tokens. */
    fun meta(token: String): Staged = try {
        mapper.readValue<Staged>(read(token, META))
    } catch (e: StagingException) {
        throw e
    } catch (e: Exception) {
        throw StagingException(UiMessage("import.error.staging-unreadable"))
    }

    fun records(token: String): List<ImportRecord> = mapper.readValue<List<ImportRecord>>(read(token, RECORDS))

    fun admins(token: String): List<TxAdminFiles.AdminAccount> =
        folder(token).resolve(ADMINS).takeIf { it.exists() }?.let { mapper.readValue<List<TxAdminFiles.AdminAccount>>(it.readBytes()) }.orEmpty()

    fun raw(token: String): ByteArray = read(token, RAW)

    fun mapping(token: String): FieldMapping? = folder(token).resolve(MAPPING).takeIf { it.exists() }?.let { FieldMapping.fromJson(String(it.readBytes())) }

    fun delete(token: String) {
        runCatching { folder(token).toFile().deleteRecursively() }
    }

    @EventListener(ApplicationReadyEvent::class)
    fun removeExpired() {
        val root = dataDir.imports.takeIf { it.exists() } ?: return
        val limit = System.currentTimeMillis() - MAX_AGE.toMillis()
        Files.list(root).use { folders ->
            folders.filter { Files.getLastModifiedTime(it).toMillis() < limit }.forEach {
                logger.info("Import: deleting expired staging {}", it.fileName)
                it.toFile().deleteRecursively()
            }
        }
    }

    private fun create(staged: Staged): String {
        Files.createDirectories(folder(staged.token))
        write(staged.token, META, mapper.writeValueAsBytes(staged))
        return staged.token
    }

    private fun read(token: String, name: String): ByteArray {
        val file = folder(token).resolve(name)
        if (!file.exists()) throw StagingException(UiMessage("import.error.staging-gone"))
        return file.readBytes()
    }

    private fun write(token: String, name: String, bytes: ByteArray) = folder(token).resolve(name).writeBytes(bytes)

    /** Only UUIDs: the token comes from the browser and becomes a folder name. */
    private fun folder(token: String): Path {
        if (!TOKEN.matches(token)) throw StagingException(UiMessage("import.error.staging-token"))
        return SafePath.resolveInside(dataDir.imports, token)
    }

    private fun newToken() = UUID.randomUUID().toString()

    private companion object {
        val MAX_AGE: Duration = Duration.ofDays(1)
        val TOKEN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        const val META = "meta.json"
        const val RECORDS = "records.json"
        const val ADMINS = "admins.json"
        const val RAW = "upload.bin"
        const val MAPPING = "mapping.json"
    }
}
