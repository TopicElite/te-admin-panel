-- The chat suggestions te_bridge keeps on the client (te_bridge/client/chatsuggestions.lua) outside of FiveM: every
-- command once with its last text, removed ones gone, still there after a restart of te_bridge.
-- Start from the repository root: lua5.3 src/test/lua/chat_suggestions_test.lua

local failures = 0
local function check(ok, what)
    if not ok then failures = failures + 1 end
    print((ok and "ok   " or "FAILED: ") .. what)
end

local handlers, exported
local bag, replicated = {}, nil
LocalPlayer = { state = setmetatable({}, { __index = function(_, key)
    if key == "set" then return function(_, name, value, all) bag[name] = value; replicated = all end end
    return bag[key]
end }) }

local function start()
    handlers, exported = {}, {}
    GetCurrentResourceName = function() return "te_bridge" end
    AddEventHandler = function(name, fn) handlers[name] = fn end
    RegisterNetEvent = AddEventHandler
    exports = setmetatable({}, { __call = function(_, name, fn) exported[name] = fn end })
    dofile("te_bridge/client/chatsuggestions.lua")
end
local function names()
    local out = {}
    for _, entry in ipairs(exported.getChatSuggestions()) do out[#out + 1] = entry.name end
    return table.concat(out, " ")
end

start()
check(names() == "", "empty after the join")
handlers["chat:addSuggestion"]("/tp", "Teleport", { { name = "x", help = 5 }, "broken", { help = "no name" } })
handlers["chat:addSuggestions"]({ { name = "/give", help = "Give" }, { name = "car" }, "broken", { help = "x" } })
check(names() == "/car /give /tp", "single and list, with a slash, broken ones skipped (" .. names() .. ")")
local tp = exported.getChatSuggestions()[3]
check(tp.help == "Teleport" and #tp.params == 1 and tp.params[1].name == "x" and tp.params[1].help == "5", "help and params kept as plain text")
check(exported.getChatSuggestions()[1].help == "", "no help sent: none invented")
handlers["chat:addSuggestion"]("/tp", "New text")
check(names() == "/car /give /tp" and exported.getChatSuggestions()[3].help == "New text", "sent again: once, with the last text")
handlers["chat:removeSuggestion"]("give")
check(names() == "/car /tp", "removed")
handlers["chat:addSuggestions"](nil)
handlers["chat:removeSuggestion"](nil)
check(names() == "/car /tp", "nil changes nothing")

handlers["onClientResourceStop"]("qb-core")
check(next(bag) == nil, "another resource stops: nothing written")
handlers["onClientResourceStop"]("te_bridge")
check(replicated == false, "kept on this client only")
start()
check(names() == "/car /tp", "still there after a restart of te_bridge")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("all checks passed")
