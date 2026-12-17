-- Event queue of te_bridge (te_bridge/server/core/eventqueue.lua) outside of FiveM, over a KVP store in a table:
-- order, write order of the head against a stop in between, holes and broken entries, leftovers after a restart.
-- Start from the repository root: lua5.3 src/test/lua/eventqueue_test.lua

local failures = 0
local function check(ok, what)
    if ok then print("ok   " .. what) else
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

-- KVP store; `stopAfter` = number of writes before the "server stops" (an error ends the running code)
local kvp, stopAfter = {}, nil
local function write(key, value)
    if stopAfter then
        if stopAfter == 0 then error("server stopped") end
        stopAfter = stopAfter - 1
    end
    kvp[key] = value
end
function GetResourceKvpInt(key) return tonumber(kvp[key]) or 0 end
function GetResourceKvpString(key) return kvp[key] end
function SetResourceKvpInt(key, value) write(key, value) end
function SetResourceKvp(key, value) write(key, value) end
function DeleteResourceKvp(key) write(key, nil) end
function GetGameTimer() return 0 end

-- JSON: tables are kept by reference, "garbage" cannot be decoded
local stored = {}
json = {
    encode = function(t) stored[#stored + 1] = t return "J" .. #stored end,
    decode = function(text) return stored[tonumber(text:match("^J(%d+)$") or "")] or error("broken JSON") end,
}

local threads = {}
Citizen = {
    CreateThread = function(fn) threads[#threads + 1] = fn end,
    Wait = function(ms) coroutine.yield(ms) end,
    SetTimeout = function() end,
    Await = function(p) return p.value end,
}
promise = { new = function() return { resolve = function(self, v) self.value = v end } end }

local sent = {}
Http = { send = function(_, path, body, cb)
    sent[#sent + 1] = { path = path, body = json.decode(body) }
    cb(200, "")
end }
Config = { URL = "http://panel" }
local console, errors = {}, {}
function consolePrint(fmt, ...) console[#console + 1] = fmt:format(...) end
function errorPrint(fmt, ...) errors[#errors + 1] = fmt:format(...) end
function debugPrint() end

dofile("te_bridge/server/core/panelanswer.lua")

-- loads the queue like a (re)start of the resource; returns a step function that runs the sender until it waits
local function start()
    threads = {}
    dofile("te_bridge/server/core/eventqueue.lua")
    local sender = coroutine.create(threads[2])
    return function()
        local ok, err = coroutine.resume(sender)
        if not ok then error(err) end
    end
end

-- ---- order and write order ----
local step = start()
EventQueue.push("/a", "A", { n = 1 })
EventQueue.push("/b", "B", { n = 2 })
check(EventQueue.pending() == 2, "two events waiting")
step()
check(#sent == 2 and sent[1].path == "/a" and sent[2].path == "/b", "sent in order")
check(EventQueue.pending() == 0 and kvp["evq:e:0"] == nil and kvp["evq:e:1"] == nil, "entries deleted after sending")
check(GetResourceKvpInt("evq:head") == 2, "head saved")

-- a stop right after saving the head: the entry stays behind, nothing is sent twice, the leftover is removed
EventQueue.push("/c", "C", { n = 3 })
sent = {}
stopAfter = 1   -- the head is written, the delete of the entry is not
local stopped = not pcall(step)
stopAfter = nil
check(stopped and GetResourceKvpInt("evq:head") == 3 and kvp["evq:e:2"] ~= nil, "head saved before the entry is deleted")
step = start()
check(kvp["evq:e:2"] == nil, "leftover behind the head removed at the start")
check(EventQueue.pending() == 0, "nothing waits after the restart")

-- ---- holes and broken entries ----
EventQueue.push("/d", "D", { n = 4 })
EventQueue.push("/e", "E", { n = 5 })
EventQueue.push("/f", "F", { n = 6 })
kvp["evq:e:3"] = nil          -- a hole, as a stop between delete and saving the head left it before
kvp["evq:e:4"] = "garbage"    -- stored, but not an entry
sent, console, errors = {}, {}, {}
step()
check(#sent == 1 and sent[1].path == "/f", "the hole and the broken entry are skipped, the next one is sent")
local holeLine = false
for _, line in ipairs(console) do holeLine = holeLine or line:find("entry 3 is missing", 1, true) ~= nil end
check(holeLine, "a hole is only a console line")
check(#errors == 1 and errors[1]:find("entry 4 is not readable", 1, true), "a broken entry is an error")

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("eventqueue_test: all checks passed")
