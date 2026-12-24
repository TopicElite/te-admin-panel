-- Table setup in the game database for resources that create their own tables (no migration tool there).
-- Load on the server after oxmysql and call from a thread (the functions wait for MySQL):
--
--   server_scripts { '@oxmysql/lib/MySQL.lua', '@te_bridge/imports/schema.lua', ... }
--
--   local schema = TESchema.new({ error = Log.error, warn = Log.warn, info = Log.info })   -- printf-style
--   local ok = schema:ensureTable({ name = 'my_table', create = 'CREATE TABLE ...',
--                                   columns = { { name = 'x', definition = 'INT NOT NULL DEFAULT 0' } },
--                                   required = { 'id', 'x' } })
--   schema:ensureColumns('owned_vehicles', { ... }, { foreign = true })
--   schema:ensureIndex('owned_vehicles', { name = 'idx_x', columns = '`x`' })
--   if not schema.ok then ... end            -- false after the first failed step; schema.failures lists them
--
-- Plain CREATE TABLE IF NOT EXISTS lists (no migration):
--
--   if not TESchema.new():runStatements(SCHEMA) then return end    -- each failure logged with its table
--   ready = true
--
-- A failed setup must leave the resource inactive: do not set the ready flag, do not start loops on the
-- tables. TESchema:runStatements prints one closing line that says so.
--
-- Rules, so a start never hangs or breaks silently:
--   * every query runs in pcall; a failure is logged with the table/column and the database error, the step
--     counts as failed, and the remaining steps still run (one log names every problem at once)
--   * a column that exists with another type is accepted with a warning and never retyped: on a foreign
--     table (framework, other scripts) it belongs to someone else, on our own table ALTER would risk data
--   * a missing index is only a warning, it costs speed, not function
--   * no "IF NOT EXISTS" in ALTER/INDEX: MySQL does not know it, information_schema is asked instead

TESchema = {}
TESchema.__index = TESchema

local resource = GetCurrentResourceName()

local function printer(colour, label)
    return function(fmt, ...)
        local ok, text = pcall(string.format, fmt, ...)
        print(('^%d[%s] %s:^7 %s'):format(colour, resource, label, ok and text or tostring(fmt)))
    end
end

-- The base type of a column definition, as information_schema.COLUMNS.DATA_TYPE names it.
local ALIASES = { integer = 'int', boolean = 'tinyint', bool = 'tinyint', numeric = 'decimal', dec = 'decimal' }

function TESchema.baseType(definition)
    local word = tostring(definition or ''):match('^%s*([%a_]+)')
    if not word then return nil end
    word = word:lower()
    return ALIASES[word] or word
end

-- MariaDB stores JSON as LONGTEXT with a JSON_VALID check, so information_schema reports longtext for a json column.
local SAME = { json = { longtext = true } }

--- Whether a column of type `actual` (information_schema) is what `wanted` (baseType) asks for.
function TESchema.sameType(wanted, actual)
    return wanted == actual or (SAME[wanted] ~= nil and SAME[wanted][actual] == true)
end

--- A new run. log = { error, warn, info } with string.format arguments; missing ones print to the console.
function TESchema.new(log)
    log = log or {}
    return setmetatable({
        log = {
            error = log.error or printer(1, 'error'),
            warn = log.warn or printer(3, 'warn'),
            info = log.info or printer(2, 'info'),
        },
        ok = true,
        failures = {},
    }, TESchema)
end

function TESchema:fail(fmt, ...)
    self.ok = false
    local ok, text = pcall(string.format, fmt, ...)
    self.failures[#self.failures + 1] = ok and text or tostring(fmt)
    self.log.error(fmt, ...)
    return false
end

-- One query; nil plus the error when it failed.
local function query(kind, sql, params)
    local ok, result = pcall(MySQL[kind].await, sql, params or {})
    if not ok then return nil, tostring(result) end
    return result
end

--- true/false, or nil when the database could not be asked.
function TESchema:tableExists(name)
    local count, err = query('scalar', [[
        SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
    ]], { name })
    if err then
        self:fail('cannot read whether table %s exists: %s', name, err)
        return nil
    end
    return (tonumber(count) or 0) > 0
end

--- { [column] = data_type } of a table (empty when it is missing), or nil when the database could not be asked.
function TESchema:columns(tableName)
    local rows, err = query('query', [[
        SELECT COLUMN_NAME AS name, DATA_TYPE AS type FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
    ]], { tableName })
    if err then
        self:fail('cannot read the columns of %s: %s', tableName, err)
        return nil
    end
    local list = {}
    for _, row in ipairs(rows or {}) do list[row.name] = tostring(row.type or ''):lower() end
    return list
end

--- Runs one statement; false (logged) when it failed.
function TESchema:run(label, sql, params)
    local _, err = query('update', sql, params)
    if err then return self:fail('%s failed: %s', label, err) end
    self.log.info('%s', label)
    return true
end

--- Adds the missing columns. A column that exists with another type is kept and reported as a warning.
--- options.foreign = true: the table belongs to someone else (framework, other script), said in the warning.
function TESchema:ensureColumns(tableName, columns, options)
    local have = self:columns(tableName)
    if not have then return false end
    local success = true
    for _, column in ipairs(columns or {}) do
        local actual = have[column.name]
        local wanted = TESchema.baseType(column.definition)
        if not actual then
            success = self:run(('column %s.%s created'):format(tableName, column.name),
                ('ALTER TABLE `%s` ADD COLUMN `%s` %s'):format(tableName, column.name, column.definition)) and success
        elseif wanted and not TESchema.sameType(wanted, actual) then
            self.log.warn('column %s.%s is %s, expected %s – kept as it is%s', tableName, column.name, actual,
                wanted, (options and options.foreign) and ' (it belongs to the table of another script)' or '')
        end
    end
    return success
end

--- Creates a missing index; only a warning when that fails.
function TESchema:ensureIndex(tableName, index)
    local count, err = query('scalar', [[
        SELECT COUNT(*) FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?
    ]], { tableName, index.name })
    if err then
        self.log.warn('cannot read index %s on %s: %s', index.name, tableName, err)
        return false
    end
    if (tonumber(count) or 0) > 0 then return true end
    local _, failed = query('update', ('CREATE INDEX `%s` ON `%s` (%s)'):format(index.name, tableName, index.columns))
    if failed then
        self.log.warn('index %s on %s not created: %s', index.name, tableName, failed)
        return false
    end
    self.log.info('index %s on %s created', index.name, tableName)
    return true
end

--- Creates the table or adds its missing columns, then checks the columns the code needs.
--- definition = { name, create, columns = { { name, definition } }, required = { column names } }
function TESchema:ensureTable(definition)
    local exists = self:tableExists(definition.name)
    if exists == nil then return false end
    if not exists then
        if not self:run(('table %s created'):format(definition.name), definition.create) then return false end
    elseif not self:ensureColumns(definition.name, definition.columns) then
        return false
    end
    if not definition.required or #definition.required == 0 then return true end

    local have = self:columns(definition.name)
    if not have then return false end
    local missing = {}
    for _, column in ipairs(definition.required) do
        if not have[column] then missing[#missing + 1] = column end
    end
    if #missing == 0 then return true end
    return self:fail("table %s exists but lacks %s – it belongs to another script or is incomplete, rename or drop it",
        definition.name, table.concat(missing, ', '))
end

--- "table <name>" for a CREATE/ALTER statement, else its start.
function TESchema.label(sql)
    local text = tostring(sql)
    local name = text:match("[Tt][Aa][Bb][Ll][Ee]%s+[Ii][Ff]%s+[Nn][Oo][Tt]%s+[Ee][Xx][Ii][Ss][Tt][Ss]%s+`?([%w_]+)")
        or text:match("[Tt][Aa][Bb][Ll][Ee]%s+`?([%w_]+)")
    if name then return "table " .. name end
    return (text:gsub("%s+", " "):match("^%s*(.-)%s*$"):sub(1, 60))
end

--- Runs plain statements (CREATE TABLE IF NOT EXISTS ...) one after another; a failing one is logged with
--- its table and the rest still run. false when any failed - the closing error line says the resource
--- stays inactive, the caller must then not set its ready flag.
function TESchema:runStatements(list)
    local before = #self.failures
    for _, sql in ipairs(list or {}) do
        local _, err = query("query", sql)
        if err then self:fail("%s could not be created: %s", TESchema.label(sql), err) end
    end
    local failed = #self.failures - before
    if failed == 0 then return true end
    self.log.error("%d database statement(s) failed - %s stays inactive until they are fixed (rights of the " ..
        "database user?), then restart it", failed, resource)
    return false
end
