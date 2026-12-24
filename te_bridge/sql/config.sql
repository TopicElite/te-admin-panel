-- te_bridge: config channel (docs/bridge-api.md#config-channel). A resource keeps blocks of settings here that the
-- panel publishes without a file or a restart: one block = one (resource, name), one publication = the whole block
-- as a snapshot with its own revision.
--
-- te_bridge runs this file at every start (server/core/schema.lua), so every statement must be repeatable. The
-- panel writes te_config_snapshot and te_config_active.revision; te_bridge writes te_config_file and the applied_*
-- columns. The panel's tests load the same file, so a column changed here must change in ConfigChannelStore as well.

-- Published blocks. data = JSON (only data, never code); checksum = SHA-256 of data as lower-case hex. The panel keeps
-- the last revisions for a rollback and deletes older ones.
CREATE TABLE IF NOT EXISTS te_config_snapshot (
    resource   VARCHAR(64)  NOT NULL,
    name       VARCHAR(64)  NOT NULL,
    revision   INT          NOT NULL,
    data       LONGTEXT     NOT NULL,
    checksum   VARCHAR(64)  NOT NULL,
    created_by VARCHAR(120) NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (resource, name, revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- What counts and what the resource really loaded. revision NULL or 0 = no panel value, the file of the resource
-- counts. applied_revision = the revision the resource accepted last (0 = its file); problem = why it refused the
-- revision it was given ("revision N: …", it keeps the last valid one) or which parts it left out of the one it took
-- ("revision N partly taken: …"), one problem per line; NULL when it took everything.
CREATE TABLE IF NOT EXISTS te_config_active (
    resource         VARCHAR(64)  NOT NULL,
    name             VARCHAR(64)  NOT NULL,
    revision         INT          NULL,
    applied_revision INT          NULL,
    applied_at       DATETIME     NULL,
    problem          VARCHAR(500) NULL,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (resource, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The block as the files of the resource define it, written by the resource at its start: the default without the
-- panel, shown next to the panel's value and the source of "take over from the file".
CREATE TABLE IF NOT EXISTS te_config_file (
    resource   VARCHAR(64) NOT NULL,
    name       VARCHAR(64) NOT NULL,
    data       LONGTEXT    NOT NULL,
    checksum   VARCHAR(64) NOT NULL,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (resource, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
