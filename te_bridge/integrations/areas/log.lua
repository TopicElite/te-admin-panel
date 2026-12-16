-- Server export log(event, level, actor, data, options) for an additional log script; the panel keeps its own
-- log. A provider gets the same arguments; options.resource is the resource that called the export (a
-- caller may set it), so the log script files the entry under the script it came from.
--   event  PascalCase name, unique within the calling resource
--   level  debug | info | warn | error
--   actor  server id, character id of an offline character, or nil
--   data   table with machine-readable keys
--   options = { test = true (marks a test entry), resource = name, category = name for routing,
--               team = { category, target, actor, targetInfo } (a team action, server/panel/teamlog.lua) } or nil
-- warn and error are always printed to the server console as well, whether a log script runs or the
-- area is off: an error must never vanish only because nobody installed a log script. debug and info
-- go to the log script only.
-- Besides the log script:
--   - a team action (options.team) goes to the panel through the event queue and is stored there, with or
--     without a log script;
--   - the built-in provider "discord" sends to Discord webhooks (server/core/discordlog.lua). Chosen as the
--     log script (log = "discord") it is the only one; otherwise a webhook that is set still gets its entries
--     alongside the log script (setting discordLog.alongside, default on). No webhook set = nothing goes out.

Integrations.area("log", {
    side = "server",
    required = { "write" },
    custom = "write",
})

LogConsole = {}

local CONSOLE = { warn = { colour = 3, label = "warn" }, error = { colour = 1, label = "error" } }
local MAX_LENGTH = 500

--- The text of an entry for the console: data.message when there is one, else the event with its keys.
function LogConsole.text(event, data)
    if type(data) == "table" and type(data.message) == "string" and data.message ~= "" then
        return (data.message:gsub("[\r\n]+", " "):sub(1, MAX_LENGTH))
    end
    local parts = {}
    if type(data) == "table" then
        local keys = {}
        for k, v in pairs(data) do
            if type(v) ~= "table" and type(v) ~= "function" then keys[#keys + 1] = tostring(k) end
        end
        table.sort(keys)
        for _, k in ipairs(keys) do parts[#parts + 1] = k .. "=" .. tostring(data[k]) end
    end
    local text = tostring(event or "?")
    if #parts > 0 then text = text .. " " .. table.concat(parts, " ") end
    return (text:gsub("[\r\n]+", " "):sub(1, MAX_LENGTH))
end

--- The console line for warn/error, nil for every other level.
function LogConsole.line(resource, event, level, data)
    local style = CONSOLE[level]
    if not style then return nil end
    return ("^%d[%s] %s:^7 %s"):format(style.colour, tostring(resource), style.label, LogConsole.text(event, data))
end

-- Built in, never chosen by "auto": only log = "discord" makes Discord the log script.
Integrations.provide("log", {
    id = "discord",
    write = function(event, level, actor, data, options)
        if not DiscordLog then error("only on the server", 0) end
        return DiscordLog.write(event, level, actor, data, options, options and options.people)
    end,
})

if Integrations.IS_SERVER then
    exports("log", function(event, level, actor, data, options)
        local opts = {}
        if type(options) == "table" then for k, v in pairs(options) do opts[k] = v end end
        if type(opts.resource) ~= "string" or opts.resource == "" then
            opts.resource = GetInvokingResource() or GetCurrentResourceName()
        end
        if opts.team == true then opts.team = {} end
        local people = nil
        if type(opts.team) == "table" and TeamLog then
            if type(opts.category) ~= "string" and type(opts.team.category) == "string" then opts.category = opts.team.category end
            people = TeamLog.people(actor, opts)
            TeamLog.report(event, level, data, opts, people)
        end
        local line = LogConsole.line(opts.resource, event, level, data)
        if line then print(line) end
        opts.people = people
        local handled = Integrations.call("log", "write", event, level, actor, data, opts)
        if DiscordLog and DiscordLog.alongside(Integrations.get("log")) then
            local ok, err = pcall(DiscordLog.write, event, level, actor, data, opts, people)
            if not ok then print(("^1[te_bridge] discord log: %s^0"):format(tostring(err))) end
        end
        return handled
    end)
end
