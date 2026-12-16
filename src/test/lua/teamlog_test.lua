-- Team actions for the panel (te_bridge/server/panel/teamlog.lua) outside of FiveM: body, size limit, actor and
-- target, Discord IDs as text, the event queue.
-- Start from the repository root: lua5.3 src/test/lua/teamlog_test.lua

local failures = 0
local function check(ok, what)
    if ok then print("ok   " .. what) else
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- stubs
local players = { [3] = "AdminAccount", [9] = "PlayerAccount" }
GetPlayerName = function(id) return players[id] end
GetPlayerIdentifierByType = function(id, kind)
    if kind == "discord" and id == "3" then return "discord:123456789012345678" end
    return nil
end
Framework = { call = function(fn, id)
    if fn == "getCharacter" and id == 9 then return { id = "char1:abc", name = "Max Muster" } end
    return nil
end }
local queued = {}
EventQueue = { push = function(path, label, body) queued[#queued + 1] = { path = path, label = label, body = body } end }
local errors = {}
errorPrint = function(fmt, ...) errors[#errors + 1] = fmt:format(...) end
json = { encode = function(t)
    local n = 0
    for k, v in pairs(t) do n = n + #tostring(k) + #tostring(v) + 6 end
    return ("x"):rep(n)
end }

dofile("te_bridge/server/panel/teamlog.lua")

local people = TeamLog.people(3, { team = { category = "menu", target = 9 } })
check(people.actor.serverId == 3 and people.actor.name == "AdminAccount" and people.actor.discordId == "123456789012345678",
    "actor: server id, name, Discord ID without prefix")
check(people.target.serverId == 9 and people.target.name == "Max Muster" and people.target.characterId == "char1:abc",
    "target: the character's name and id")
check(TeamLog.people(3, { team = {} }).target == nil, "no target given, none sent")
check(TeamLog.people(nil, { team = { actor = { name = "txAdmin", discordId = 123456789012345678 } } }).actor.discordId
    == "123456789012345678", "console: actor from the caller, Discord ID as text")
check(TeamLog.people(77, { team = {} }).actor == nil, "a player who left is no actor")
local offline = TeamLog.people(3, { team = { targetInfo = { name = "Offline", characterId = "char2:x" } } })
check(offline.target.name == "Offline" and offline.target.characterId == "char2:x" and offline.target.serverId == nil,
    "target offline: from targetInfo")

local body = TeamLog.payload("ic_admin_menu_action", "info", { menuAction = "heal" },
    { resource = "te_staff", team = { category = "menu" } }, people.actor, people.target, json.encode)
check(body.event == "ic_admin_menu_action" and body.category == "menu" and body.resource == "te_staff"
    and body.data.menuAction == "heal" and body.actor == people.actor, "payload: all fields")
body = TeamLog.payload("e", nil, {}, {}, nil, nil, json.encode)
check(body.data == nil and body.level == "info" and body.category == nil, "payload: empty data is left out (not [])")
body = TeamLog.payload("e", "info", { message = ("m"):rep(900), big = ("b"):rep(TeamLog.MAX_DATA) }, {}, nil, nil, json.encode)
check(body.data.truncated == true and body.data.size > TeamLog.MAX_DATA and #body.data.message == 500, "payload: too large keeps size and message")
body = TeamLog.payload(("e"):rep(100), "info", nil, { category = "housing" }, nil, nil, json.encode)
check(#body.event == 64 and body.category == "housing", "payload: event cut, options.category without team")

TeamLog.report("ic_admin_menu_action", "info", { a = 1 }, { team = { category = "menu" } }, people)
check(#queued == 1 and queued[1].path == "/api/internal/admin/team-action" and queued[1].label == "TeamAction",
    "report: through the event queue")
EventQueue.push = function() error("kvp broken") end
TeamLog.report("e", "info", {}, { team = {} }, {})
check(#errors == 1 and errors[1]:find("kvp broken", 1, true), "report: an error is printed, never raised")

-- bundles (te_staff): a player opening one acts himself; a refund from the web panel names the panel user as actor
-- (Discord ID may be missing) and the player who got it as target
local opened = TeamLog.people(9, { team = { category = "bundle" } })
check(opened.actor.characterId == "char1:abc" and opened.target == nil, "bundle: the player opening it is the actor")
local refund = TeamLog.people(nil, { team = { category = "bundle", target = 9, actor = { name = "PanelUser" } } })
check(refund.actor.name == "PanelUser" and refund.actor.discordId == nil and refund.actor.serverId == nil
    and refund.target.characterId == "char1:abc", "bundle: refund from the panel, panel user acts on the player")
body = TeamLog.payload("ic_admin_bundle", "info", { menuAction = "bundle_grant_panel" }, { team = { category = "bundle" } },
    refund.actor, refund.target, json.encode)
check(body.category == "bundle" and body.event == "ic_admin_bundle", "bundle: stored under the category bundle")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all passed")
