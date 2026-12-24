-- Area admin of te_bridge (integrations/areas/admin.lua) and its provider in te_staff (server/features/admintools.lua)
-- outside of FiveM: registry, right checks, cleanup when a resource stops, entry point with and without te_staff.
-- Start from the repository root: lua5.3 src/test/lua/admin_tools_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local realPrint = print
print = function() end   -- luacheck: ignore 121

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        realPrint("FAILED: " .. what)
    end
end

-- ---- stubs ----
local started = {}
local aces = {}               -- [src] = { [ace] = true }
local toClient, localEvents, handlers, exported = {}, {}, {}, {}
local invoking = "te_economy"
local staffAnswer = { open = false, rights = {}, tools = {} }

IsDuplicityVersion = function() return true end
GetResourceState = function(name) return started[name] and "started" or "stopped" end
GetResourceMetadata = function() return nil end
GetInvokingResource = function() return invoking end
GetCurrentResourceName = function() return "te_bridge" end
IsPlayerAceAllowed = function(src, ace)
    local list = aces[tonumber(src)]
    return list and list[ace] and 1 or false
end
-- TE.aceAllowed of imports/lib.lua (tested in te_command_test.lua), here without the check of builtin.everyone
TE = TE or {}
TE.aceAllowed = function(src, ace)
    local res = IsPlayerAceAllowed(tostring(src), ace)
    return res == true or res == 1
end
TriggerClientEvent = function(name, target, ...) toClient[#toClient + 1] = { name = name, target = target, args = { ... } } end
TriggerEvent = function(name, ...) localEvents[#localEvents + 1] = { name = name, args = { ... } } end
AddEventHandler = function(name, fn)
    handlers[name] = handlers[name] or {}
    table.insert(handlers[name], fn)
end
local function fire(name, ...)
    for _, fn in ipairs(handlers[name] or {}) do fn(...) end
end
exports = fx.exports(setmetatable({
    te_staff = {
        openAdminTools = function(_, src) return staffAnswer.open and src == 7 end,
        adminToolRight = function(_, src, right) return staffAnswer.rights[src .. ":" .. right] == true end,
        adminToolAllowed = function(_, src, key) return staffAnswer.tools[src .. ":" .. key] == true end,
    },
}, { __call = function(_, name, fn) exported[name] = fx.cross(fn) end }))
Config = { integrations = {} }

dofile("te_bridge/integrations/registry.lua")
dofile("te_bridge/integrations/areas/admin.lua")

local function reset()
    AdminTools.reset()
    toClient, localEvents = {}, {}
    Integrations.invalidate()
end

local function tool(over)
    local t = { id = "economy", label = { en = "Price catalogue", de = "Preiskatalog" }, ace = "command.economy",
        open = { event = "te_economy:openMenu" } }
    for k, v in pairs(over or {}) do t[k] = v end
    return t
end

-- ---- clean ----
check(AdminTools.clean(tool(), "te_economy").key == "te_economy:economy", "key = resource:id")
check(AdminTools.clean(tool({ label = "Plain" }), "r").label.en == "Plain", "a plain label becomes { en }")
check(AdminTools.clean(tool({ label = { de = "Nur deutsch" } }), "r").label.en == "Nur deutsch",
    "a label without en gets the first text as en")
check(AdminTools.clean(tool({ id = "bad id" }), "r") == nil, "an id with a space is refused")
check(AdminTools.clean(tool({ label = "" }), "r") == nil, "an empty label is refused")
local noAce = tool()
noAce.ace = nil
check(AdminTools.clean(noAce, "r") == nil, "a tool without ACE is refused")
check(AdminTools.clean(tool({ ace = "x y" }), "r") == nil, "an invalid ACE is refused")
check(AdminTools.clean(tool({ open = {} }), "r") == nil, "open without a target is refused")
check(AdminTools.clean(tool({ open = { event = "a", export = "B" } }), "r") == nil, "open with two targets is refused")
check(AdminTools.clean(tool({ open = { export = "OpenSettings" } }), "r").open.kind == "export", "export target")
check(AdminTools.clean(tool({ staffRight = "changemoney" }), "r").staffRight == "changemoney", "staff right kept")
check(AdminTools.clean(tool({ staffRight = "*" }), "r").staffRight == "*", "'*' = the all-rights group")

-- ---- hidden: a second right for the UI of another tool, no entry of its own ----
do
    local yes = { ace = function() return true end, running = function() return true end, trigger = function() end }
    AdminTools.register(tool(), "te_economy")
    AdminTools.register(tool({ id = "edit", hidden = true }), "te_economy")
    check(#AdminTools.visibleFor(7, yes) == 1, "a hidden tool is not listed for a player")
    check(#AdminTools.visibleFor(nil, yes) == 2, "the console lists it with its ACE")
    check(AdminTools.open(7, "te_economy:edit", yes) == true, "a hidden tool can be opened by its key")
    check(AdminTools.clean(tool({ hidden = "yes" }), "r").hidden == false, "only true hides")
    reset()

    -- of: the hidden right reaches the entry of another tool of the same resource, and only that one
    local only = { ace = function(_, ace) return ace == "small.ace" end, running = yes.running, trigger = yes.trigger }
    AdminTools.register(tool({ id = "jobs", ace = "big.ace" }), "te_jobs")
    AdminTools.register(tool({ id = "edit", ace = "small.ace", hidden = true, of = "jobs" }), "te_jobs")
    AdminTools.register(tool({ id = "other", ace = "big.ace" }), "te_jobs")
    AdminTools.register(tool({ id = "jobs", ace = "big.ace" }), "te_world")
    local seen = AdminTools.visibleFor(7, only)
    check(#seen == 1 and seen[1].key == "te_jobs:jobs", "the smaller right shows the one entry it names")
    check(AdminTools.open(7, "te_jobs:jobs", only) == true, "and opens it")
    check(AdminTools.allowed(AdminTools.get("te_jobs:jobs"), 7, only) == false, "canUseAdminTool stays strict")
    check(AdminTools.open(7, "te_world:jobs", only) == false, "never a tool of another resource")
    check(AdminTools.clean(tool({ of = "jobs" }), "r").of == nil, "of counts only for a hidden tool")
    reset()
end
check(AdminTools.clean(tool({ staffRight = "drop table" }), "r") == nil, "an invalid staff right is refused")
check(AdminTools.clean(tool(), nil) == nil, "no resource, no tool")
check(AdminTools.clean(tool({ page = "web/index.html" }), "te_economy").page == "web/index.html", "a page is kept")
for _, bad in ipairs({ "../te_staff/html/index.html", "/web/index.html", "web//index.html", "web/index.js",
    "web/index.html?x=1", "https://evil.example/index.html", "web/a b.html", "" }) do
    check(AdminTools.clean(tool({ page = bad }), "r") == nil, "page refused: " .. bad)
end
check(AdminTools.clean(tool(), "r").page == nil, "a tool without page has none")
check(AdminTools.clean(tool({ placement = "vehicles.tuning" }), "r").placement == "vehicles.tuning", "a placement is kept")
check(AdminTools.clean(tool(), "r").placement == nil, "a tool without placement has none")
for _, bad in ipairs({ "vehicles", "Vehicles.Tuning", "vehicles.tuning.x", "a b.c", 5 }) do
    local c = AdminTools.clean(tool({ placement = bad }), "r")
    check(c ~= nil and c.placement == nil, "a malformed placement is dropped, the tool stays: " .. tostring(bad))
end

-- ---- register through the export: replace, limit, unregister ----
reset()
check(exported.registerAdminTool(tool()) == "te_economy:economy", "the export registers under the calling resource")
check(localEvents[#localEvents].name == "te_bridge:adminToolsChanged", "a change is announced as a local event")
exported.registerAdminTool(tool({ label = "Second" }))
local all = AdminTools.visibleFor(nil)
check(#all == 1 and all[1].label.en == "Second", "the same id of the same resource replaces the tool")
check(all[1].page == nil, "no page, no address")
exported.registerAdminTool(tool({ page = "web/index.html" }))
check(AdminTools.visibleFor(nil)[1].page == "https://cfx-nui-te_economy/web/index.html",
    "an entry point gets the page as an address inside the registering resource")
exported.registerAdminTool(tool({ placement = "vehicles.tuning" }))
check(AdminTools.visibleFor(nil)[1].placement == "vehicles.tuning", "an entry point gets the placement")
invoking = "te_hud"
exported.registerAdminTool(tool())
check(#AdminTools.visibleFor(nil) == 2, "the same id of another resource is a tool of its own")
check(exported.removeAdminTool("economy") == true and AdminTools.get("te_economy:economy") ~= nil,
    "a resource removes only its own tools")
check(exported.removeAdminTool("economy") == false, "removing twice answers false")
invoking = "te_many"
for i = 1, AdminTools.MAX_PER_RESOURCE do exported.registerAdminTool(tool({ id = "t" .. i })) end
local refused, problem = exported.registerAdminTool(tool({ id = "one_more" }))
check(refused == false and problem:find("at most"), "a resource has at most MAX_PER_RESOURCE tools")
check(exported.registerAdminTool(tool({ id = "t1", label = "again" })) == "te_many:t1", "replacing still works at the limit")
check(exported.registerAdminTool({ id = "x" }) == false, "an invalid tool is refused by the export")

-- ---- cleanup when the resource stops ----
localEvents = {}
fire("onResourceStop", "te_many")
check(#AdminTools.visibleFor(nil) == 1, "stopping a resource drops all of its tools")
check(localEvents[1] and localEvents[1].name == "te_bridge:adminToolsChanged", "and announces the change")
localEvents = {}
fire("onResourceStop", "te_unrelated")
check(#localEvents == 0, "a resource without tools changes nothing")

-- ---- rights: ACE always, staff right only through te_staff ----
reset()
invoking = "te_economy"
exported.registerAdminTool(tool({ staffRight = "changemoney" }))
invoking = "te_hud"
exported.registerAdminTool(tool({ id = "presets", ace = "te_hud.presets", open = { export = "OpenSettings" } }))
aces[5] = { ["command.economy"] = true }
check(#exported.getAdminTools(5) == 1 and exported.getAdminTools(5)[1].key == "te_economy:economy", "ACE holder sees the tool")
check(#exported.getAdminTools(6) == 0, "without the ACE and without te_staff nothing")
staffAnswer.rights["6:changemoney"] = true
check(#exported.getAdminTools(6) == 0, "a staff right does not count while te_staff is not running")
started.te_staff = true
Integrations.invalidate()
check(#exported.getAdminTools(6) == 1, "with te_staff running its right counts for a tool that names it")
check(exported.canUseAdminTool(6, "presets") == false, "and not for a tool without a staff right (id of te_hud)")
invoking = "te_economy"
check(exported.canUseAdminTool(6, "economy") == true, "canUseAdminTool resolves the id of the calling resource")
check(exported.canUseAdminTool(6, "te_economy:economy") == true, "or a full key")
check(exported.canUseAdminTool(6, "unknown") == false, "an unknown tool is never allowed")
check(exported.canUseAdminTool(0, "economy") == false, "the console is no player")
exports.te_staff.adminToolRight = function() error("old te_staff", 0) end
Integrations.invalidate()
check(exported.canUseAdminTool(6, "economy") == false, "a failing te_staff export lets only the ACE count")
check(exported.canUseAdminTool(5, "economy") == true, "the ACE still counts then")
exports.te_staff.adminToolRight = function(_, src, right) return staffAnswer.rights[src .. ":" .. right] == true end
Integrations.invalidate()

-- a right te_staff had for the tool before (by key): counts without a staffRight, only while te_staff runs
staffAnswer.tools["8:te_economy:economy"] = true
check(exported.canUseAdminTool(8, "economy") == true, "te_staff may let its own right for exactly this tool count")
check(exported.canUseAdminTool(8, "te_hud:presets") == false, "and for no other tool")
started.te_staff = false
Integrations.invalidate()
check(exported.canUseAdminTool(8, "economy") == false, "without te_staff it counts for nothing")
started.te_staff = true
Integrations.invalidate()

-- the te_staff side: only the tool of the map, the IC right with its duty rules
do
    local held = {}
    activeSessions = { t = { playerId = 8, permissions = {} } }
    HasPermission = function(_, right) return held[right] == true end
    RegisterNetEvent = function() end
    dofile("te_staff/server/features/admintools.lua")
    check(AdminToolAllowed(8, "te_world:world") == false, "no editworld (or not on duty): not allowed")
    held.editworld = true
    check(AdminToolAllowed(8, "te_world:world") == true, "canEditworld opens the editor of te_world")
    check(AdminToolAllowed(8, "te_world:population") == false and AdminToolAllowed(8, nil) == false, "and nothing else")
    check(AdminToolAllowed(9, "te_world:world") == false, "no session, no right")
end

-- ---- open: right checked again, target by kind ----
toClient = {}
local ok, why = exported.openAdminTool(6, "te_hud:presets")
check(ok == false and why == "denied", "open refuses without the right")
started.te_economy = true
ok = exported.openAdminTool(5, "te_economy:economy")
check(ok == true and toClient[1].name == "te_economy:openMenu" and toClient[1].target == 5, "event target: client event")
aces[5]["te_hud.presets"] = true
ok, why = exported.openAdminTool(5, "te_hud:presets")
check(ok == false and why == "stopped", "a tool of a stopped resource does not open")
started.te_hud = true
toClient = {}
exported.openAdminTool(5, "te_hud:presets")
check(toClient[1].name == "te_bridge:admin:openExport" and toClient[1].args[1] == "te_hud"
    and toClient[1].args[2] == "OpenSettings", "export target: te_bridge's client calls the export")
invoking = "te_x"
exported.registerAdminTool(tool({ id = "srv", ace = "x.srv", open = { server = "te_x:openAdmin" } }))
started.te_x = true
aces[5]["x.srv"] = true
localEvents = {}
exported.openAdminTool(5, "te_x:srv")
check(localEvents[1].name == "te_x:openAdmin" and localEvents[1].args[1] == 5, "server target: local event with src")
check(select(2, exported.openAdminTool(5, "nope")) == "unknown", "an unknown key")

-- ---- entry point: te_staff when it has a session, else the hub ----
toClient = {}
staffAnswer.open = true
exported.openAdminHub(7)
check(#toClient == 0, "te_staff opens its own menu for a player with a staff session")
exported.openAdminHub(5)
check(toClient[1].name == "te_bridge:admin:hub" and toClient[1].target == 5,
    "a player without a staff session gets the hub")
local listed = {}
for _, t in ipairs(toClient[1].args[1]) do listed[#listed + 1] = t.key end
table.sort(listed)
check(table.concat(listed, ",") == "te_economy:economy,te_hud:presets,te_x:srv", "the hub lists what the player may use")
started.te_staff = nil
Integrations.invalidate()
toClient = {}
exported.openAdminHub(7)
check(toClient[1] and toClient[1].name == "te_bridge:admin:hub", "without te_staff the hub is the entry point")
check(Integrations.get("admin").id == "hub", "the hub is the fallback of the area")

-- ---- te_staff: its provider functions ----
activeSessions = {
    a = { playerId = 7, discordId = "1", permissions = { changemoney = true } },
    b = { playerId = 8, discordId = "2", permissions = { _allRights = true } },
}
HasPermission = function(session, right) return session.permissions._allRights == true or session.permissions[right] == true end
local opened = {}
TriggerClientEvent = function(name, target) opened[#opened + 1] = { name = name, target = target } end
local netEvents = {}
RegisterNetEvent = function(name, fn) netEvents[name] = fn end
local timers = {}
SetTimeout = function(_, fn) timers[#timers + 1] = fn end
handlers = {}
dofile("te_staff/server/features/admintools.lua")
check(AdminToolRight(7, "changemoney") == true, "te_staff: the session's right counts")
check(AdminToolRight(7, "*") == false, "te_staff: '*' needs the all-rights group")
check(AdminToolRight(8, "*") == true, "te_staff: the all-rights group passes '*'")
check(AdminToolRight(9, "changemoney") == false, "te_staff: no session, no right")
check(AdminToolRight(7, "") == false, "te_staff: an empty right never counts")
check(OpenAdminTools(9) == false and #opened == 0, "te_staff: without a session the hub takes over")
check(OpenAdminTools(7) == true and opened[1].name == "te_staff:openAdminTools", "te_staff: opens its menu")
Bridge = setmetatable({}, { __index = function() return function() error("No such export", 0) end end })
check(#StaffAdminTools.listFor(7) == 0, "te_staff: an older te_bridge gives an empty list")
check(netEvents["te_staff:openAdminTool"] ~= nil, "te_staff: the click is a net event")

-- ---- te_staff: open menus follow the list live ----
Bridge = { getAdminTools = function(_, src) return { { key = "te_economy:economy", for_ = src } } end }
activeSessions.c = { playerId = 7, discordId = "1", permissions = {} }   -- a second session of the same player
opened = {}
fire("te_bridge:adminToolsChanged")
fire("te_bridge:adminToolsChanged")
check(#timers == 1, "te_staff: changes in a burst are bundled")
timers[1]()
local pushes = {}
for _, o in ipairs(opened) do if o.name == "te_staff:adminTools" then pushes[o.target] = (pushes[o.target] or 0) + 1 end end
check(pushes[7] == 1 and pushes[8] == 1, "te_staff: every player with a session gets their list once")
timers, opened = {}, {}
fire("onResourceStop", "te_economy")
check(#timers == 0, "te_staff: another resource stopping is announced by te_bridge, not here")
fire("onResourceStop", "te_bridge")
check(#timers == 1, "te_staff: te_bridge stopping empties the lists")

-- ---- te_staff: places ----
local printed = {}
consolePrint = function(fmt, ...) printed[#printed + 1] = fmt:format(...) end
local placedList = {
    { key = "te_mechanic:admintuning", placement = "vehicles.tuning" },
    { key = "x:unknown", placement = "players.nowhere" },
    { key = "te_economy:economy" },
}
Bridge = { getAdminTools = function() return placedList end }
local listed = StaffAdminTools.listFor(7)
check(listed[1].placement == "vehicles.tuning", "te_staff: a known place stays")
check(listed[2].placement == nil and #listed == 3, "te_staff: an unknown place falls back to the bar, the tool stays")
check(#printed == 1 and printed[1]:find("players.nowhere", 1, true), "te_staff: an unknown place is logged")
placedList[2].placement = "players.nowhere"
StaffAdminTools.listFor(7)
check(#printed == 1, "te_staff: the line is written once per tool")
check(listed[3].placement == nil, "te_staff: a tool without place goes to the bar")
Bridge = { getAdminTools = function() return { { key = "te_economy:economy" } } end }
check(#StaffAdminTools.listFor(7) == 1, "te_staff: without the right te_bridge leaves the placed tool out, nothing stands there")

if failures > 0 then
    realPrint(failures .. " check(s) failed")
    os.exit(1)
end
realPrint("admin tools: all checks passed")
