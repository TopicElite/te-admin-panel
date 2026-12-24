-- Routes of te_bridge that need no te_staff (te_bridge/server/routes/scripts.lua, stash.lua, players.lua and the way
-- around te_staff in staff.lua) outside of FiveM: jobs and world go straight to te_jobs and te_world, a refusal is a
-- 409 with the code, kick, relog and messages work without te_staff and go to it while it runs.
-- Start from the repository root: lua5.3 src/test/lua/script_routes_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- ---- JSON as far as the routes need it: tables travel by name ----
local documents, sequence = {}, 0
local function document(value)
    sequence = sequence + 1
    documents["doc" .. sequence] = value
    return "doc" .. sequence
end
json = {
    encode = document,
    decode = function(raw)
        if raw:sub(1, 1) == "{" then return { panel = { kick = "Kicked: {reason} / {by}", warning = "Warning {by}", noReason = "none" } } end
        if documents[raw] == nil then error("no JSON") end
        return documents[raw]
    end,
}

-- ---- FiveM and te_bridge ----
local states, calls, events, drops, routes = {}, {}, {}, {}, {}
local answers = {}
function GetResourceState(name) return states[name] or "missing" end
function GetCurrentResourceName() return "te_bridge" end
function GetPlayerName(src) return tonumber(src) == 7 and "Max" or nil end
function GetPlayers() return { "7" } end
function GetPlayerIdentifiers() return { "license:abc", "discord:123456789012345678" } end
function LoadResourceFile() return "{}" end
function TriggerClientEvent(name, src, data) events[#events + 1] = { name = name, src = src, data = data } end
function DropPlayer(src, reason) drops[#drops + 1] = { src = src, reason = reason } end
function errorPrint() end
function consolePrint() end
TE = { languageCode = function() return "en" end }
Config = { locale = "en" }

exports = setmetatable({}, { __index = function(_, resource)
    return setmetatable({}, { __index = function(_, name)
        return function(_, ...)
            local key = resource .. ":" .. name
            calls[#calls + 1] = { key = key, args = table.pack(...) }
            local answer = answers[key]
            if answer == nil then error("No such export " .. name) end
            if type(answer) == "function" then return answer(...) end
            return answer
        end
    end })
end })

Http = {
    route = function(method, pattern, handler) routes[#routes + 1] = { pattern = pattern, handler = handler } end,
    sendJson = function(response, status, data) response.status, response.data = status, data end,
    sendRaw = function(response, status, raw) response.status, response.data = status, documents[raw] end,
}
for _, file in ipairs({ "params", "scripts", "stash", "players", "staff" }) do
    dofile("te_bridge/server/routes/" .. file .. ".lua")
end

--- GET like the panel: the first route that matches answers.
local function get(path)
    calls = {}
    local response = {}
    for _, route in ipairs(routes) do
        if path:match(route.pattern) then
            route.handler({ path = path }, response)
            return response
        end
    end
    return { status = 404 }
end

-- ---- jobs ----
local DEF = document({ name = "police" })
local actor = "&actorName=Admin&actorId=5"
check(get("/v1/jobs/save?def=" .. DEF .. actor).status == 409, "without te_jobs: refused, not unreachable")
states.te_jobs = "started"
answers["te_jobs:SaveJob"] = true
local r = get("/v1/jobs/save?def=" .. DEF .. actor)
check(r.status == 200 and r.data.success == true, "a job is saved without te_staff")
check(calls[1].key == "te_jobs:SaveJob" and calls[1].args[1].name == "police" and calls[1].args[2].name == "Admin"
    and calls[1].args[2].id == "5", "te_jobs gets the job and who saved it")
answers["te_jobs:SaveJob"] = { error = "grade_in_use:3" }
r = get("/v1/jobs/save?def=" .. DEF)
check(r.status == 409 and r.data.error == "grade_in_use:3", "a refusal is a 409 with the code")
check(get("/v1/jobs/save").status == 400 and get("/v1/jobs/save?def=broken").status == 409, "missing and broken parameters")
check(get("/v1/jobs/settings?jobName=police&data=" .. DEF).status == 409, "an export that fails is no success")
answers["te_jobs:UpsertPoint"] = { id = 12, job = "police" }
answers["te_jobs:DeletePoint"] = true
r = get("/v1/jobs/point?point=" .. DEF)
check(r.status == 200 and r.data.id == 12 and calls[1].key == "te_jobs:UpsertPoint", "a point answers its id")
check(get("/v1/jobs/point/delete?id=12").status == 200 and calls[1].key == "te_jobs:DeletePoint" and calls[1].args[1] == 12,
    "deleting a point is not taken for saving one")
answers["te_jobs:DeleteJob"] = { error = "job_in_use" }
check(get("/v1/jobs/delete?jobName=police").data.error == "job_in_use", "a job in use stays")
answers["te_jobs:SetFactionBan"] = { ["until"] = "2026-12-31" }
answers["te_jobs:RemoveFactionBan"] = { error = "no_ban" }
r = get("/v1/jobs/faction-ban/set?identifier=char1:x&days=5&reason=why")
check(r.data["until"] == "2026-12-31" and calls[1].args[2] == 5 and calls[1].args[3] == "why", "faction ban set")
check(get("/v1/jobs/faction-ban/remove?identifier=char1:x").data.error == "no_ban", "no faction ban to lift")

-- ---- world ----
states.te_world = "started"
answers["te_world:UpsertNpc"] = { id = 4 }
answers["te_world:SetPopulation"] = { error = "bad_percent" }
answers["te_world:DeleteBlip"] = true
check(get("/v1/world/save?kind=npc&data=" .. DEF).data.id == 4 and calls[1].key == "te_world:UpsertNpc", "an NPC is saved")
check(get("/v1/world/save?kind=population&data=" .. DEF).data.error == "bad_percent", "population refused with its code")
check(get("/v1/world/delete?kind=blip&id=3").status == 200 and calls[1].args[1] == 3, "a blip is deleted")
check(get("/v1/world/delete?kind=population&id=1").data.error == "bad_data" and #calls == 0, "the population cannot be deleted")
check(get("/v1/world/save?kind=car&data=" .. DEF).data.error == "bad_data" and #calls == 0, "an unknown kind reaches no export")

-- ---- stashes ----
local STASH = "/v1/stash/remove-item?name=police&slot=2&count=9&item=water"
r = get(STASH)
check(r.status == 200 and r.data.loaded == false, "without ox_inventory nothing is in memory")
states.ox_inventory = "started"
answers["ox_inventory:GetInventory"] = { id = "police" }
answers["ox_inventory:GetSlot"] = { name = "water", count = 3 }
answers["ox_inventory:RemoveItem"] = true
r = get(STASH)
check(r.data.loaded == true and r.data.removed == 3, "at most what lies in the slot is removed")
answers["ox_inventory:GetSlot"] = { name = "bread", count = 3 }
check(get(STASH).status == 409, "another item in the slot is a refusal")
check(get("/v1/stash/remove-item?name=gloveABC&slot=1&count=1&item=a").status == 409, "gloveboxes are left alone")

-- ---- players without te_staff ----
r = get("/v1/player/kick?discordId=123456789012345678&reason=Test&kickedBy=Admin")
check(r.status == 200 and r.data.success and drops[1].src == 7 and drops[1].reason == "Kicked: Test / Admin", "kick without te_staff")
check(get("/v1/player/kick?source=99&discordId=0&reason=x").data.success == false and #drops == 1, "nobody kicked who is not online")
check(get("/v1/player/kick?discordId=0").data.success == false and #drops == 1, "0 is no Discord id")
get("/v1/server/message?source=7&title=Hi&message=Text&type=info")
check(events[1].name == "te_bridge:notify" and events[1].data.text == "Text", "a message is a notification")
get("/v1/server/message?source=7&presenter=true&reason=RDM&adminName=Admin")
check(events[2].data.title == "Warning Admin" and events[2].data.text == "RDM", "a warning too")
answers["te_bridge:logoutPlayer"] = false
check(get("/v1/player/relog?source=7&reason=x").data.success == false and #events == 2, "no relog without a multicharacter script")
answers["te_bridge:logoutPlayer"] = true
check(get("/v1/player/relog?source=7&reason=x").data.success == true and #events == 3, "relog without te_staff")
answers["te_bridge:whitelistChanged"] = true
r = get("/v1/security/whitelist/update?discordId=123456789012345678&whitelisted=true")
check(r.data.whitelisted == true and r.data.discordId == "123456789012345678", "whitelist change passed on, the id stays text")
check(get("/v1/server/maintenance?active=true").status == 503, "functions of te_staff still say that it is missing")

-- ---- with te_staff its own texts and screens ----
states.te_staff = "started"
answers["te_staff:dropPlayer"] = document({ success = true })
check(get("/v1/player/kick?source=7&reason=x").status == 200 and calls[1].key == "te_staff:dropPlayer" and #drops == 1,
    "te_staff kicks while it runs")
answers["te_jobs:SaveJob"] = true
get("/v1/jobs/save?def=" .. DEF)
check(calls[1].key == "te_jobs:SaveJob" and #calls == 1, "jobs never go through te_staff")

if failures > 0 then
    print(("script_routes_test: %d checks failed"):format(failures))
    os.exit(1)
end
print("script_routes_test: all checks passed")
