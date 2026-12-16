-- Tables of te_world, created at every start (CREATE TABLE IF NOT EXISTS).

TeWorld = TeWorld or {}

local SCHEMA = {
    [[CREATE TABLE IF NOT EXISTS `te_world_blips` (
        `id`          INT          NOT NULL AUTO_INCREMENT,
        `title`       VARCHAR(100) NOT NULL DEFAULT '',
        `sprite`      INT          NOT NULL DEFAULT 1,
        `colour`      INT          NOT NULL DEFAULT 0,
        `scale`       DOUBLE       NOT NULL DEFAULT 0.8,
        `x`           DOUBLE       NOT NULL,
        `y`           DOUBLE       NOT NULL,
        `z`           DOUBLE       NOT NULL,
        `short_range` TINYINT(1)   NOT NULL DEFAULT 1,
        `enabled`     TINYINT(1)   NOT NULL DEFAULT 1,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci]],
    [[CREATE TABLE IF NOT EXISTS `te_world_npcs` (
        `id`          INT          NOT NULL AUTO_INCREMENT,
        `label`       VARCHAR(100) NOT NULL DEFAULT '',
        `model`       VARCHAR(64)  NOT NULL,
        `x`           DOUBLE       NOT NULL,
        `y`           DOUBLE       NOT NULL,
        `z`           DOUBLE       NOT NULL,
        `heading`     DOUBLE       NOT NULL DEFAULT 0,
        `scenario`    VARCHAR(64)  NOT NULL DEFAULT '',
        `enabled`     TINYINT(1)   NOT NULL DEFAULT 1,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci]],
    [[CREATE TABLE IF NOT EXISTS `te_world_elevators` (
        `id`          INT          NOT NULL AUTO_INCREMENT,
        `name`        VARCHAR(100) NOT NULL DEFAULT '',
        `floors`      LONGTEXT     NOT NULL,
        `direct`      TINYINT(1)   NOT NULL DEFAULT 0,
        `enabled`     TINYINT(1)   NOT NULL DEFAULT 1,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci]],
    [[CREATE TABLE IF NOT EXISTS `te_world_population` (
        `id`                 TINYINT      NOT NULL DEFAULT 1,
        `peds`               INT          NOT NULL DEFAULT 100,
        `traffic`            INT          NOT NULL DEFAULT 100,
        `parked`             INT          NOT NULL DEFAULT 100,
        `scenario`           INT          NOT NULL DEFAULT 100,
        `boats`              TINYINT(1)   NOT NULL DEFAULT 0,
        `garbage`            TINYINT(1)   NOT NULL DEFAULT 0,
        `random_cops`        TINYINT(1)   NOT NULL DEFAULT 0,
        `dispatch_police`    TINYINT(1)   NOT NULL DEFAULT 0,
        `dispatch_ambulance` TINYINT(1)   NOT NULL DEFAULT 0,
        `dispatch_fire`      TINYINT(1)   NOT NULL DEFAULT 0,
        `onesync_population` VARCHAR(16)  NULL DEFAULT NULL,
        `updated_at`         TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`         VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`id`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci]],
    -- Settings changed in the panel (server/settings.lua): JSON values, panel_value NULL = file value.
    [[CREATE TABLE IF NOT EXISTS `te_world_settings` (
        `name`        VARCHAR(64)  NOT NULL,
        `file_value`  TEXT         NULL DEFAULT NULL,
        `panel_value` TEXT         NULL DEFAULT NULL,
        `updated_at`  TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
        `updated_by`  VARCHAR(100) NULL DEFAULT NULL,
        PRIMARY KEY (`name`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin]],
}

local function tableExists(name)
    local ok, n = pcall(MySQL.scalar.await,
        'SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?', { name })
    return ok and (tonumber(n) or 0) > 0
end

--- Creates the tables. → the panel values to store once (TeWorldRules.seedValues): an installation
--- with te_world_population but without te_world_settings ran with population control before the
--- switch existed and keeps it, so this is looked at before the tables are created.
--- nil when a table could not be created (printed; te_world then stays inactive).
function TeWorld.createTables()
    local hadPopulation, hadSettings = tableExists('te_world_population'), tableExists('te_world_settings')
    if not TESchema.new():runStatements(SCHEMA) then return nil end
    return TeWorldRules.seedValues(hadPopulation, hadSettings)
end
