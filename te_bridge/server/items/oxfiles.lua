-- Item files of ox_inventory. It reads data/items.lua once at its start, on the server and on every
-- client, and cannot add an item later. The bridge writes its items into generated/ox_items.lua (a
-- resource may only write into its own folder), which the stub data/items.lua loads. The clients get
-- the file packed at the start of te_bridge, so a new revision needs a server restart with te_bridge
-- started before ox_inventory. docs/items.md

OxFiles = {}

local RESOURCE = "ox_inventory"
local SELF = GetCurrentResourceName()
OxFiles.HAND_FILE = "data/items.lua"
-- the former data/items.lua, renamed when the stub took its place; hand-made like data/items.lua
OxFiles.OWN_FILE = "data/te_own_items.lua"
OxFiles.PANEL_FILE = "data/te_panel_items.lua"
OxFiles.BRIDGE_FILE = "generated/ox_items.lua"
-- A data/items.lua without this path never sees the items of the database. The first stub loaded a
-- file inside ox_inventory and must be copied again.
local STUB_MARKER = "generated/ox_items.lua"
local OLD_STUB_MARKER = "te_bridge_items"

function OxFiles.present()
    return GetResourceState(RESOURCE) ~= "missing"
end

function OxFiles.started()
    return GetResourceState(RESOURCE) == "started"
end

--- true while ox_inventory starts and reads its item files.
function OxFiles.loading()
    return GetResourceState(RESOURCE) == "starting"
end

local function read(path)
    return LoadResourceFile(RESOURCE, path)
end

local function readOwn()
    return LoadResourceFile(SELF, OxFiles.BRIDGE_FILE)
end

--- "ok" when data/items.lua is the stub, "outdated" for the first stub (loads a file in
--- ox_inventory/data), "missing" when it does not load the bridge file at all.
function OxFiles.stubState()
    local text = read(OxFiles.HAND_FILE)
    if not text then return "missing" end
    if text:find(STUB_MARKER, 1, true) then return "ok" end
    return text:find(OLD_STUB_MARKER, 1, true) and "outdated" or "missing"
end

--- Runs an item file of ox_inventory in an empty environment and returns its table, nil + error when
--- it does not load. lib.load answers nil here, so the stub gives only the hand-made items.
local function sandboxed(path, text)
    text = text or read(path)
    if not text then return {} end
    local env = {
        vector2 = vector2, vector3 = vector3, vector4 = vector4,
        vec2 = vector2, vec3 = vector3, vec4 = vector4, vec = vec,
        joaat = joaat, GetHashKey = GetHashKey,
        math = math, string = string, table = table,
        pairs = pairs, ipairs = ipairs, next = next, type = type, select = select,
        tostring = tostring, tonumber = tonumber, pcall = pcall, error = error, setmetatable = setmetatable,
        print = function() end,
        -- items with code are not run: they come back as missing, their data is in te_items
        load = function() return nil, "not run while reading the sources" end,
        GetResourceState = function() return "stopped" end,
        LoadResourceFile = function() return nil end,
        lib = { load = function() return nil end },
        exports = setmetatable({}, { __index = function() return {} end }),
    }
    local chunk, err = load(text, ("@@%s/%s"):format(RESOURCE, path), "t", env)
    if not chunk then return nil, err end
    local ok, result = pcall(chunk)
    if not ok then return nil, result end
    return type(result) == "table" and result or {}, nil
end

--- The item tables of the three sources: hand-made (data/items.lua, then data/te_own_items.lua for
--- names data/items.lua does not have, as the stub merges them), the file of the panel and the file
--- of the bridge. A source that does not load comes back empty with its error.
function OxFiles.sources()
    local hand, handErr = sandboxed(OxFiles.HAND_FILE)
    local own, ownErr = sandboxed(OxFiles.OWN_FILE)
    if hand and own then
        for name, item in pairs(own) do
            if hand[name] == nil then hand[name] = item end
        end
    end
    if ownErr then
        handErr = handErr and (tostring(handErr) .. "; " .. OxFiles.OWN_FILE .. ": " .. tostring(ownErr))
            or (OxFiles.OWN_FILE .. ": " .. tostring(ownErr))
    end
    local panel, panelErr = sandboxed(OxFiles.PANEL_FILE)
    local bridge, bridgeErr = sandboxed(OxFiles.BRIDGE_FILE, readOwn() or "return {}")
    return {
        hand = hand or {}, panel = panel or {}, bridge = bridge or {},
        errors = { hand = handErr, panel = panelErr, bridge = bridgeErr },
    }
end

--- Revision in the header of the bridge file, nil when there is none.
function OxFiles.writtenRevision()
    local text = readOwn()
    return text and tonumber(text:match("%(revision (%d+)%)")) or nil
end

--- One row of te_items as an ox_inventory item. The columns win over the same keys in `data`.
function OxFiles.itemOf(row)
    local item = type(row.data) == "table" and row.data or {}
    item.label = row.label
    item.weight = row.weight
    item.stack = row.stackable
    item.close = row.closeOnUse
    item.description = row.description
    item.degrade = row.degrade
    if row.image then
        item.client = type(item.client) == "table" and item.client or {}
        item.client.image = row.image
    end
    return item
end

-- In front of the items with code: each is compiled and run on its own, so a broken item leaves out
-- only itself and is named in the console (on the server also te_bridge:itemCodeError).
-- ⚠️ The panel's file route has the same helper (LuaGeneratorService.GUARD); a test keeps both equal.
OxFiles.GUARD = [==[
-- Items with code: each in its own guarded block. A broken item is left out and named in the console.
local function guarded(name, base, source)
	local chunk, err = load('return {\n' .. source .. '\n}', '@item:' .. name, 't', _ENV)
	local ok, extra = chunk ~= nil, err
	if chunk then ok, extra = pcall(chunk) end
	if not ok or type(extra) ~= 'table' then
		print(('^1[te_bridge] item "%s" is switched off, its code does not load: %s^0'):format(name, tostring(extra)))
		if type(IsDuplicityVersion) == 'function' and IsDuplicityVersion() and type(TriggerEvent) == 'function' then
			TriggerEvent('te_bridge:itemCodeError', name, tostring(extra))
		end
		return
	end
	local item = base or {}
	for key, value in pairs(extra) do
		if type(value) == 'table' and type(item[key]) == 'table' then
			for k, v in pairs(value) do item[key][k] = v end
		else
			item[key] = value
		end
	end
	items[name] = item
end
]==]

--- Lua long string around text, with a level that does not occur in it.
local function longString(text)
    local level = 1
    while text:find("]" .. ("="):rep(level) .. "]", 1, true) or text:sub(-(level + 1)) == "]" .. ("="):rep(level) do
        level = level + 1
    end
    local eq = ("="):rep(level)
    return "[" .. eq .. "[\n" .. text .. "\n]" .. eq .. "]"
end

--- nil when the code of an item compiles, otherwise the error; load only compiles. The panel checks
--- the same when saving, this is the authority (CfxLua).
function OxFiles.codeProblem(name, code)
    local chunk, err = load("return {\n" .. code .. "\n}", "@item:" .. name, "t", {})
    if chunk then return nil end
    return tostring(err)
end

--- Writes generated/ox_items.lua: the plain items, then the rows with code in guarded blocks (also those
--- that do not compile, they switch off only themselves). Returns ok, { [name] = compile error } and
--- whether the file changed; the same text is not written again, so a start of te_bridge does not make
--- its own packed file look outdated.
function OxFiles.write(rows, revision)
    local items, guarded, problems = {}, {}, {}
    for _, row in ipairs(rows) do
        if type(row.code) == "string" and row.code ~= "" then
            guarded[#guarded + 1] = row
            problems[row.name] = OxFiles.codeProblem(row.name, row.code)
        else
            items[row.name] = OxFiles.itemOf(row)
        end
    end
    local parts = {
        ("-- Generated by te_bridge from the table te_items (revision %d). Do not edit: every\n"):format(revision),
        "-- publication from the panel overwrites this file. Items you keep by hand belong in ox_inventory/data/items.lua.\n",
    }
    if #guarded == 0 then
        parts[#parts + 1] = "return " .. LuaData.toLua(items) .. "\n"
    else
        parts[#parts + 1] = "local items = " .. LuaData.toLua(items) .. "\n\n" .. OxFiles.GUARD .. "\n"
        for _, row in ipairs(guarded) do
            parts[#parts + 1] = ("guarded(%q, %s, %s)\n"):format(row.name, LuaData.toLua(OxFiles.itemOf(row)), longString(row.code))
        end
        parts[#parts + 1] = "\nreturn items\n"
    end
    local text = table.concat(parts)
    if readOwn() == text then return true, problems, false end
    local ok = SaveResourceFile(SELF, OxFiles.BRIDGE_FILE, text, -1)
    return ok ~= false, problems, ok ~= false
end

--- Items ox_inventory knows right now (server side: label, weight, stack, close, description).
--- nil while it is not started or not ready.
function OxFiles.registered()
    if not OxFiles.started() then return nil end
    local ok, items = pcall(function() return exports[RESOURCE]:Items() end)
    if not ok or type(items) ~= "table" or next(items) == nil then return nil end
    return items
end
