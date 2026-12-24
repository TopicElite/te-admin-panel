-- Tables of the bridge in the game database, which has no migration tool: sql/*.sql runs at every start
-- (CREATE TABLE IF NOT EXISTS; the panel's tests load the same files). A column added later goes into
-- the CREATE and into Schema.COLUMNS, which adds it to tables an older bridge created; MySQL knows no
-- ADD COLUMN IF NOT EXISTS.

Schema = { ready = false }

local FILES = { "sql/items.sql", "sql/config.sql" }

--- Columns added after the first version of a table: { table, column, definition }.
Schema.COLUMNS = {
    { "te_items", "code", "LONGTEXT NULL AFTER data" },
    { "te_item_report", "code_error", "VARCHAR(500) NULL AFTER has_code" },
}

local function ensureColumns()
    for _, c in ipairs(Schema.COLUMNS) do
        local rows = Db.await(
            "SELECT COUNT(*) AS n FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
            { c[1], c[2] }
        )
        if rows == nil then return false end
        if (tonumber(rows[1] and rows[1].n) or 0) == 0 then
            if Db.await(("ALTER TABLE %s ADD COLUMN %s %s"):format(c[1], c[2], c[3]), {}) == nil then
                errorPrint("schema: cannot add column %s.%s (rights of the database user?)", c[1], c[2])
                return false
            end
            consolePrint("schema: column %s.%s added", c[1], c[2])
        end
    end
    return true
end

--- The statements of a file: comment lines dropped, split at a semicolon that ends a line.
local function statements(text)
    local lines = {}
    for line in (text .. "\n"):gmatch("(.-)\r?\n") do
        if not line:match("^%s*%-%-") then lines[#lines + 1] = line end
    end
    local list = {}
    for statement in (table.concat(lines, "\n") .. "\n"):gmatch("(.-);%s*\n") do
        statement = statement:match("^%s*(.-)%s*$")
        if statement ~= "" then list[#list + 1] = statement end
    end
    return list
end

--- Creates the tables. Call from a thread; false when a statement failed (logged).
function Schema.ensure()
    local resource = GetCurrentResourceName()
    for _, file in ipairs(FILES) do
        local text = LoadResourceFile(resource, file)
        if not text then
            errorPrint("schema file %s is missing", file)
            return false
        end
        for _, statement in ipairs(statements(text)) do
            if Db.await(statement, {}) == nil then
                errorPrint("schema %s: statement failed (rights of the database user?)", file)
                return false
            end
        end
    end
    if not ensureColumns() then return false end
    Schema.ready = true
    return true
end

--- Upsert of one key in te_bridge_state; nil deletes the key (a nil parameter would leave a hole).
function Schema.setState(key, value)
    if value == nil then
        return Db.await("DELETE FROM te_bridge_state WHERE state_key = ?", { key }) ~= nil
    end
    return Db.await(
        "INSERT INTO te_bridge_state (state_key, state_value) VALUES (?, ?) ON DUPLICATE KEY UPDATE state_value = VALUES(state_value)",
        { key, tostring(value):sub(1, 500) }
    ) ~= nil
end

function Schema.getState(key)
    local rows = Db.await("SELECT state_value FROM te_bridge_state WHERE state_key = ?", { key })
    return type(rows) == "table" and rows[1] and rows[1].state_value or nil
end

-- Everything that uses these tables waits for Schema.ready; when a statement fails it stays off.
Citizen.CreateThread(function()
    if Schema.ensure() then debugPrint("tables of the bridge are ready") end
end)
