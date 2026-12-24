-- Editor of te_world in the game (te_world/server/admin.lua over server/exports.lua) outside of FiveM: every callback
-- checks its right itself, deleting needs the ACE, the population its own right, refusals change nothing, every change
-- is a team action. Start from the repository root: lua5.3 src/test/lua/teworld_admin_test.lua

local fx = dofile("src/test/lua/fx_exports.lua")   -- calls between resources lose what FiveM loses
local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- ---- FiveM and te_bridge ----
local clock = 0
local aces, staff, callbacks, commands, tools, logged, clientEvents, handlers = {}, {}, {}, {}, {}, {}, {}, {}
local convars = { onesync_population = "true" }

function GetGameTimer() return clock end
function GetConvar(name, default) return convars[name] or default end
function GetPlayerName(src) return "Player " .. src end
function GetPlayerIdentifierByType(src) return src == "1" and "discord:111" or nil end
function IsPlayerAceAllowed(src, ace) return aces[src .. ":" .. ace] and 1 or false end
function AddEventHandler(name, fn) handlers[name] = fn end
function TriggerClientEvent(name, src, ...) clientEvents[#clientEvents + 1] = { name = name, src = src, args = { ... } } end
function L(key, n) return key .. tostring(n) end
exports = fx.exports(setmetatable({
    te_bridge = { log = function(_, event, level, src, data, options)
        logged[#logged + 1] = { event = event, level = level, src = src, data = data, options = options }
    end },
}, { __call = function() end }))

Config = { staffRight = false }
TE = {
    callback = { register = function(name, fn) callbacks[name] = fn end },
    command = function(name, def, fn) commands[name] = { def = def, run = fn } end,
    aceAllowed = function(src, ace) return IsPlayerAceAllowed(tostring(src), ace) == 1 end,
    admin = {
        register = function(tool) tools[tool.id] = tool end,
        -- like te_bridge: the ACE always, a staff right only for the tool it belongs to
        allowed = function(src, id, ace) return IsPlayerAceAllowed(tostring(src), ace) == 1 or staff[src .. ":" .. id] == true end,
    },
}

-- ---- te_world without the database ----
local nextId, stored, panelValue = 10, {}, nil
TeWorld = {
    TABLES = { blip = "b", npc = "n", elevator = "e" },
    Data = { blip = { [1] = { id = 1, title = "Shop", x = 1, y = 2, z = 3, enabled = true } }, npc = {}, elevator = {} },
    Population = { peds = 100, traffic = 100, parked = 100, scenario = 100 },
    awaitLoaded = function() end,
    actorId = function(actor) return type(actor) == "table" and actor.id or tostring(actor) end,
    populationPayload = function()
        local out = { enabled = panelValue == true }
        for k, v in pairs(TeWorld.Population) do out[k] = v end
        return out
    end,
    sendPopulation = function() end,
    broadcast = function() end,
    writeRecord = function(kind, v, who, id)
        nextId = id and nextId or nextId + 1
        stored[#stored + 1] = { kind = kind, who = who, id = id or nextId }
        return id or nextId
    end,
    deleteRecord = function(kind, id) stored[#stored + 1] = { kind = kind, deleted = id } end,
    savePopulation = function(v, who) stored[#stored + 1] = { population = v, who = who } end,
    setPanelValue = function(key, value) panelValue = value; return key == "population.enabled" end,
}
local realPrint = print
print = function() end   -- te_world reports deletions in the console
dofile("te_world/server/validate.lua")
dofile("te_world/server/exports.lua")
dofile("te_world/server/admin.lua")

--- Calls a callback as `src`, far enough after the last call for the rate limit.
local function call(name, src, ...)
    clock = clock + 5000
    return callbacks[name](src, ...)
end

local ADMIN, POPULATION, STAFF, NOBODY = 1, 2, 3, 4
aces["1:command.world"] = true
aces["2:command.worldpopulation"] = true
staff["3:world"] = true

local BLIP = { title = "New", x = 5, y = 6, z = 7 }

-- ---- nobody without a right, whatever is called ----
for name in pairs(callbacks) do
    local answer = call(name, NOBODY, "blip", 1, 2, 3)
    check(answer.ok == false and answer.code == "not_allowed", name .. " refuses a player without a right")
    check(call(name, 0, "blip").ok == false and call(name, nil).ok == false, name .. " refuses the console and nobody")
end
check(#stored == 0 and #logged == 0, "refused calls store and log nothing")

-- ---- what the editor shows ----
local data = call("adminData", ADMIN).data
check(data.rights.edit and data.rights.delete and not data.rights.population, "command.world: edit and delete, no population")
check(#data.lists.blip == 1 and data.population == nil, "no population data without its right")
data = call("adminData", POPULATION).data
check(data.lists == nil and data.population.peds == 100 and data.population.oneSync == true, "population right: only the population")
convars.onesync_population = "false"
check(call("adminData", POPULATION).data.population.oneSync == false, "onesync_population false is reported")
data = call("adminData", STAFF).data
check(data.rights.edit and not data.rights.delete, "a staff right edits but does not delete")

-- ---- blips, NPCs, elevators ----
local saved = call("adminSave", STAFF, "blip", BLIP)
check(saved.ok and saved.id == 11 and TeWorld.Data.blip[11].title == "New", "saved through the write path of the exports")
check(stored[1].who == "Player 3", "without a Discord id the name lands in updated_by")
check(logged[1].event == "ic_admin_editor" and logged[1].options.team.category == "world"
    and logged[1].data.menuAction == "worldSave" and logged[1].data.created == true, "saving is a team action of the category world")
check(call("adminSave", ADMIN, "blip", { id = 11, title = "Renamed", x = 1, y = 1, z = 1 }).ok and logged[2].data.created == false, "changed by id")
check(stored[2].who == "discord:111", "the Discord id lands in updated_by")
local before = #stored
check(call("adminSave", ADMIN, "npc", { x = 1, y = 1, z = 1, model = "bad model" }).code == "bad_model", "the checks of te_world answer")
check(call("adminSave", ADMIN, "blip", { id = 999, x = 1, y = 1, z = 1 }).code == "not_found", "an unknown id is not created")
check(call("adminSave", ADMIN, "population", {}).code == "bad_data", "population does not go through adminSave")
check(call("adminSave", ADMIN, nil, BLIP).code == "bad_data" and call("adminSave", ADMIN, "blip", "x").code == "bad_data", "nonsense is refused")
check(#stored == before, "a refusal stores nothing")

check(call("adminDelete", STAFF, "blip", 11).code == "not_allowed" and TeWorld.Data.blip[11] ~= nil, "no deleting with a staff right")
check(call("adminDelete", ADMIN, "blip", 11).ok and TeWorld.Data.blip[11] == nil, "deleted with the ACE")
check(logged[#logged].data.menuAction == "worldDelete" and logged[#logged].data.label == "Renamed", "deleting is logged with the name")
check(call("adminDelete", ADMIN, "blip", 11).code == "not_found", "deleting twice is refused")

-- ---- teleport ----
local there = call("adminTeleport", STAFF, "1", 2, 3)
check(there.ok and there.x == 1.0 and logged[#logged].data.menuAction == "teleport", "teleport answers the numbers and is logged")
check(call("adminTeleport", STAFF, 0 / 0, 2, 3).code == "bad_coords", "NaN is refused")
check(call("adminTeleport", STAFF, 1, 2, 99999).code == "bad_coords", "off the map is refused")

-- ---- population: its own right ----
local VALUES = { peds = 21, traffic = 0, parked = 50, scenario = 150, boats = true }
check(call("adminPopulation", ADMIN, VALUES).code == "not_allowed", "command.world does not set the population")
check(call("adminPopulationControl", ADMIN, true).code == "not_allowed", "nor its switch")
check(call("adminPopulation", POPULATION, VALUES).ok and TeWorld.Population.peds == 21, "population set with its right")
check(logged[#logged].data.after == "pedestrians 21 %, traffic 0 %, parked 50 %, scenario 150 %, on: boats", "values before and after are logged")
check(stored[#stored].who == "te_world: Player 2", "the population row names the player")
check(call("adminPopulation", POPULATION, { peds = 151, traffic = 0, parked = 0, scenario = 0 }).code == "bad_percent", "above 150 % is refused")
check(call("adminPopulationControl", POPULATION, "yes").code == "bad_data" and panelValue == nil, "the switch takes only true or false")
check(call("adminPopulationControl", POPULATION, true).data.population.enabled == true, "switched on")

-- ---- rate limit ----
call("adminSave", ADMIN, "blip", BLIP)
check(callbacks.adminSave(ADMIN, "blip", BLIP).code == "too_fast", "two saves at once are refused")
check(callbacks.adminTeleport(ADMIN, 1, 2, 3).ok == true, "another kind of call has its own gap")
_G.source = ADMIN
handlers.playerDropped()
check(callbacks.adminSave(ADMIN, "blip", BLIP).ok == true, "forgotten when the player leaves")

-- ---- commands and admin tools ----
check(commands.world.def.restricted and commands.worldpopulation.def.restricted, "both commands need their ACE")
clientEvents = {}
commands.world.run(ADMIN)
commands.worldpopulation.run(ADMIN)
commands.worldpopulation.run(POPULATION)
check(#clientEvents == 2 and clientEvents[1].name == "te_world:client:openEditor"
    and clientEvents[2].name == "te_world:client:openPopulation" and clientEvents[2].src == POPULATION, "a command opens only what the player may use")
check(tools.world.ace == "command.world" and tools.population.ace == "command.worldpopulation", "two tools with an ACE each")
check(tools.world.staffRight == nil and tools.population.staffRight == nil, "no staff right by default")
Config.staffRight = "changemoney"
dofile("te_world/server/admin.lua")
check(tools.world.staffRight == "changemoney" and tools.population.staffRight == nil, "staffRight counts for the editor, never for the population")

print = realPrint
if failures > 0 then
    print(("teworld_admin_test: %d checks failed"):format(failures))
    os.exit(1)
end
print("teworld_admin_test: all checks passed")
