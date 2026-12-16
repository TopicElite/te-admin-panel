package de.topicelite.admin_panel.repositories

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository

/**
 * Sanktionsliste als eine UNION-Abfrage über alle Arten. Das SQL läuft auf MariaDB, MySQL und
 * PostgreSQL (`PanelDbTestBase`). Leere Spalten stehen als `CASE WHEN 1 = 0 THEN <spalte> END`
 * statt als nacktes `NULL`: PostgreSQL löst UNION-Ketten paarweise auf und machte aus zwei `NULL`
 * sonst `text`, das dann nicht mehr zu `timestamp` passt. `CAST(NULL AS …)` geht nicht portabel
 * (MySQL kennt kein `CAST … AS TIMESTAMP`, PostgreSQL kein `DATETIME`).
 */
@Repository
class SanctionRepository(
    private val jdbcTemplate: JdbcTemplate
) {
    data class SanctionRow(
        val id: Long,
        val type: String,
        val reason: String,
        val timeStamp: java.time.LocalDateTime,
        val endTimeStamp: java.time.LocalDateTime?,
        val affectedUserName: String,
        val affectedUserDiscordId: String,
        val fromUserName: String,
        val revoked: Boolean,
        val revokedReason: String?,
        val revokedTimeStamp: java.time.LocalDateTime?,
        val verbal: Boolean,
        val deleted: Boolean = false,
        val analyzeNote: Boolean = false,
        val lastRevType: Int = 0,
        val action: String = "Erstellt"
    )

    private val rowMapper = { rs: java.sql.ResultSet, _: Int ->
        SanctionRow(
            id = rs.getLong("id"),
            type = rs.getString("type"),
            reason = rs.getString("reason") ?: "",
            timeStamp = rs.getTimestamp("time_stamp").toLocalDateTime(),
            endTimeStamp = rs.getTimestamp("end_time_stamp")?.toLocalDateTime(),
            affectedUserName = rs.getString("affected_user_name"),
            affectedUserDiscordId = rs.getLong("affected_user_discord_id").toString(),
            fromUserName = rs.getString("from_user_name"),
            revoked = rs.getBoolean("revoked"),
            revokedReason = rs.getString("revoked_reason"),
            revokedTimeStamp = rs.getTimestamp("revoked_date_time")?.toLocalDateTime(),
            verbal = rs.getBoolean("verbal"),
            deleted = rs.getBoolean("deleted"),
            analyzeNote = rs.getBoolean("analyze_note"),
            lastRevType = rs.getInt("last_rev_type"),
            action = rs.getString("action") ?: "Erstellt"
        )
    }

    fun findAllPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH
            warns AS (
                SELECT w.id, COALESCE(w.reason, '') as reason, w.time_stamp, w.revoked,
                    w.revoked_reason, w.revoked_date_time, w.verbal,
                    CASE WHEN w.verbal THEN 'VERBAL_WARN' ELSE 'WARN' END as warn_type,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_warn w
                LEFT JOIN users au ON w.affected_user_id = au.id
                LEFT JOIN users fu ON w.from_user_id = fu.id
                LEFT JOIN users ru ON w.revoked_by_id = ru.id
            ),
            tempbans AS (
                SELECT t.id, COALESCE(t.reason, '') as reason, t.time_stamp, t.end_time_stamp,
                    t.revoked, t.revoked_reason, t.revoked_date_time,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_temp_ban t
                LEFT JOIN users au ON t.affected_user_id = au.id
                LEFT JOIN users fu ON t.from_user_id = fu.id
                LEFT JOIN users ru ON t.revoked_by_id = ru.id
            ),
            bans AS (
                SELECT b.id, COALESCE(b.reason, '') as reason, b.time_stamp,
                    b.revoked, b.revoked_reason, b.revoked_date_time,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_ban b
                LEFT JOIN users au ON b.affected_user_id = au.id
                LEFT JOIN users fu ON b.from_user_id = fu.id
                LEFT JOIN users ru ON b.revoked_by_id = ru.id
            ),
            notes AS (
                SELECT n.id, n.note as reason, n.time_stamp as created_at, n.deleted, n.analyze_note,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE((SELECT una.revtype FROM user_note_aud una WHERE una.id = n.id ORDER BY una.rev DESC LIMIT 1), 0) as last_rev_type,
                    (SELECT ar.revision_at
                     FROM user_note_aud una JOIN audit_revision ar ON una.rev = ar.id
                     WHERE una.id = n.id AND una.revtype > 0 ORDER BY una.rev DESC LIMIT 1) as last_edit_at,
                    (SELECT COALESCE(mu.username, 'Unbekannt')
                     FROM user_note_aud una JOIN audit_revision ar ON una.rev = ar.id
                     LEFT JOIN users mu ON ar.modified_by_id = mu.id
                     WHERE una.id = n.id AND una.revtype > 0 ORDER BY una.rev DESC LIMIT 1) as last_edit_by
                FROM user_note n
                LEFT JOIN users au ON n.affected_user_id = au.id
                LEFT JOIN users fu ON n.from_user_id = fu.id
            ),
            obs AS (
                SELECT oh.id, oh.reason, oh.time_stamp, oh.activated, oh.analyze_observation,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name
                FROM user_observation_history oh
                LEFT JOIN users au ON oh.affected_user_id = au.id
                LEFT JOIN users fu ON oh.from_user_id = fu.id
            ),
            immigration AS (
                SELECT el.id,
                    CASE
                        WHEN el.char_name != '' AND el.note != '' THEN CONCAT(el.char_name, ' — ', el.note)
                        WHEN el.char_name != '' THEN el.char_name
                        WHEN el.note != '' THEN el.note
                        ELSE ''
                    END as reason,
                    el.timestamp as time_stamp,
                    COALESCE(tu.username, NULLIF(el.char_name, ''), 'Unbekannt') as affected_user_name,
                    COALESCE(tu.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(pu.username, 'Unbekannt') as from_user_name
                FROM immigration_log el
                LEFT JOIN web_user wu ON el.performed_by_id = wu.id
                LEFT JOIN users pu ON wu.user_id = pu.id
                LEFT JOIN users tu ON el.target_user_id = tu.id
            ),
            discord AS (
                SELECT d.id, CONCAT('DISCORD_', d.type) as d_type, COALESCE(d.reason, '') as reason,
                    d.time_stamp, d.end_time_stamp, d.revoked, d.revoked_reason, d.revoked_date_time,
                    CASE WHEN d.source = 'IMPORT' THEN 'Nachgetragen' ELSE 'Erstellt' END as created_action,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_discord_sanction d
                LEFT JOIN users au ON d.affected_user_id = au.id
                LEFT JOIN users fu ON d.from_user_id = fu.id
                LEFT JOIN users ru ON d.revoked_by_id = ru.id
            )
            SELECT * FROM (
                SELECT id, warn_type as type, reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM warns

                UNION ALL

                SELECT id, warn_type as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Widerrufen' as action
                FROM warns WHERE revoked = true

                UNION ALL

                SELECT id, 'TEMP_BAN' as type, reason, time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM tempbans

                UNION ALL

                SELECT id, 'TEMP_BAN' as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM tempbans WHERE revoked = true

                UNION ALL

                SELECT id, 'BAN' as type, reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM bans

                UNION ALL

                SELECT id, 'BAN' as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM bans WHERE revoked = true

                UNION ALL

                SELECT id, 'NOTE' as type, reason, created_at as time_stamp, CASE WHEN 1 = 0 THEN created_at END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN created_at END as revoked_date_time, false as verbal,
                    deleted, analyze_note, 0 as last_rev_type, '' as action
                FROM notes

                UNION ALL

                SELECT id, 'NOTE' as type, reason, COALESCE(last_edit_at, created_at) as time_stamp, CASE WHEN 1 = 0 THEN created_at END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, COALESCE(last_edit_by, 'Unbekannt') as from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN created_at END as revoked_date_time, false as verbal,
                    deleted, analyze_note, last_rev_type, '' as action
                FROM notes WHERE last_rev_type > 0

                UNION ALL

                SELECT id,
                    CASE WHEN analyze_observation THEN 'OBSERVATION_ANALYSE' ELSE 'OBSERVATION' END as type,
                    reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN time_stamp END as revoked_date_time,
                    false as verbal, false as deleted, false as analyze_note, 0 as last_rev_type,
                    CASE WHEN activated THEN 'Gestartet' ELSE 'Beendet' END as action
                FROM obs

                UNION ALL

                SELECT id, 'IMMIGRATION' as type, reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN time_stamp END as revoked_date_time,
                    false as verbal, false as deleted, false as analyze_note, 0 as last_rev_type, 'Durchgeführt' as action
                FROM immigration

                UNION ALL

                SELECT id, d_type as type, reason, time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, created_action as action
                FROM discord

                UNION ALL

                SELECT id, d_type as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM discord WHERE revoked = true
            ) AS combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()

        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun findWarnsPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH warns AS (
                SELECT w.id, COALESCE(w.reason, '') as reason, w.time_stamp, w.revoked,
                    w.revoked_reason, w.revoked_date_time, w.verbal,
                    CASE WHEN w.verbal THEN 'VERBAL_WARN' ELSE 'WARN' END as warn_type,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_warn w
                LEFT JOIN users au ON w.affected_user_id = au.id
                LEFT JOIN users fu ON w.from_user_id = fu.id
                LEFT JOIN users ru ON w.revoked_by_id = ru.id
            )
            SELECT * FROM (
                SELECT id, warn_type as type, reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM warns

                UNION ALL

                SELECT id, warn_type as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Widerrufen' as action
                FROM warns WHERE revoked = true
            ) AS warns_combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun findTempBansPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH tempbans AS (
                SELECT t.id, COALESCE(t.reason, '') as reason, t.time_stamp, t.end_time_stamp,
                    t.revoked, t.revoked_reason, t.revoked_date_time,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_temp_ban t
                LEFT JOIN users au ON t.affected_user_id = au.id
                LEFT JOIN users fu ON t.from_user_id = fu.id
                LEFT JOIN users ru ON t.revoked_by_id = ru.id
            )
            SELECT * FROM (
                SELECT id, 'TEMP_BAN' as type, reason, time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM tempbans

                UNION ALL

                SELECT id, 'TEMP_BAN' as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM tempbans WHERE revoked = true
            ) AS tempbans_combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun findBansPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH bans AS (
                SELECT b.id, COALESCE(b.reason, '') as reason, b.time_stamp,
                    b.revoked, b.revoked_reason, b.revoked_date_time,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_ban b
                LEFT JOIN users au ON b.affected_user_id = au.id
                LEFT JOIN users fu ON b.from_user_id = fu.id
                LEFT JOIN users ru ON b.revoked_by_id = ru.id
            )
            SELECT * FROM (
                SELECT id, 'BAN' as type, reason, time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Erstellt' as action
                FROM bans

                UNION ALL

                SELECT id, 'BAN' as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, CASE WHEN 1 = 0 THEN time_stamp END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM bans WHERE revoked = true
            ) AS bans_combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun findNotesPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH notes AS (
                SELECT n.id, n.note as reason, n.time_stamp as created_at, n.deleted, n.analyze_note,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE((SELECT una.revtype FROM user_note_aud una WHERE una.id = n.id ORDER BY una.rev DESC LIMIT 1), 0) as last_rev_type,
                    (SELECT ar.revision_at
                     FROM user_note_aud una JOIN audit_revision ar ON una.rev = ar.id
                     WHERE una.id = n.id AND una.revtype > 0 ORDER BY una.rev DESC LIMIT 1) as last_edit_at,
                    (SELECT COALESCE(mu.username, 'Unbekannt')
                     FROM user_note_aud una JOIN audit_revision ar ON una.rev = ar.id
                     LEFT JOIN users mu ON ar.modified_by_id = mu.id
                     WHERE una.id = n.id AND una.revtype > 0 ORDER BY una.rev DESC LIMIT 1) as last_edit_by
                FROM user_note n
                LEFT JOIN users au ON n.affected_user_id = au.id
                LEFT JOIN users fu ON n.from_user_id = fu.id
            )
            SELECT * FROM (
                SELECT id, 'NOTE' as type, reason, created_at as time_stamp, CASE WHEN 1 = 0 THEN created_at END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN created_at END as revoked_date_time, false as verbal,
                    deleted, analyze_note, 0 as last_rev_type, '' as action
                FROM notes

                UNION ALL

                SELECT id, 'NOTE' as type, reason, COALESCE(last_edit_at, created_at) as time_stamp, CASE WHEN 1 = 0 THEN created_at END as end_time_stamp,
                    affected_user_name, affected_user_discord_id, COALESCE(last_edit_by, 'Unbekannt') as from_user_name,
                    false as revoked, CASE WHEN 1 = 0 THEN reason END as revoked_reason, CASE WHEN 1 = 0 THEN created_at END as revoked_date_time, false as verbal,
                    deleted, analyze_note, last_rev_type, '' as action
                FROM notes WHERE last_rev_type > 0
            ) AS notes_combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun findObservationsPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            SELECT
                oh.id,
                CASE WHEN oh.analyze_observation THEN 'OBSERVATION_ANALYSE' ELSE 'OBSERVATION' END as type,
                oh.reason, oh.time_stamp, NULL as end_time_stamp,
                COALESCE(au.username, 'Unbekannt') as affected_user_name,
                COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                COALESCE(fu.username, 'Unbekannt') as from_user_name,
                false as revoked, NULL as revoked_reason, NULL as revoked_date_time,
                false as verbal, false as deleted, false as analyze_note, 0 as last_rev_type,
                CASE WHEN oh.activated THEN 'Gestartet' ELSE 'Beendet' END as action
            FROM user_observation_history oh
            LEFT JOIN users au ON oh.affected_user_id = au.id
            LEFT JOIN users fu ON oh.from_user_id = fu.id
            ORDER BY oh.time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun countObservations(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM user_observation_history", Long::class.java) ?: 0

    fun countAll(): Long {
        val sql = """
            SELECT
                (SELECT COUNT(*) FROM user_warn) + (SELECT COUNT(*) FROM user_warn WHERE revoked = true) +
                (SELECT COUNT(*) FROM user_temp_ban) + (SELECT COUNT(*) FROM user_temp_ban WHERE revoked = true) +
                (SELECT COUNT(*) FROM user_ban) + (SELECT COUNT(*) FROM user_ban WHERE revoked = true) +
                (SELECT COUNT(*) FROM user_note) +
                (SELECT COUNT(*) FROM user_note n WHERE EXISTS (SELECT 1 FROM user_note_aud una WHERE una.id = n.id AND una.revtype > 0)) +
                (SELECT COUNT(*) FROM user_observation_history) +
                (SELECT COUNT(*) FROM immigration_log) +
                (SELECT COUNT(*) FROM user_discord_sanction) + (SELECT COUNT(*) FROM user_discord_sanction WHERE revoked = true)
        """.trimIndent()
        return jdbcTemplate.queryForObject(sql, Long::class.java) ?: 0
    }

    fun countWarns(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) + (SELECT COUNT(*) FROM user_warn WHERE revoked = true) FROM user_warn",
        Long::class.java
    ) ?: 0

    fun countTempBans(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) + (SELECT COUNT(*) FROM user_temp_ban WHERE revoked = true) FROM user_temp_ban",
        Long::class.java
    ) ?: 0

    fun countBans(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) + (SELECT COUNT(*) FROM user_ban WHERE revoked = true) FROM user_ban",
        Long::class.java
    ) ?: 0

    fun countNotes(): Long {
        val sql = """
            SELECT
                (SELECT COUNT(*) FROM user_note) +
                (SELECT COUNT(*) FROM user_note n WHERE EXISTS (
                    SELECT 1 FROM user_note_aud una WHERE una.id = n.id AND una.revtype > 0
                ))
        """.trimIndent()
        return jdbcTemplate.queryForObject(sql, Long::class.java) ?: 0
    }

    fun findImmigrationPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            SELECT
                el.id,
                'IMMIGRATION' as type,
                CASE
                    WHEN el.char_name != '' AND el.note != '' THEN CONCAT(el.char_name, ' — ', el.note)
                    WHEN el.char_name != '' THEN el.char_name
                    WHEN el.note != '' THEN el.note
                    ELSE ''
                END as reason,
                el.timestamp as time_stamp,
                NULL as end_time_stamp,
                COALESCE(tu.username, NULLIF(el.char_name, ''), 'Unbekannt') as affected_user_name,
                COALESCE(tu.discord_id_long, 0) as affected_user_discord_id,
                COALESCE(pu.username, 'Unbekannt') as from_user_name,
                false as revoked,
                NULL as revoked_reason,
                NULL as revoked_date_time,
                false as verbal,
                false as deleted,
                false as analyze_note,
                0 as last_rev_type,
                'Durchgeführt' as action
            FROM immigration_log el
            LEFT JOIN web_user wu ON el.performed_by_id = wu.id
            LEFT JOIN users pu ON wu.user_id = pu.id
            LEFT JOIN users tu ON el.target_user_id = tu.id
            ORDER BY el.timestamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    /** Discord-Timeouts und -Banns (`user_discord_sanction`), je Vergabe + Aufhebung eine Zeile. */
    fun findDiscordPaged(offset: Int, limit: Int): List<SanctionRow> {
        val sql = """
            WITH
            discord AS (
                SELECT d.id, CONCAT('DISCORD_', d.type) as d_type, COALESCE(d.reason, '') as reason,
                    d.time_stamp, d.end_time_stamp, d.revoked, d.revoked_reason, d.revoked_date_time,
                    CASE WHEN d.source = 'IMPORT' THEN 'Nachgetragen' ELSE 'Erstellt' END as created_action,
                    COALESCE(au.username, 'Unbekannt') as affected_user_name,
                    COALESCE(au.discord_id_long, 0) as affected_user_discord_id,
                    COALESCE(fu.username, 'Unbekannt') as from_user_name,
                    COALESCE(ru.username, 'Unbekannt') as revoked_by_name
                FROM user_discord_sanction d
                LEFT JOIN users au ON d.affected_user_id = au.id
                LEFT JOIN users fu ON d.from_user_id = fu.id
                LEFT JOIN users ru ON d.revoked_by_id = ru.id
            )
            SELECT * FROM (
                SELECT id, d_type as type, reason, time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, from_user_name,
                    false as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, created_action as action
                FROM discord

                UNION ALL

                SELECT id, d_type as type, reason,
                    COALESCE(revoked_date_time, time_stamp) as time_stamp, end_time_stamp,
                    affected_user_name, affected_user_discord_id, revoked_by_name,
                    true as revoked, revoked_reason, revoked_date_time, false as verbal,
                    false as deleted, false as analyze_note, 0 as last_rev_type, 'Aufgehoben' as action
                FROM discord WHERE revoked = true
            ) AS discord_combined
            ORDER BY time_stamp DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        return jdbcTemplate.query(sql, rowMapper, limit, offset)
    }

    fun countDiscord(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) + (SELECT COUNT(*) FROM user_discord_sanction WHERE revoked = true) FROM user_discord_sanction",
        Long::class.java
    ) ?: 0

    fun countImmigration(): Long = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM immigration_log", Long::class.java
    ) ?: 0
}
