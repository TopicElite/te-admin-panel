-- Calls between resources as FiveM carries them, for the Lua tests (not a test itself: no _test suffix). Arguments and
-- results are packed with msgpack (citizen/scripting/lua/scheduler.lua, set_array('without_hole')):
--   results    a list with a nil in it becomes a map and is unpacked with the length of a map: everything from the first
--              nil on is lost. `return nil, reason` arrives as no value at all, `return true, nil, x` as true alone.
--   arguments  keep their places, but a list with holes that also ends in nil can be cut at the first hole.
--   tables     are copies in both directions, without metatables; changing one does not reach the other side.
--   functions  become references: callable tables, so type(fn) is "table" on the other side.
-- A stub that skips this keeps the tests green while the caller gets less than the function returned.
--
--   local fx = dofile("src/test/lua/fx_exports.lua")
--   exports = fx.exports(exports)      every exports.<resource>:<name>(…) of the stub goes through the border
--   fx.cross(fn)                       one function as another resource sees it
--   fx.registry(tbl)                   table of registered exports whose functions are handed out crossed
local fx = {}

local function isCallable(value)
    local mt = type(value) == "table" and getmetatable(value)
    return type(value) == "function" or type(mt) == "table" and mt.__call ~= nil
end

local carry

local function results(...)
    local packed, n = { ... }, select("#", ...)
    local last = 0
    while last < n and packed[last + 1] ~= nil do last = last + 1 end
    local out = {}
    for i = 1, last do out[i] = carry(packed[i]) end
    return table.unpack(out, 1, last)
end

local function arguments(...)
    local n = select("#", ...)
    local out = {}
    for i = 1, n do out[i] = carry((select(i, ...))) end
    -- the constructor sizes the list like msgpack does, `#` then decides how much of it is handed over
    local list = { table.unpack(out, 1, n) }
    return table.unpack(list)
end

function fx.cross(fn)
    return function(...) return results(fn(arguments(...))) end
end

function carry(value, seen)
    if isCallable(value) then
        local call = fx.cross(value)
        return setmetatable({ __cfx_functionReference = "ref" }, {
            __call = function(_, ...) return call(...) end,
            __index = function() error("Cannot index a funcref", 2) end,
        })
    end
    if type(value) ~= "table" then return value end
    seen = seen or {}
    if seen[value] then error("a table that contains itself cannot be sent", 2) end
    seen[value] = true
    local out = {}
    for k, v in pairs(value) do out[k] = carry(v, seen) end
    seen[value] = nil
    return out
end
fx.carry = carry

--- `inner` answers like the stub of a test: inner[resource][name](self, …); inner(name, fn) registers an export.
function fx.exports(inner)
    return setmetatable({}, {
        __call = function(_, name, fn) return inner(name, fn) end,
        __index = function(_, resource)
            local target = inner[resource]
            if target == nil then return nil end
            return setmetatable({}, {
                __index = function(_, name)
                    local fn = target[name]
                    if fn == nil then return nil end
                    return function(_, ...) return fx.cross(function(...) return fn(target, ...) end)(...) end
                end,
                __newindex = function(_, name, fn) target[name] = fn end,   -- a test changes the stub later
            })
        end,
    })
end

function fx.registry(registered)
    return setmetatable({}, {
        __newindex = function(_, name, fn) registered[name] = fn end,
        __index = function(_, name) return registered[name] and fx.cross(registered[name]) end,
    })
end

return fx
