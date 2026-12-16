-- Console output, the log script of te_bridge and commands for every player.
-- Framework, vehicles, inventory and every call to the panel go through te_bridge (docs/bridge.md):
-- no framework object and no HTTP in this resource.

Bridge = exports.te_bridge

print("^2[te_staff] started^0")

function debugPrint(fmt, ...)
    if Config.Debug then
        print(("^5[te_staff] DEBUG: " .. fmt .. "^0"):format(...))
    end
end

function consolePrint(fmt, ...) print(("^2[te_staff] " .. fmt .. "^0"):format(...))  end
function errorPrint(fmt, ...)   print(("^1[te_staff] ERROR: " .. fmt .. "^0"):format(...)) end

--- Log of te_bridge (area log). options.team = { category, target } marks a team action: te_bridge stores it in the
--- panel (with or without a log script) and routes it to the Discord webhook of its category.
--- Categories: menu (admin menu and quick menu), command (admin commands), devtools, jobs, world (in-game editors),
--- bundle (bundles opened or emptied in the game, refunds from the web panel).
function staffLog(event, level, actor, data, options)
    Bridge:log(event, level, actor, data, options)
end

--- Command for every player with a loaded character, through TE.command (English name + the name of the language,
--- chat suggestions for both). The one argument is the whole rest of the line, so "AB 123" stays one plate and a
--- number no number argument (ox_lib's typed arguments handed over only the first word once).
--- handler(src, text); text is nil when nothing was given.
function RegisterPlayerCommand(name, help, argName, argHelp, handler)
    Locale.command(name, {
        help   = help,
        params = { { name = argName, help = argHelp } },
    }, function(src, _, _, rest)
        if not src or src <= 0 or not Bridge:getCharacterId(src) then return end
        handler(src, rest ~= '' and rest or nil)
    end)
end
