-- Commands and ACEs as FXServer handles them, for the Lua tests (not a test itself: no _test suffix).
-- RegisterCommand(name, fn, false) grants command.<name> to builtin.everyone; RegisterCommand(name, fn, true) grants
-- nothing, and FXServer runs the handler for a player only when the player holds command.<name>. A stub that skips
-- this keeps the tests green while every player may run a restricted command. Names and ACEs are case-insensitive;
-- when two registrations share a name, the first one decides the ACE and the last one the handler.
--
--   local fx = dofile("src/test/lua/fx_aces.lua")
--   fx.install(_G)                     RegisterCommand, IsPlayerAceAllowed, IsPrincipalAceAllowed
--   fx.grant("7", "command.furnish")   ACE of player 7 (server id as text, like FXServer's principals)
--   fx.grantEveryone("command.x")      what server.cfg or another resource's unrestricted command would do
--   fx.run("name", src, args, raw)     typed command: FXServer's gate, then the handler; → true when the handler ran
local fx = { commands = {}, everyone = {}, players = {} }

function fx.reset()
    fx.commands, fx.everyone, fx.players = {}, {}, {}
end

function fx.grant(src, ace)
    local key = tostring(src)
    fx.players[key] = fx.players[key] or {}
    fx.players[key][ace:lower()] = true
end

function fx.grantEveryone(ace) fx.everyone[ace:lower()] = true end

local function holds(src, ace)
    ace = ace:lower()
    if fx.everyone[ace] then return true end
    local own = fx.players[tostring(src)]
    return own ~= nil and own[ace] == true
end

function fx.install(env)
    env.RegisterCommand = function(name, fn, restricted)
        local key = name:lower()
        local existing = fx.commands[key]
        if existing then
            existing.fn = fn
            return
        end
        fx.commands[key] = { fn = fn, restricted = restricted }
        if not restricted then fx.everyone["command." .. key] = true end
    end
    -- some builds answer 1 instead of true; the code under test must take both
    env.IsPlayerAceAllowed = function(src, ace) return holds(src, ace) and 1 or false end
    env.IsPrincipalAceAllowed = function(principal, ace)
        return principal == "builtin.everyone" and fx.everyone[ace:lower()] == true
    end
end

function fx.run(name, src, args, raw)
    local command = fx.commands[name:lower()]
    if not command then return false end
    if command.restricted and src ~= 0 and not holds(src, "command." .. name:lower()) then return false end
    local ran = false
    local fn = command.fn
    command.fn = function(...) ran = true return fn(...) end
    command.fn(src, args or {}, raw or name)
    command.fn = fn
    return ran
end

return fx
