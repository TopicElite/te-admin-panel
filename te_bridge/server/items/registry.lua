-- Items of the panel (table te_items, action items.reload) handed to the inventory: ox_inventory through
-- generated/ox_items.lua (after the next server restart), qb-core live, es_extended through its table
-- `items` (after its next start). What the inventory knows goes into te_item_report, from which the
-- panel shows each item as active, waiting for a restart or in conflict. docs/items.md

Items = {}

local OX = "ox_inventory"
local OX_START_WAIT_MS = 60000
local READY_WAIT_MS = 30000
local REPORT_BATCH = 50

local running = false

-- What the clients have: the file is packed for them when te_bridge starts, a later write reaches them
-- only with the next start. Read before the first write.
local packedRevision = OxFiles.writtenRevision()

-- [name] = why the code of an item does not load, from the check before writing and from the
-- guarded block in ox_inventory
local codeErrors = {}

AddEventHandler("te_bridge:itemCodeError", function(name, err)
    if type(name) ~= "string" then return end
    codeErrors[name] = tostring(err or "error"):sub(1, 500)
    errorPrint("item %s: its code does not load, the item is switched off: %s", name, codeErrors[name])
end)

--- One apply or report at a time; the start, the mailbox and the start of ox_inventory may meet.
local function exclusive(fn, ...)
    while running do Citizen.Wait(200) end
    running = true
    local results = table.pack(pcall(fn, ...))
    running = false
    if not results[1] then error(results[2], 0) end
    return table.unpack(results, 2, results.n)
end

local function waitFor(fn, timeoutMs)
    local deadline = GetGameTimer() + timeoutMs
    repeat
        local value = fn()
        if value then return value end
        Citizen.Wait(500)
    until GetGameTimer() > deadline
    return nil
end

local function bool(value)
    return value == true or value == 1 or value == "1"
end

--- The rows of te_items, nil when the table cannot be read.
local function loadRows()
    local rows = Db.await(
        "SELECT name, label, weight, stackable, close_on_use, description, degrade, image, data, code, revision FROM te_items ORDER BY name",
        {}
    )
    if rows == nil then return nil end
    local list = {}
    for _, r in ipairs(rows) do
        local data = nil
        if type(r.data) == "string" and r.data ~= "" then
            local ok, decoded = pcall(json.decode, r.data)
            if ok and type(decoded) == "table" then
                data = decoded
            else
                errorPrint("te_items %s: column data is not a JSON object, ignored", tostring(r.name))
            end
        end
        list[#list + 1] = {
            name = r.name,
            label = r.label,
            weight = tonumber(r.weight) or 0,
            stackable = bool(r.stackable),
            closeOnUse = bool(r.close_on_use),
            description = r.description,
            degrade = tonumber(r.degrade),
            image = r.image,
            data = data,
            code = type(r.code) == "string" and r.code ~= "" and r.code or nil,
            revision = tonumber(r.revision) or 0,
        }
    end
    return list
end

--- Where items go on this server: "ox_inventory", the name of a framework adapter that can
--- register items, or nil.
function Items.registry()
    if OxFiles.present() then return OX end
    local adapter = Framework.get()
    if adapter and adapter.registerItems then return adapter.name end
    return nil
end

local function normalizeOx(item)
    return { label = item.label, weight = item.weight, stack = item.stack, close = item.close, description = item.description }
end

local function definitionOf(item)
    if type(item) ~= "table" then return nil, false end
    local data, dropped = LuaData.toJson(item)
    local ok, text = pcall(json.encode, data)
    if not ok then return nil, true end
    return text, dropped
end

local function reportRow(name, live, sources, row, codeError)
    local handItem = sources.hand[name]
    local base = live or handItem or sources.panel[name]
    local definition, hasCode = nil, false
    if handItem then definition, hasCode = definitionOf(handItem) end
    if base == nil and row then
        base = { label = row.label, weight = row.weight, stack = row.stackable, close = row.closeOnUse, description = row.description }
    end
    base = base or {}
    -- no nil: a hole would shift the parameters of the INSERT (oxmysql takes a Lua array)
    return {
        tostring(name):sub(1, 64),
        live ~= nil,
        handItem ~= nil,
        sources.panel[name] ~= nil,
        row ~= nil,
        tostring(base.label or name):sub(1, 100),
        math.tointeger(tonumber(base.weight)) or 0,
        base.stack ~= false,
        base.close ~= false,
        type(base.description) == "string" and base.description or "",
        definition or "",
        hasCode == true,
        codeError or "",
    }
end

--- Weapons, ammunition and the alias `cash` come from data/weapons.lua and ox_inventory itself.
local function ownItem(name, item, sources, rows)
    if sources.hand[name] or sources.panel[name] or rows[name] then return true end
    if type(item) ~= "table" then return false end
    if item.name and item.name ~= name then return false end
    return not (item.weapon or item.ammo or item.component or item.tint)
end

--- Writes te_item_report: what the inventory knows now and where each item is defined.
function Items.report()
    local registry = Items.registry()
    local rowsList = loadRows() or {}
    local rows = {}
    for _, r in ipairs(rowsList) do rows[r.name] = r end

    -- the stub state belongs to every report, also on a server without items in te_items
    Schema.setState("items.stub", registry == OX and OxFiles.stubState() or "n/a")

    local live = {}
    local sources = { hand = {}, panel = {} }
    if registry == OX then
        local items = waitFor(OxFiles.registered, READY_WAIT_MS) or {}
        for name, item in pairs(items) do live[name] = item end
        local files = OxFiles.sources()
        sources.hand, sources.panel = files.hand, files.panel
        if files.errors.hand then
            Schema.setState("items.error", "hand-made items do not load: " .. tostring(files.errors.hand))
        end
    elseif registry then
        for name, item in pairs(Framework.call("registeredItems") or {}) do
            live[name] = item
            if not rows[name] then sources.hand[name] = item end
        end
    end

    local names = {}
    for name, item in pairs(live) do
        if ownItem(name, item, sources, rows) then names[name] = true end
    end
    for name in pairs(sources.hand) do names[name] = true end
    for name in pairs(sources.panel) do names[name] = true end
    for name in pairs(rows) do names[name] = true end

    local queries = { { query = "DELETE FROM te_item_report", values = {} } }
    local batch = {}
    local function flush()
        if #batch == 0 then return end
        local placeholders, values = {}, {}
        for _, row in ipairs(batch) do
            placeholders[#placeholders + 1] = "(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULLIF(?, ''))"
            for i = 1, 13 do values[#values + 1] = row[i] end -- reportRow never returns nil
        end
        queries[#queries + 1] = {
            query = "INSERT INTO te_item_report (name, registered, in_hand_file, in_panel_file, in_bridge, label, weight, stackable, close_on_use, description, definition, has_code, code_error) VALUES "
                .. table.concat(placeholders, ", "),
            values = values,
        }
        batch = {}
    end
    local count = 0
    for name in pairs(names) do
        local item = live[name]
        local codeError = nil
        if rows[name] and rows[name].code then
            codeError = codeErrors[name]
            if not codeError and registry == OX and next(live) ~= nil and item == nil then
                codeError = "not loaded by ox_inventory (restart pending, or see its console)"
            end
        end
        batch[#batch + 1] = reportRow(name, item and normalizeOx(item) or nil, sources, rows[name], codeError)
        count = count + 1
        if #batch >= REPORT_BATCH then flush() end
    end
    flush()
    if not Db.transaction(queries) then
        errorPrint("items: report could not be written")
        return false
    end
    Schema.setState("items.reported_at", os.time())
    debugPrint("items: reported %d items (%s)", count, registry or "no inventory")
    return true
end

--- Hands te_items to the inventory. Returns ok, message for the mailbox.
function Items.apply(reason)
    local rows = loadRows()
    if not rows then return false, "te_items cannot be read" end
    local revision = tonumber(Schema.getState("items.published_revision")) or 0
    local registry = Items.registry()
    Schema.setState("items.registry", registry or "none")
    if not registry then
        local message = "no inventory found that the bridge can give items to (ox_inventory, qb-core, es_extended)"
        Schema.setState("items.error", message)
        return false, message
    end

    local message
    if registry == OX then
        -- a server that never used the database; the report still runs, the panel's import reads it
        if #rows == 0 and revision == 0 and not OxFiles.writtenRevision() then
            Items.report()
            return true, "no items in te_items"
        end
        -- ox_inventory would read half a file
        waitFor(function() return not OxFiles.loading() end, OX_START_WAIT_MS)
        local written, problems, changed = OxFiles.write(rows, revision)
        if not written then
            Schema.setState("items.error", "cannot write te_bridge/" .. OxFiles.BRIDGE_FILE)
            return false, "cannot write te_bridge/" .. OxFiles.BRIDGE_FILE
        end
        local stub = OxFiles.stubState()
        Schema.setState("items.stub", stub)
        if changed then
            message = ("%d items written to te_bridge/%s (revision %d), active after the next server restart (te_bridge before ox_inventory)")
                :format(#rows, OxFiles.BRIDGE_FILE, revision)
        else
            message = ("%d items, te_bridge/%s already holds revision %d"):format(#rows, OxFiles.BRIDGE_FILE, revision)
        end
        if (packedRevision or 0) ~= revision then
            message = message .. ("; the clients still get revision %s until te_bridge starts again"):format(packedRevision or "none")
        end
        local broken = {}
        for name, problem in pairs(problems or {}) do
            codeErrors[name] = problem:sub(1, 500)
            broken[#broken + 1] = name
        end
        if #broken > 0 then
            table.sort(broken)
            errorPrint("items: code does not compile, these items switch themselves off: %s", table.concat(broken, ", "))
            message = message .. "; code does not compile: " .. table.concat(broken, ", ")
        end
        if stub == "outdated" then
            message = message .. "; WARNING: data/items.lua is an old stub of te_bridge, copy it again, the items will not load"
        elseif stub ~= "ok" then
            message = message .. "; WARNING: data/items.lua is not the stub of te_bridge, the items will not load"
        end
    else
        Schema.setState("items.stub", "n/a")
        local withCode = 0
        for _, row in ipairs(rows) do
            if row.code then withCode = withCode + 1 end
        end
        local count, note = Framework.call("registerItems", rows)
        if count == nil then
            Schema.setState("items.error", note or "registering the items failed")
            return false, note or "registering the items failed"
        end
        message = ("%d items: %s"):format(count, note or "registered")
        if withCode > 0 then
            message = message .. ("; code of %d items ignored (only ox_inventory runs item code)"):format(withCode)
        end
    end

    Schema.setState("items.applied_revision", revision)
    Schema.setState("items.error", nil)
    debugPrint("items (%s): %s", reason, message)
    Items.report()
    return true, message
end

Actions.register("items.reload", function()
    return exclusive(Items.apply, "reload")
end)

Actions.register("items.report", function()
    local ok = exclusive(Items.report)
    return ok, ok and "reported" or "report failed"
end)

-- ox_inventory has just read the file from disk: that revision is the server's, the clients keep the
-- one packed at the start of te_bridge.
AddEventHandler("onResourceStart", function(resource)
    if resource ~= OX then return end
    -- the guarded blocks report again while ox_inventory loads
    codeErrors = {}
    local loaded = OxFiles.writtenRevision()
    if loaded and loaded ~= packedRevision then
        consolePrint("items: ox_inventory loaded revision %d, the clients get revision %s of te_bridge; "
            .. "restart the server (te_bridge before ox_inventory)", loaded, tostring(packedRevision or "none"))
    end
    Citizen.CreateThread(function()
        while not Schema.ready do Citizen.Wait(1000) end
        if loaded then Schema.setState("items.loaded_revision", loaded) end
        exclusive(Items.report)
    end)
end)

Citizen.CreateThread(function()
    while not Schema.ready do Citizen.Wait(1000) end
    Schema.setState("items.packed_revision", packedRevision)
    -- the framework needs the time to start
    Citizen.Wait(5000)
    local ok, message = exclusive(Items.apply, "start")
    if ok then debugPrint("items: %s", message) else consolePrint("items: %s", message) end
end)
