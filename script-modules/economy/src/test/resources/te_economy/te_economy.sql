-- Tables of te_economy, run by server/schema.lua at every start (only repeatable statements, each ending
-- with a semicolon). Other tools (the panel, SQL by hand) read and write the same tables.

CREATE TABLE IF NOT EXISTS te_economy_state (
  id          TINYINT      NOT NULL PRIMARY KEY DEFAULT 1,
  revision    INT          NOT NULL DEFAULT 0,
  applied_at  DATETIME     NULL,
  applied_by  VARCHAR(64)  NULL,
  comment     VARCHAR(255) NULL,
  CONSTRAINT te_economy_state_single CHECK (id = 1)
);

INSERT IGNORE INTO te_economy_state (id, revision) VALUES (1, 0);

CREATE TABLE IF NOT EXISTS te_economy_category (
  `key`           VARCHAR(48)  NOT NULL PRIMARY KEY,
  label           VARCHAR(96)  NOT NULL,
  multiplier      DECIMAL(6,3) NOT NULL DEFAULT 1.000,
  min_multiplier  DECIMAL(6,3) NOT NULL DEFAULT 0.100,
  max_multiplier  DECIMAL(6,3) NOT NULL DEFAULT 5.000,
  revision        INT          NOT NULL
);

CREATE TABLE IF NOT EXISTS te_economy_item (
  `key`       VARCHAR(128)  NOT NULL PRIMARY KEY,
  category    VARCHAR(48)   NOT NULL,
  label       VARCHAR(128)  NOT NULL,
  base_value  DECIMAL(14,2) NOT NULL,
  unit        VARCHAR(16)   NOT NULL DEFAULT 'usd',
  min_value   DECIMAL(14,2) NULL,
  max_value   DECIMAL(14,2) NULL,
  resource    VARCHAR(64)   NOT NULL,
  revision    INT           NOT NULL,
  KEY te_economy_item_category (category)
);

CREATE TABLE IF NOT EXISTS te_economy_seed (
  `key`       VARCHAR(128)  NOT NULL PRIMARY KEY,
  category    VARCHAR(48)   NOT NULL,
  label       VARCHAR(128)  NOT NULL,
  base_value  DECIMAL(14,2) NOT NULL,
  unit        VARCHAR(16)   NOT NULL DEFAULT 'usd',
  min_value   DECIMAL(14,2) NULL,
  max_value   DECIMAL(14,2) NULL,
  resource    VARCHAR(64)   NOT NULL,
  adopted     TINYINT(1)    NOT NULL DEFAULT 0,
  seen_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS te_economy_flow_hourly (
  hour        DATETIME     NOT NULL,
  resource    VARCHAR(64)  NOT NULL,
  reason      VARCHAR(96)  NOT NULL,
  account     ENUM('cash','bank','black') NOT NULL,
  direction   ENUM('in','out') NOT NULL,
  is_staff    TINYINT(1)   NOT NULL,
  amount_sum  BIGINT       NOT NULL DEFAULT 0,
  tx_count    INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (hour, resource, reason, account, direction, is_staff)
);

CREATE TABLE IF NOT EXISTS te_economy_char_daily (
  day         DATE         NOT NULL,
  identifier  VARCHAR(64)  NOT NULL,
  account     ENUM('cash','bank','black') NOT NULL,
  in_sum      BIGINT       NOT NULL DEFAULT 0,
  out_sum     BIGINT       NOT NULL DEFAULT 0,
  tx_count    INT          NOT NULL DEFAULT 0,
  job         VARCHAR(64)  NULL,
  is_staff    TINYINT(1)   NOT NULL,
  PRIMARY KEY (day, identifier, account)
);

-- One row per revision: what every writer (game menu, console, panel) leaves behind, in the same transaction as
-- the raise of te_economy_state.revision. applied_by is free text such as game:<name>, panel:<user> or console;
-- applied_at is UTC.
CREATE TABLE IF NOT EXISTS te_economy_revision (
  revision     INT          NOT NULL PRIMARY KEY,
  applied_at   DATETIME     NOT NULL,
  applied_by   VARCHAR(64)  NOT NULL,
  comment      VARCHAR(255) NOT NULL,
  rollback_of  INT          NULL
);

-- A catalogue that had revisions before this table existed gets one row for its current revision.
INSERT IGNORE INTO te_economy_revision (revision, applied_at, applied_by, comment, rollback_of)
  SELECT revision, COALESCE(applied_at, UTC_TIMESTAMP()), COALESCE(NULLIF(applied_by, ''), 'unknown'),
         COALESCE(NULLIF(comment, ''), 'state before the revision history'), NULL
  FROM te_economy_state WHERE id = 1 AND revision > 0;

-- The values a revision changed, so it can be shown and rolled back. kind price = base value of te_economy_item
-- (NULL = no own price, the seed counts), kind multiplier = multiplier of te_economy_category.
CREATE TABLE IF NOT EXISTS te_economy_change (
  id         BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
  revision   INT           NOT NULL,
  kind       ENUM('price','multiplier') NOT NULL,
  `key`      VARCHAR(128)  NOT NULL,
  old_value  DECIMAL(14,3) NULL,
  new_value  DECIMAL(14,3) NULL,
  KEY te_economy_change_key (`key`, revision),
  KEY te_economy_change_revision (revision)
);
