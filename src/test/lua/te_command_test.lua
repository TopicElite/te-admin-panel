-- Commands of the te_ resources (te_bridge/imports/lib.lua: TE.command, TE.commandName, TE.keybind) outside of
-- FiveM: English name always, the language name from locales/<lang>.json or def.localized, one ACE for every
-- spelling, key bindings on the English name. Start from the repository root: lua5.3 src/test/lua/te_command_test.lua

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local LOCALES = {
    ["locales/de.json"] = { ["command.furnish"] = "einrichten", ["command.engine"] = "motor",
        ["command.same"] = "Same", ["command.broken"] = "zwei worte" },
    ["locales/en.json"] = { ["command.furnish"] = "furnish" },
}

local function load(server, config)
    TE = nil
    Config = config
    local commands, keymaps, suggestions, handlers = {}, {}, {}, {}
    local aces = { ["7"] = { ["command.furnish"] = true } }
    exports = { te_bridge = {} }
    json = { decode = function(raw) return raw end }
    GetCurrentResourceName = function() return "te_test" end
    IsDuplicityVersion = function() return server end
    LoadResourceFile = function(_, path) return LOCALES[path] end
    RegisterNetEvent = function() end
    AddEventHandler = function(name, fn) handlers[name] = fn end
    RegisterCommand = function(name, fn, restricted) commands[name] = { fn = fn, restricted = restricted } end
    RegisterKeyMapping = function(name, description, mapper, key) keymaps[name] = { description, mapper, key } end
    TriggerEvent = function(event, name)
        if event:find("^te_bridge:") then return end   -- the cache request of the client part
        suggestions[#suggestions + 1] = { event, name }
    end
    TriggerClientEvent = function(event, target, name) suggestions[#suggestions + 1] = { event, name, target } end
    IsPlayerAceAllowed = function(src, ace) return aces[src] ~= nil and aces[src][ace] == true end
    PlayerId, PlayerPedId, GetPlayerServerId = function() return 1 end, function() return 1 end, function() return 1 end
    GetVehiclePedIsIn, GetEntityCoords = function() return 0 end, function() return nil end
    CreateThread = function() end
    dofile("te_bridge/imports/lib.lua")
    return commands, keymaps, suggestions, handlers
end

-- server, German: both names, restricted by the ACE of the English name, rest of the line
do
    local commands, _, suggestions, handlers = load(true)
    TE.setLocale("de")
    local got
    local names = TE.command("furnish", { restricted = true, help = "h" }, function(src, args, raw, rest)
        got = { src = src, args = args, raw = raw, rest = rest }
    end)
    check(#names == 2 and names[1] == "furnish" and names[2] == "einrichten", "English and German name")
    check(commands.furnish and commands.einrichten, "both registered")
    check(commands.einrichten.restricted == false, "registered without the native ACE check")
    commands.einrichten.fn(7, { "a", "b" }, "einrichten  a b ")
    check(got and got.src == 7 and got.rest == "a b", "the ACE of the English name allows the German spelling")
    got = nil
    commands.einrichten.fn(8, {}, "einrichten")
    check(got == nil, "a player without the ACE is refused")
    commands.furnish.fn(0, {}, "/furnish x")
    check(got and got.src == 0 and got.rest == "x", "the console is always allowed, a slash is no part of the word")
    check(#suggestions == 0 and handlers.playerJoining == nil, "no suggestions for restricted server commands")
    check(TE.commandName("furnish") == "einrichten", "commandName gives the language name")
    check(TE.commandName("unknown") == "unknown", "commandName without a language name gives the name")

    TE.command("open", { help = "help text" }, function() end)
    check(#suggestions == 1 and suggestions[1][3] == -1, "server suggestion sent to everyone")
    check(handlers.playerJoining ~= nil, "joining players get the suggestions")
end

-- names the language does not change, broken names, def.localized, aliases
do
    local commands = load(true)
    TE.setLocale("de")
    check(#TE.command("same", nil, function() end) == 1, "a language name that only differs in case is no second name")
    check(#TE.command("broken", nil, function() end) == 1, "a language name with spaces is ignored")
    check(#TE.command("plain", function() end) == 1 and commands.plain, "def may be left out")
    local names = TE.command("tuning", { localized = "abstimmen", aliases = { "/tune", "abstimmen" } }, function() end)
    check(#names == 3 and names[2] == "abstimmen" and names[3] == "tune", "localized + alias, no duplicate")
    check(#TE.command("raw", { localized = "command.raw", key = "command.raw" }, function() end) == 1,
        "a text function that returns the key gives no second name")
    check(#TE.command("bad name", nil, function() end) == 0, "an English name with a space is refused")
end

-- English: only the English name
do
    load(true)
    TE.setLocale("en")
    check(#TE.command("furnish", nil, function() end) == 1, "English: one name")
end

-- client: key mapping on the English name, suggestions locally, key-only commands
do
    local commands, keymaps, suggestions = load(false)
    TE.setLocale("de")
    TE.command("engine", { help = "Motor", keymap = { description = "Engine", key = "G" } }, function() end)
    check(commands.engine and commands.motor, "client: both names")
    check(keymaps.engine and keymaps.engine[3] == "G" and keymaps.motor == nil, "key mapping on the English name")
    check(#suggestions == 2 and suggestions[1][1] == "chat:addSuggestion" and suggestions[2][2] == "/motor",
        "client suggestion for both names")

    TE.keybind("+nitro", { description = "Nitro", key = "LCONTROL", press = function() end, release = function() end })
    check(commands["+nitro"] and commands["-nitro"] and keymaps["+nitro"], "+/- key binding")
    TE.keybind("te_qm_up", { description = "Up", key = "UP", press = function() end })
    check(commands.te_qm_up and keymaps.te_qm_up and keymaps.te_qm_up[3] == "UP", "plain key binding")
end

-- the operator's names: Config.Commands keyed by the English name
do
    local commands = load(true, { Locale = "de", Commands = { furnish = "moebel", engine = { en = "drive" },
        open = false, same = "SAME", empty = "" } })
    TE.setLocale("de")
    local names = TE.command("furnish", { restricted = true }, function() end)
    check(#names == 2 and names[2] == "moebel" and commands.einrichten == nil, "own name replaces the language name")
    check(TE.commandName("furnish") == "moebel", "commandName gives the own name")
    names = TE.command("engine", nil, function() end)
    check(#names == 2 and names[2] == "motor", "per language: a missing language keeps the language name")
    check(#TE.command("open", { help = "h" }, function() end) == 0 and commands.open == nil, "false: command off")
    check(TE.commandName("open") == "open", "commandName of a command that is off gives the English name")
    check(#TE.command("empty", nil, function() end) == 0, "'' turns a command off as well")
    check(#TE.command("same", nil, function() end) == 1, "the English name in any case changes nothing")
    check(TE.commandName("furnish") == "moebel", "unchanged after further commands")
end

-- restricted with an own name: the ACE of the English name still counts
do
    local commands = load(true, { Commands = { furnish = "moebel" } })
    local ran
    TE.command("furnish", { restricted = true }, function(src) ran = src end)
    commands.moebel.fn(7, {}, "moebel")
    check(ran == 7, "ACE command.furnish allows the own name")
    ran = nil
    commands.moebel.fn(8, {}, "moebel")
    check(ran == nil, "without the ACE the own name is refused")
end

-- per language with the language of Config.Locale (no TE.setLocale), lower-case config, legacy keys
do
    local commands = load(true, { locale = "de", commands = { furnish = { de = "moebel", en = "decorate" } } })
    check(TE.command("furnish", nil, function() end)[2] == "moebel", "Config.locale picks the language")
    TE.command("tuning", { localized = "abstimmen", lang = "en" }, function() end)
    check(commands.abstimmen, "def.lang does not drop the language name without an entry")
    TE.command("radioblock", { legacy = "funksperre" }, function() end)
    check(commands.funksperre, "legacy: an older config key counts without an entry")
    load(true, { Commands = { radioblock = "sperre" } })
    check(TE.command("radioblock", { legacy = "funksperre" }, function() end)[2] == "sperre", "the entry wins over legacy")
    load(true, {})
    check(#TE.command("radioblock", { legacy = false }, function() end) == 0, "legacy false: off")
end

-- _english = false: only the other name, unless none is left or a key binding needs it
do
    local commands = load(false, { Commands = { _english = false, furnish = "moebel" } })
    TE.setLocale("de")
    local names = TE.command("furnish", nil, function() end)
    check(#names == 1 and names[1] == "moebel" and commands.furnish == nil, "English name dropped")
    check(#TE.command("plain", nil, function() end) == 1 and commands.plain, "no other name: English stays")
    TE.command("engine", { keymap = { key = "G" } }, function() end)
    check(commands.engine and commands.motor, "a key binding keeps the English name")
end

-- TE.setCommands wins over Config; commandName for a command of the other side
do
    local commands = load(true, { Commands = { furnish = "moebel" } })
    TE.setLocale("de")
    TE.setCommands({ furnish = "bauen" })
    TE.command("furnish", nil, function() end)
    check(commands.bauen and commands.moebel == nil, "setCommands replaces Config.Commands")
    check(TE.commandName("engine") == "motor", "commandName of an unregistered command: language name")
    TE.setCommands({ engine = "antrieb" })
    check(TE.commandName("engine") == "antrieb", "commandName of an unregistered command: own name")
    TE.setCommands(nil)
    check(TE.commandName("engine") == "motor", "setCommands(nil) = no own names")
end

if failures > 0 then
    print(("%d check(s) failed"):format(failures))
    os.exit(1)
end
print("te_command_test: all checks passed")
