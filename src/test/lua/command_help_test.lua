-- Chat suggestions of the te_ commands (te_bridge/server/api/commandhelp.lua and te_bridge/client/commandhelp.lua)
-- outside of FiveM: who gets which command, when they are sent again, and what the chat ends up with.
-- Start from the repository root: lua5.3 src/test/lua/command_help_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local timers, handlers, invoking = {}, {}, nil
local function flush()
    while #timers > 0 do
        local due = timers
        timers = {}
        for _, fn in ipairs(due) do fn() end
    end
end
local function fire(event, src, ...)
    source = src
    for _, fn in ipairs(handlers[event] or {}) do fn(...) end
end
local function on(event, fn)
    if fn then handlers[event] = handlers[event] or {}; table.insert(handlers[event], fn) end
end

local exported
local function install()
    timers, handlers, exported, invoking = {}, {}, {}, nil
    SetTimeout = function(_, fn) timers[#timers + 1] = fn end
    RegisterNetEvent, AddEventHandler = on, on
    GetInvokingResource = function() return invoking end
    GetCurrentResourceName = function() return "te_bridge" end
    exports = setmetatable({}, { __call = function(_, name, fn) exported[name] = fn end })
end
local function report(resource, ...)
    invoking = resource
    local ok = exported.reportCommandHelp(...)
    invoking = nil
    return ok
end
local function find(list, name)
    for _, entry in ipairs(list) do if (entry.name or entry) == name then return entry end end
end

-- server ---------------------------------------------------------------------------------------------------------
do
    install()
    local rights, sent, changed, loop = { [1] = { ["command.furnish"] = true } }, {}, {}, nil
    TE = { aceAllowed = function(src, ace) return (rights[src] or {})[ace] == true end }
    TriggerClientEvent = function(event, src, list, hidden, ready)
        sent[#sent + 1] = { event = event, src = src, list = list, hidden = hidden, ready = ready }
    end
    TriggerEvent = function(event, src) if event == "te_bridge:commandRightsChanged" then changed[#changed + 1] = src end end
    GetPlayerName = function(src) return src < 90 and "p" or nil end
    CreateThread = function(fn) loop = coroutine.create(fn) end
    Wait = function() coroutine.yield() end
    dofile("te_bridge/server/api/commandhelp.lua")
    coroutine.resume(loop)   -- up to the first Wait

    report("te_a", "furnish", { "furnish", "einrichten" }, "Furnish", { { name = "id", help = "number" }, "junk" }, "command.furnish")
    report("te_b", "radio", { "radio", "funk" }, "Radio", {})
    check(report("te_b", "", {}, "x") == false and report("te_b", "x", "x", "x") == false, "nonsense is refused")
    flush()
    check(#sent == 0, "nobody asked yet, nothing is sent")

    fire("te_bridge:commandHelp:request", 1)
    fire("chat:init", 1)
    fire("te_hud:chat:init", 2)
    check(#sent == 0, "a burst is answered once, later")
    flush()
    check(#sent == 2 and sent[1].event == "te_bridge:commandHelp", "one answer per player")
    local one, two = sent[1].src == 1 and sent[1] or sent[2], sent[1].src == 2 and sent[1] or sent[2]
    check(#one.list == 4 and #one.hidden == 0 and one.ready == true, "the holder of the ACE gets every spelling")
    local furnish = find(one.list, "/furnish")
    check(furnish and furnish.help == "Furnish" and #furnish.params == 1 and furnish.params[1].help == "number",
        "description and parameters arrive, broken ones do not")
    check(#two.list == 2 and find(two.list, "/funk") and not find(two.list, "/furnish"), "others get only the open command")
    check(#two.hidden == 1 and two.hidden[1] == "/einrichten", "the spelling FXServer opens to everyone is hidden for them")

    -- a right given while the server runs
    sent = {}
    rights[2] = { ["command.furnish"] = true }
    exported.refreshCommandHelp()
    exported.refreshCommandHelp()
    flush()
    check(#sent == 1 and sent[1].src == 2 and #sent[1].list == 4 and sent[1].ready == false, "right given: only that player")
    check(#changed == 1 and changed[1] == 2, "other lists of te_hud hear about it")
    -- and taken, without anybody calling refreshCommandHelp
    sent = {}
    rights[2] = {}
    coroutine.resume(loop)
    flush()
    check(#sent == 1 and #sent[1].list == 2 and #sent[1].hidden == 1, "right taken: found by the regular comparison")
    sent = {}
    coroutine.resume(loop)
    flush()
    check(#sent == 0, "nothing changed, nothing sent")

    -- a resource that restarts: its commands go and come back once
    fire("onResourceStop", nil, "te_b")
    flush()
    check(#sent == 2 and not find(sent[1].list, "/radio"), "resource stopped: its commands are gone")
    sent = {}
    report("te_b", "radio", { "radio", "funk" }, "Radio", {})
    report("te_b", "radio", { "radio", "funk" }, "Radio 2", {})
    flush()
    local count = 0
    for _, e in ipairs(sent[1].list) do if e.name == "/radio" then count = count + 1 end end
    check(#sent == 2 and count == 1 and find(sent[1].list, "/radio").help == "Radio 2", "registered twice, listed once")

    -- gone players
    sent = {}
    fire("te_bridge:commandHelp:request", 1)
    fire("playerDropped", 1)
    fire("te_bridge:commandHelp:request", 95)
    flush()
    check(#sent == 0, "a player who left gets nothing")
end

-- client ---------------------------------------------------------------------------------------------------------
do
    install()
    local chat, adds, asked = {}, 0, 0
    -- like the cfx chat: one entry per name
    local function chatAdds(list)
        for _, e in ipairs(list) do
            adds = adds + 1
            local old = chat[e.name]
            if not old or (e.help or "") ~= "" then chat[e.name] = { help = e.help, params = e.params } end
        end
    end
    TriggerEvent = function(event, value) fire(event, nil, value) end
    TriggerServerEvent = function(event) if event == "te_bridge:commandHelp:request" then asked = asked + 1 end end
    on("chat:addSuggestions", chatAdds)
    on("chat:removeSuggestion", function(name) chat[name] = nil end)
    dofile("te_bridge/client/commandhelp.lua")
    check(asked == 1, "the client asks when it starts, so a join and a restart of te_bridge are covered")

    chat["/foreign"] = { help = "" }
    report("te_c", "phone", { "phone", "handy" }, "Phone", { { name = "n", help = "number" } })
    flush()
    check(chat["/phone"].help == "Phone" and chat["/handy"].params[1].name == "n", "client commands reach the chat")
    local list = { { name = "/radio", help = "Radio", params = {} }, { name = "/phone", help = "server text", params = {} } }
    fire("te_bridge:commandHelp", nil, list, { "/einrichten" }, true)
    check(chat["/radio"].help == "Radio" and chat["/phone"].help == "Phone", "server commands too; the client one wins its name")

    adds = 0
    fire("te_bridge:commandHelp", nil, list, { "/einrichten" }, false)
    check(adds == 0, "an unchanged list is not told again")

    -- the chat restarted: it is empty and reports ready
    chat = {}
    fire("te_bridge:commandHelp", nil, list, { "/einrichten" }, true)
    check(chat["/radio"] and chat["/phone"] and chat["/handy"], "a restarted chat gets everything")

    -- the cfx chat lists all commands by name after a resource start
    TriggerEvent("chat:addSuggestions", { { name = "/einrichten", help = "" }, { name = "/radio", help = "" }, { name = "/foreign", help = "" } })
    flush()
    check(chat["/einrichten"] == nil, "a spelling the player may not run is taken out again")
    check(chat["/radio"].help == "Radio" and chat["/foreign"], "the others stay as they are")
    TriggerEvent("chat:addSuggestions", { { name = "/einrichten", help = "of another script" } })
    flush()
    check(chat["/einrichten"] and chat["/einrichten"].help == "of another script", "a foreign entry with a text stays")

    -- right taken, resource stopped, te_bridge stopped
    fire("te_bridge:commandHelp", nil, {}, {}, false)
    check(chat["/radio"] == nil and chat["/phone"], "a command the player lost disappears")
    fire("onClientResourceStop", nil, "te_c")
    flush()
    check(chat["/phone"] == nil and chat["/handy"] == nil, "a stopped resource takes its commands along")
    report("te_c", "phone", { "phone" }, "Phone", {})
    flush()
    fire("onClientResourceStop", nil, "te_bridge")
    check(chat["/phone"] == nil and chat["/foreign"], "te_bridge stops: only its own entries go")
end

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("command_help_test: all checks passed")
