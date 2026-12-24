-- Tables of te_jobs, created at every start (CREATE TABLE IF NOT EXISTS). The other server files
-- wait with TeJobs.AwaitSchema() until this is done.
--
-- `managed` (te_jobs) = the job was saved through te_jobs at least once: te_jobs is its source and
-- writes it into the framework at every start. Jobs only the framework knows are mirrored with
-- managed = 0 so the panel can list them; the mirror follows the framework at every start.

-- Times. DATETIME and DATE columns hold UTC: they are written with UTC_TIMESTAMP()/UTC_DATE(). TIMESTAMP columns
-- (created_at, updated_at) are filled by the database, which keeps the moment and shows it in the time zone of the
-- session: never write UTC_TIMESTAMP() into them (it would be shifted), read them with UNIX_TIMESTAMP.

TeJobs = TeJobs or {}

local SCHEMA = {
    [[CREATE TABLE IF NOT EXISTS `te_jobs` (
        `name`        VARCHAR(50)  NOT NULL,
        `label`       VARCHAR(50)  NOT NULL,
        `whitelisted` TINYINT(1)   NOT NULL DEFAULT 0,
        `managed`     TINYINT(1)   NOT NULL DEFAULT 0,
        `data`        LONGTEXT     NULL,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`name`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    [[CREATE TABLE IF NOT EXISTS `te_jobs_grades` (
        `job_name`    VARCHAR(50)  NOT NULL,
        `grade`       INT          NOT NULL,
        `name`        VARCHAR(50)  NOT NULL,
        `label`       VARCHAR(50)  NOT NULL,
        `salary`      INT          NOT NULL DEFAULT 0,
        PRIMARY KEY (`job_name`, `grade`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    [[CREATE TABLE IF NOT EXISTS `te_jobs_points` (
        `id`          INT          NOT NULL AUTO_INCREMENT,
        `job`         VARCHAR(50)  NOT NULL,
        `kind`        VARCHAR(16)  NOT NULL,
        `label`       VARCHAR(100) NOT NULL DEFAULT '',
        `x`           DOUBLE       NOT NULL,
        `y`           DOUBLE       NOT NULL,
        `z`           DOUBLE       NOT NULL,
        `heading`     DOUBLE       NOT NULL DEFAULT 0,
        `radius`      DOUBLE       NOT NULL DEFAULT 1.5,
        `min_grade`   INT          NOT NULL DEFAULT 0,
        `data`        LONGTEXT     NULL,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`id`),
        INDEX `idx_te_jobs_points_job` (`job`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    [[CREATE TABLE IF NOT EXISTS `te_jobs_faction_bans` (
        `character_id` VARCHAR(64)  NOT NULL,
        `banned_until` DATETIME     NOT NULL,
        `reason`       VARCHAR(255) NULL DEFAULT NULL,
        `created_by`   VARCHAR(100) NULL DEFAULT NULL,
        `created_at`   TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP,
        PRIMARY KEY (`character_id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    [[CREATE TABLE IF NOT EXISTS `te_jobs_settings` (
        `name`        VARCHAR(64)   NOT NULL,
        `file_value`  VARCHAR(1000) NULL DEFAULT NULL,
        `panel_value` VARCHAR(1000) NULL DEFAULT NULL,
        `updated_at`  TIMESTAMP     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100)  NULL DEFAULT NULL,
        PRIMARY KEY (`name`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    -- company directory of the app "Dienste" (server/services.lua): picture, opened by hand, menu card
    [[CREATE TABLE IF NOT EXISTS `te_jobs_services` (
        `job`         VARCHAR(50)   NOT NULL,
        `logo`        VARCHAR(500)  NULL DEFAULT NULL,
        `open`        TINYINT(1)    NOT NULL DEFAULT 0,
        `menu`        LONGTEXT      NULL,
        `updated_at`  TIMESTAMP     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        PRIMARY KEY (`job`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    -- staff of a job as the boss menu keeps it: hired on (UTC date), suspended, minutes on duty
    [[CREATE TABLE IF NOT EXISTS `te_jobs_staff` (
        `job`          VARCHAR(50)  NOT NULL,
        `character_id` VARCHAR(64)  NOT NULL,
        `joined_at`    DATE         NULL DEFAULT NULL,
        `suspended`    TINYINT(1)   NOT NULL DEFAULT 0,
        `duty_minutes` INT          NOT NULL DEFAULT 0,
        PRIMARY KEY (`job`, `character_id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
    -- personnel file entries (note, praise, warning, training), times in UTC
    [[CREATE TABLE IF NOT EXISTS `te_jobs_staff_notes` (
        `id`           INT          NOT NULL AUTO_INCREMENT,
        `job`          VARCHAR(50)  NOT NULL,
        `character_id` VARCHAR(64)  NOT NULL,
        `cat`          VARCHAR(16)  NOT NULL,
        `text`         VARCHAR(500) NOT NULL,
        `author`       VARCHAR(64)  NULL DEFAULT NULL,
        `author_name`  VARCHAR(100) NULL DEFAULT NULL,
        `created_at`   TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP,
        PRIMARY KEY (`id`),
        INDEX `idx_te_jobs_staff_notes` (`job`, `character_id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
}

local ready = false

-- A failed CREATE is printed with its table and leaves te_jobs inactive: nothing waiting in
-- AwaitSchema runs against missing tables.
CreateThread(function()
    if not TESchema.new():runStatements(SCHEMA) then return end
    ready = true
end)

function TeJobs.AwaitSchema()
    while not ready do Wait(50) end
end
