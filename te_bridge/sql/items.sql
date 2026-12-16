-- te_bridge: items published by the panel (docs/items.md).
--
-- te_bridge runs this file at every start (server/core/schema.lua), so every statement must be
-- repeatable. Columns added later stand in the CREATE for new installs and in Schema.COLUMNS of
-- server/core/schema.lua for tables an older bridge created (MySQL has no ADD COLUMN IF NOT EXISTS). The panel writes te_items, te_bridge_actions and the key items.published_revision in
-- te_bridge_state; te_bridge writes te_item_report and the other state keys. The panel's tests load
-- the same file, so a column changed here must change in BridgeItemStore as well.

CREATE TABLE IF NOT EXISTS te_items (
    name         VARCHAR(64)  NOT NULL,
    label        VARCHAR(100) NOT NULL,
    weight       INT          NOT NULL DEFAULT 0,
    stackable    TINYINT(1)   NOT NULL DEFAULT 1,
    close_on_use TINYINT(1)   NOT NULL DEFAULT 1,
    description  TEXT         NULL,
    degrade      INT          NULL,
    image        VARCHAR(255) NULL,
    -- further fields of the inventory as JSON (consume, client, server …); vectors as {"__vec":[x,y,z]}
    data         LONGTEXT     NULL,
    -- raw Lua fields with code, only from a server that allows it; written in a guarded block (docs/items.md)
    code         LONGTEXT     NULL,
    revision     INT          NOT NULL DEFAULT 0,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Mailbox panel -> te_bridge. The bridge picks up pending rows every few seconds and answers in
-- status (done | error) and result.
CREATE TABLE IF NOT EXISTS te_bridge_actions (
    id         INT          NOT NULL AUTO_INCREMENT,
    area       VARCHAR(32)  NOT NULL,
    action     VARCHAR(32)  NOT NULL,
    payload    TEXT         NULL,
    actor      VARCHAR(120) NULL,
    status     VARCHAR(16)  NOT NULL DEFAULT 'pending',
    result     VARCHAR(500) NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    done_at    DATETIME     NULL,
    PRIMARY KEY (id),
    KEY te_bridge_actions_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- What the running inventory knows, written by te_bridge after the inventory started and after
-- every reload. registered = the inventory has the item now; the in_* columns say where it is
-- defined (hand-made file, file of the panel, te_items). definition = the hand-made definition as
-- JSON without functions, for the import; has_code = it contains functions; code_error = why the
-- code of an item from te_items did not load (syntax check of the bridge or the guarded block).
CREATE TABLE IF NOT EXISTS te_item_report (
    name          VARCHAR(64)  NOT NULL,
    registered    TINYINT(1)   NOT NULL DEFAULT 0,
    in_hand_file  TINYINT(1)   NOT NULL DEFAULT 0,
    in_panel_file TINYINT(1)   NOT NULL DEFAULT 0,
    in_bridge     TINYINT(1)   NOT NULL DEFAULT 0,
    label         VARCHAR(100) NULL,
    weight        INT          NULL,
    stackable     TINYINT(1)   NULL,
    close_on_use  TINYINT(1)   NULL,
    description   TEXT         NULL,
    definition    LONGTEXT     NULL,
    has_code      TINYINT(1)   NOT NULL DEFAULT 0,
    code_error    VARCHAR(500) NULL,
    reported_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Key/value state of the bridge: items.registry, items.applied_revision, items.loaded_revision,
-- items.stub, items.reported_at, items.error, resources.state (JSON), resources.paths (JSON),
-- resources.scanned_at (epoch seconds);
-- items.published_revision and resources.watch are written by the panel.
CREATE TABLE IF NOT EXISTS te_bridge_state (
    state_key   VARCHAR(64)  NOT NULL,
    state_value VARCHAR(500) NULL,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (state_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
