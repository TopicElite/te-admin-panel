-- Runs te_bridge/server/items/oxfiles.lua outside of FiveM (CI job "Lua": lua5.3 from the luacheck image).
-- Checks the guarded blocks of items with code: a broken item switches off only itself, is named, and
-- the other items load. Start from the repository root: lua5.3 src/test/lua/oxfiles_guard_test.lua

local saved = {}
local writes = 0
local events = {}

-- The natives oxfiles.lua uses, as far as this test needs them. Files are kept per resource and path:
-- te_bridge may only write into its own folder (FXServer refuses SaveResourceFile into other resources).
GetCurrentResourceName = function() return "te_bridge" end
GetResourceState = function() return "started" end
LoadResourceFile = function(resource, path) return saved[resource .. "/" .. path] end
SaveResourceFile = function(resource, path, text)
    if resource ~= "te_bridge" then return false end
    saved[resource .. "/" .. path] = text
    writes = writes + 1
    return true
end

dofile("te_bridge/server/items/luadata.lua")
dofile("te_bridge/server/items/oxfiles.lua")

local failures = 0
local function check(ok, what)
    if ok then
        print("ok   " .. what)
    else
        failures = failures + 1
        print("FAIL " .. what)
    end
end

local rows = {
    { name = "water", label = "Wasser", weight = 500, stackable = true, closeOnUse = true },
    {
        name = "radio", label = "Funk", weight = 200, stackable = false, closeOnUse = true, image = "radio2.png",
        data = { client = { export = "radio.use" } },
        code = "client = { add = function() return 'added' end },\nbuttons = { { label = 'An', action = function(slot) return slot end } },",
    },
    { name = "broken", label = "Kaputt", weight = 1, stackable = true, closeOnUse = true, code = "buttons = { function( }," },
    { name = "throws", label = "Wirft", weight = 1, stackable = true, closeOnUse = true, code = "x = error('boom')," },
}

check(OxFiles.BRIDGE_FILE == "generated/ox_items.lua", "the bridge file lives in te_bridge/generated")
check(OxFiles.writtenRevision() == nil, "no revision before the first write")

local ok, problems, changed = OxFiles.write(rows, 7)
check(ok and changed, "the file is written")
check(saved["te_bridge/generated/ox_items.lua"] ~= nil, "into the folder of te_bridge")
check(problems.broken ~= nil, "the syntax error is reported before writing")
check(problems.radio == nil and problems.water == nil, "valid code is not reported")
check(problems.throws == nil, "a runtime error is not a syntax error")

local text = saved["te_bridge/" .. OxFiles.BRIDGE_FILE]
check(text:find("(revision 7)", 1, true) ~= nil, "the header carries the revision")
check(OxFiles.writtenRevision() == 7, "the revision is read back")

-- Load it the way ox_inventory does: an environment of its own, server side.
local env = {
    load = load, pcall = pcall, pairs = pairs, type = type, tostring = tostring, error = error,
    print = function() end,
    IsDuplicityVersion = function() return true end,
    TriggerEvent = function(name, item, err) events[#events + 1] = { name = name, item = item, err = err } end,
}
local chunk = assert(load(text, "=te_bridge_items.lua", "t", env))
local items = chunk()

check(type(items) == "table", "the file returns the item table")
check(items.water and items.water.label == "Wasser", "a plain item loads")
check(items.radio and items.radio.label == "Funk" and items.radio.weight == 200, "the columns of a code item load")
check(items.radio and items.radio.client.image == "radio2.png", "the image column stays")
check(items.radio and items.radio.client.export == "radio.use", "the data part stays next to the code")
check(items.radio and items.radio.client.add() == "added", "code inside a table is merged into it")
check(items.radio and items.radio.buttons[1].action(3) == 3, "the functions work")
check(items.broken == nil, "an item whose code does not compile is left out")
check(items.throws == nil, "an item whose code fails at load is left out")

local named = {}
for _, e in ipairs(events) do
    if e.name == "te_bridge:itemCodeError" then named[e.item] = e.err end
end
check(named.broken ~= nil and named.throws ~= nil, "both broken items are reported to te_bridge")
check(named.throws and named.throws:find("boom", 1, true) ~= nil, "with the error")
check(named.radio == nil, "the working item is not reported")

-- The same text is not written again (a start of te_bridge keeps its packed file current).
local before = writes
local again, _, changedAgain = OxFiles.write(rows, 7)
check(again and not changedAgain and writes == before, "an unchanged file is not written again")

-- Without code the file stays a plain return.
OxFiles.write({ rows[1] }, 8)
check(saved["te_bridge/" .. OxFiles.BRIDGE_FILE]:find("guarded(", 1, true) == nil, "no guard without code")

-- The stub: the current one loads the file of te_bridge, the first one (data/te_bridge_items.lua) is outdated.
local stub = assert(io.open("te_bridge/stubs/ox_inventory/data/items.lua")):read("a")
saved["ox_inventory/data/items.lua"] = stub
check(OxFiles.stubState() == "ok", "the stub of te_bridge is recognised")
saved["ox_inventory/data/items.lua"] = "for _, f in ipairs({ 'te_bridge_items' }) do end return {}"
check(OxFiles.stubState() == "outdated", "the first stub is outdated")
saved["ox_inventory/data/items.lua"] = "return {}"
check(OxFiles.stubState() == "missing", "a hand-made file is not the stub")

-- The stub run the way ox_inventory does, with the file of te_bridge: its items are merged in.
local function runStub(bridgeText, ownItems, stubText)
    local printed = {}
    local stubEnv = setmetatable({
        LoadResourceFile = function(resource, path)
            if resource == "te_bridge" and path == "generated/ox_items.lua" then return bridgeText end
        end,
        GetResourceState = function() return bridgeText and "started" or "stopped" end,
        lib = { load = function(name)
            if name == "data.te_own_items" then return ownItems end
            return nil
        end },
        print = function(msg) printed[#printed + 1] = msg end,
        IsDuplicityVersion = function() return false end,
    }, { __index = _G })
    stubEnv._ENV = stubEnv
    local result = assert(load(stubText or stub, "=items.lua", "t", stubEnv))()
    return result, printed
end
local merged = runStub(saved["te_bridge/" .. OxFiles.BRIDGE_FILE])
check(merged.water and merged.water.label == "Wasser", "the stub loads the items of te_bridge")
local empty, printed = runStub(nil)
check(next(empty) == nil and #printed == 1, "without te_bridge the stub warns and loads nothing")

-- The former data/items.lua, renamed to data/te_own_items.lua: its items load unchanged and win over
-- the file of te_bridge; the table of the stub wins over them, without a warning.
local withTable = stub:gsub("return merge {%s*}%s*$", "return merge {\n    ['bread'] = { label = 'Brot vom Stub' },\n}\n")
local own = { bread = { label = "Brot" }, burger = { label = "Burger" }, water = { label = "Eigenes Wasser" } }
local mergedOwn, printedOwn = runStub(saved["te_bridge/" .. OxFiles.BRIDGE_FILE], own, withTable)
check(mergedOwn.burger and mergedOwn.burger.label == "Burger", "the items of te_own_items.lua load")
check(mergedOwn.water.label == "Eigenes Wasser", "a hand-made item of te_own_items.lua wins over te_bridge")
check(mergedOwn.bread.label == "Brot vom Stub", "the table of the stub wins over te_own_items.lua")
local warned = 0
for _, msg in ipairs(printedOwn) do
    if msg:find('"water"', 1, true) then warned = warned + 1 end
    check(msg:find('"bread"', 1, true) == nil, "no warning for the stub table over te_own_items.lua")
end
check(warned == 1, "the item made by hand and in te_bridge is named")

-- The sources of the bridge file skip the guarded items instead of running their code.
local sources = OxFiles.sources()
check(sources.bridge.water ~= nil, "reading the sources still works")

-- te_own_items.lua counts as hand-made; data/items.lua wins over it.
saved["ox_inventory/data/items.lua"] = "return { bread = { label = 'Brot vom Stub' } }"
saved["ox_inventory/data/te_own_items.lua"] = "return { bread = { label = 'Brot' }, burger = { label = 'Burger' } }"
local withOwn = OxFiles.sources()
check(withOwn.hand.burger and withOwn.hand.burger.label == "Burger", "te_own_items.lua is a hand-made source")
check(withOwn.hand.bread.label == "Brot vom Stub", "data/items.lua wins over te_own_items.lua")
check(withOwn.errors.hand == nil, "both load without error")
saved["ox_inventory/data/te_own_items.lua"] = "return {"
local brokenOwn = OxFiles.sources()
check(brokenOwn.hand.bread ~= nil, "a broken te_own_items.lua keeps data/items.lua")
check(brokenOwn.errors.hand and tostring(brokenOwn.errors.hand):find("te_own_items", 1, true) ~= nil,
    "and names the broken file")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
