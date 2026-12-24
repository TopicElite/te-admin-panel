-- TE.nui (te_bridge/imports/lib.lua, client side) outside of FiveM: messages and focus of the own page before and after
-- it reported te:ready. Start from the repository root: lua5.3 src/test/lua/nui_ready_test.lua

local realPrint = print
local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        realPrint("FAILED: " .. what)
    end
end

local log, timers, callbacks, notices, printed

-- A fresh start of the resource: nothing of the last run is left.
local function start(uiPage)
    TE, Config = nil, { locale = "de" }
    log, timers, callbacks, notices, printed = {}, {}, {}, {}, {}
    local noop = function() end
    print = function(line) printed[#printed + 1] = line end   -- luacheck: ignore 121
    GetCurrentResourceName = function() return "te_test" end
    IsDuplicityVersion = function() return false end
    GetResourceMetadata = function(_, key) return key == "ui_page" and uiPage or nil end
    GetResourceState = function() return "started" end
    GetGameTimer = function() return 0 end
    PlayerId, GetPlayerServerId, PlayerPedId = function() return 1 end, function() return 1 end, function() return 1 end
    GetVehiclePedIsIn = function() return 0 end
    RegisterNetEvent, AddEventHandler, TriggerEvent, CreateThread, RegisterCommand = noop, noop, noop, noop, noop
    LoadResourceFile = noop
    GlobalState = {}
    exports = setmetatable({ te_bridge = { notify = function(_, n) notices[#notices + 1] = n end } }, { __call = noop })
    SetTimeout = function(ms, fn) timers[#timers + 1] = { ms = ms, fn = fn } end
    RegisterNUICallback = function(name, fn) callbacks[name] = fn end
    SendNUIMessage = function(m) log[#log + 1] = m.action or m.type end
    SetNuiFocus = function(focus, cursor) log[#log + 1] = ("focus:%s:%s"):format(focus, cursor) end
    SetNuiFocusKeepInput = function(keep) log[#log + 1] = "keep:" .. tostring(keep) end
    dofile("te_bridge/imports/lib.lua")
end

local function pageReady()
    local answer
    callbacks["te:ready"]({}, function(value) answer = value end)
    return answer
end

local function seen() local text = table.concat(log, " ") log = {} return text end

-- ---- open before ready ----
start("html/index.html")
check(TE.nui.isReady() == false, "not ready at the start")
check(TE.nui.open({ action = "open" }) == false, "open before ready waits")
check(seen() == "", "neither message nor focus before ready")
local answer = pageReady()
check(answer and answer.ok == true, "the page gets { ok = true }")
check(seen() == "te:theme open focus:true:true", "theme, message, then focus")
check(TE.nui.isReady(), "ready now")
timers[1].fn()
check(seen() == "" and #notices == 0 and #printed == 0, "the timeout of an opened window does nothing")

-- ---- open while ready ----
check(TE.nui.open({ type = "open" }, { cursor = false, keepInput = true }) == true, "open at once")
check(seen() == "te:theme open focus:true:false keep:true", "cursor and keepInput")
TE.nui.open(nil)
check(seen() == "focus:true:true", "no message: focus only")
TE.nui.close({ action = "close" })
check(seen() == "focus:false:false close", "close gives the focus back and tells the page")
TE.nui.send({ action = "card" })
check(seen() == "card", "send goes straight through")

-- ---- the page loads a second time ----
pageReady()
check(seen() == "te:theme", "ready again: nothing old is repeated")

-- ---- open twice ----
start("html/index.html")
local closedBy = {}
TE.nui.open({ action = "shop" }, { onTimeout = function() closedBy[#closedBy + 1] = "shop" end })
TE.nui.open({ action = "station" }, { onTimeout = function() closedBy[#closedBy + 1] = "station" end })
timers[1].fn()
check(#closedBy == 0 and #notices == 0, "the timeout of a replaced window does nothing")
pageReady()
check(seen() == "te:theme station focus:true:true", "only the latest window opens")

-- ---- open, then close before ready ----
start("html/index.html")
TE.nui.open({ action = "open" })
TE.nui.close({ action = "close" })
check(seen() == "focus:false:false", "close before ready: no message to a page that is not there")
timers[1].fn()
pageReady()
check(seen() == "te:theme" and #notices == 0, "the closed window neither opens nor reports a timeout")

-- ---- states before ready ----
start("html/index.html")
TE.nui.send({ action = "card", n = 1 })
TE.nui.send({ action = "language" })
TE.nui.open({ action = "open" })
TE.nui.send({ action = "card", n = 2 })
local cards = {}
local record = SendNUIMessage
SendNUIMessage = function(m) if m.action == "card" then cards[#cards + 1] = m.n end record(m) end
pageReady()
check(seen() == "te:theme language open card focus:true:true", "one message per action, in the order of the last call")
check(#cards == 1 and cards[1] == 2, "the latest state of the card")

-- ---- the page never loads ----
start("html/index.html")
local timedOut = 0
TE.nui.open({ action = "open" }, { onTimeout = function() timedOut = timedOut + 1 end })
check(timers[1].ms == 10000, "default timeout")
timers[1].fn()
check(timedOut == 1, "onTimeout runs")
check(seen() == "", "no focus is left behind")
check(#printed == 1 and printed[1]:find("te_test", 1, true) and printed[1]:find("10000", 1, true), "one line in the console")
check(#notices == 1 and notices[1].kind == "error" and notices[1].text:find("Fenster", 1, true), "the player is told, in the language")
pageReady()
check(seen() == "te:theme", "a page that comes late does not open the window")
check(TE.nui.open({ action = "open" }) == true, "the next open works")
TE.nui.open({ action = "open" }, { timeout = 500 })
check(#timers == 1, "no timer once the page is ready")

-- ---- restart of the resource ----
start("html/index.html")
check(TE.nui.isReady() == false and TE.nui.open({ action = "open" }) == false and seen() == "", "a restart starts over")

-- ---- a resource without a page ----
start(nil)
check(callbacks["te:ready"] == nil, "no callback without ui_page")

print = realPrint   -- luacheck: ignore 121
if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("nui_ready_test: ok")
