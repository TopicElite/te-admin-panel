-- Commands of the te_ resources (te_bridge/imports/lib.lua: TE.command, TE.commandName, TE.keybind) outside of
-- FiveM: English name always, the language name from locales/<lang>.json or def.localized, one ACE for every
-- spelling, key bindings on the English name. RegisterCommand and the ACEs behave like FXServer (fx_aces.lua): an
-- unrestricted command grants command.<name> to every player. Start from the repository root:
-- lua5.3 src/test/lua/te_command_test.lua

local fx = dofile("src/test/lua/fx_aces.lua")
local printed = {}
local realPrint = print

local failures = 0
local function check(ok, what)
    if not ok then
        failures = failures + 1
        print("FAILED: " .. what)
    end
end

local LOCALES = {
    ["locales/de.json"] = { ["command.furnish"] = "einrichten", ["command.engine"] = "motor",
        ["command.furnish.help"] = "Einrichten.", ["command.furnish.param1"] = "haus: Nummer: 1 bis 9",
        ["command.furnish.param2"] = "raum", ["command.same"] = "Same", ["command.broken"] = "zwei worte" },
    ["locales/en.json"] = { ["command.furnish"] = "furnish" },
}

local reported   -- what TE.command told te_bridge for the chat: [English name] = { names, help, params, ace }

local function load(server, config)
    reported = {}
    TE = nil
    Config = config
    local keymaps, sent, handlers = {}, {}, {}
    fx.reset()
    fx.install(_G)
    fx.grant(7, "command.furnish")
    fx.grant(7, "command.economy")
    printed = {}
    print = function(text) printed[#printed + 1] = tostring(text) end
    exports = { te_bridge = { reportCommandHelp = function(_, name, names, help, params, ace)
        reported[name] = { names = names, help = help, params = params, ace = ace }
    end } }
    json = { decode = function(raw) return raw end }
    GetCurrentResourceName = function() return "te_test" end
    IsDuplicityVersion = function() return server end
    LoadResourceFile = function(_, path) return LOCALES[path] end
    RegisterNetEvent = function() end
    AddEventHandler = function(name, fn) handlers[name] = fn end
    RegisterKeyMapping = function(name, description, mapper, key) keymaps[name] = { description, mapper, key } end
    TriggerEvent = function(event)
        if event:find("^te_bridge:") then return end   -- the cache request of the client part
        sent[#sent + 1] = event
    end
    TriggerClientEvent = function(event) sent[#sent + 1] = event end
    PlayerId, PlayerPedId, GetPlayerServerId = function() return 1 end, function() return 1 end, function() return 1 end
    GetVehiclePedIsIn, GetEntityCoords = function() return 0 end, function() return nil end
    CreateThread = function() end
    GetResourceState = function() return "started" end
    GetResourceMetadata = function() return nil end
    StartFindKvp = function() return -1 end
    dofile("te_bridge/imports/lib.lua")
    print = realPrint
    return fx.commands, keymaps, sent, handlers
end

local function warned(ace)
    for _, line in ipairs(printed) do if line:find(ace, 1, true) then return true end end
    return false
end

-- server, German: both names, restricted by the ACE of the English name, rest of the line
do
    local commands, _, sent, handlers = load(true)
    TE.setLocale("de")
    local got
    local names = TE.command("furnish", { restricted = true, help = "h" }, function(src, args, raw, rest)
        got = { src = src, args = args, raw = raw, rest = rest }
    end)
    check(#names == 2 and names[1] == "furnish" and names[2] == "einrichten", "English and German name")
    check(commands.furnish and commands.einrichten, "both registered")
    check(commands.furnish.restricted == true, "the English name is registered restricted")
    check(commands.einrichten.restricted == false, "the language name is registered without the native ACE check")
    check(fx.everyone["command.furnish"] == nil, "command.furnish is not granted to every player")
    fx.run("einrichten", 7, { "a", "b" }, "einrichten  a b ")
    check(got and got.src == 7 and got.rest == "a b", "the ACE of the English name allows the German spelling")
    got = nil
    fx.run("einrichten", 8, {}, "einrichten")
    check(got == nil, "a player without the ACE is refused under the language name")
    fx.run("furnish", 8, {}, "furnish")
    check(got == nil, "a player without the ACE is refused under the English name")
    fx.run("furnish", 0, {}, "/furnish x")
    check(got and got.src == 0 and got.rest == "x", "the console is always allowed, a slash is no part of the word")
    check(reported.furnish and reported.furnish.ace == "command.furnish" and reported.furnish.names[2] == "einrichten",
        "a restricted command is reported with its ACE, with every spelling")
    check(#sent == 0 and handlers.playerJoining == nil, "TE.command itself sends nothing to a chat")
    check(TE.commandName("furnish") == "einrichten", "commandName gives the language name")
    check(TE.commandName("unknown") == "unknown", "commandName without a language name gives the name")

    TE.command("open", { help = "help text" }, function() end)
    check(reported.open and reported.open.help == "help text" and reported.open.ace == nil, "open command reported")
end

-- description and parameters: the texts of the command by default, def.text for own texts, def.help / def.params win
do
    load(true)
    TE.setLocale("de")
    TE.command("furnish", nil, function() end)
    local r = reported.furnish
    check(r.help == "Einrichten." and #r.params == 2, "texts command.<name>.help and .param1 …")
    check(r.params[1].name == "haus" and r.params[1].help == "Nummer: 1 bis 9", "name and expected value split at the first colon")
    check(r.params[2].name == "raum" and r.params[2].help == "", "a parameter without a description keeps its name")
    TE.command("furnish", { help = "own", params = { { name = "x", help = "y" } } }, function() end)
    r = reported.furnish
    check(r.help == "own" and #r.params == 1 and r.params[1].name == "x", "def.help and def.params win")
    TE.command("furnish", { params = {} }, function() end)
    check(reported.furnish.help == "Einrichten." and #reported.furnish.params == 0, "an empty def.params means none")
    local texts = { ["command.own.help"] = "Own text", ["command.own.param1"] = "id: player id" }
    TE.command("own", { text = function(key) return texts[key] or key end }, function() end)
    check(reported.own.help == "Own text" and reported.own.params[1].name == "id", "def.text; a returned key is no text")
    TE.command("silent", nil, function() end)
    check(reported.silent == nil, "no text, nothing reported")
    -- a lookup that drops the leading part of a missing key, and one that answers everything: registering still ends
    TE.command("own", { text = function(key) return texts[key] or (key:gsub("^command%.", "")) end }, function() end)
    check(#reported.own.params == 1, "a missing text without its leading part is no text")
    TE.command("endless", { text = function() return "always" end }, function() end)
    check(#reported.endless.params == 10, "a text for every key ends at the limit")
    exports.te_bridge.reportCommandHelp = nil
    check(#TE.command("furnish", nil, function() end) == 2, "an older te_bridge without the export changes nothing")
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
    local commands, keymaps, sent = load(false)
    TE.setLocale("de")
    TE.command("engine", { help = "Motor", keymap = { description = "Engine", key = "G" } }, function() end)
    check(commands.engine and commands.motor, "client: both names")
    check(keymaps.engine and keymaps.engine[3] == "G" and keymaps.motor == nil, "key mapping on the English name")
    check(reported.engine and reported.engine.names[2] == "motor" and #sent == 0, "client command reported with both names")

    local keyOnly = {}
    exports.te_bridge.reportKeyCommand = function(_, name) keyOnly[#keyOnly + 1] = name end
    exports.te_bridge.getKeyCommands = function() return { te_qm_up = true } end
    TE.keybind("+nitro", { description = "Nitro", key = "LCONTROL", press = function() end, release = function() end })
    check(commands["+nitro"] and commands["-nitro"] and keymaps["+nitro"], "+/- key binding")
    TE.keybind("te_qm_up", { description = "Up", key = "UP", press = function() end })
    check(commands.te_qm_up and keymaps.te_qm_up and keymaps.te_qm_up[3] == "UP", "plain key binding")
    check(#keyOnly == 3 and keyOnly[1] == "-nitro" and keyOnly[2] == "+nitro" and keyOnly[3] == "te_qm_up",
        "every key-only name is reported to te_bridge")
    check(#keyOnly == 3 and TE.command("horn", nil, function() end) and #keyOnly == 3, "a typed command is not")
    check(TE.keyCommands().te_qm_up == true, "keyCommands reads te_bridge")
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
    fx.run("moebel", 7, {}, "moebel")
    check(ran == 7, "ACE command.furnish allows the own name")
    ran = nil
    fx.run("moebel", 8, {}, "moebel")
    check(ran == nil, "without the ACE the own name is refused")
    check(commands.moebel.restricted == false and fx.everyone["command.furnish"] == nil,
        "the own name opens command.moebel only, never command.furnish")
end

-- English switched off for a restricted command: the ACE of the English name still guards, and stays closed
do
    load(true, { Commands = { _english = false, furnish = "moebel" } })
    local ran
    TE.command("furnish", { restricted = true }, function(src) ran = src end)
    check(fx.commands.furnish == nil and fx.everyone["command.furnish"] == nil, "English off: command.furnish stays closed")
    fx.run("moebel", 8, {}, "moebel")
    check(ran == nil, "English off: a player without the ACE is refused")
    fx.run("moebel", 7, {}, "moebel")
    check(ran == 7, "English off: the ACE of the English name allows the own name")
end

-- an ACE every player holds protects nothing: refused for players (with one warning), the console still runs
do
    load(true)
    local ran
    TE.command("furnish", { restricted = true }, function(src) ran = src end)
    fx.grantEveryone("command.furnish")   -- e.g. another script registered /furnish without restriction
    print = function(text) printed[#printed + 1] = tostring(text) end
    fx.run("furnish", 7, {}, "furnish")
    check(ran == nil, "everyone holds the ACE: even its holder is refused")
    check(warned("command.furnish"), "a console warning names the ACE")
    local count = #printed
    TE.aceAllowed(7, "command.furnish")
    print = realPrint
    check(#printed == count, "the warning comes once per ACE")
    fx.run("furnish", 0, {}, "furnish")
    check(ran == 0, "the console is still allowed")
    check(TE.aceAllowed(7, "command.economy") == true, "an answer of 1 counts as allowed")
    check(TE.aceAllowed(8, "command.economy") == false, "a missing ACE is refused")
    check(TE.aceAllowed(nil, "command.economy") == false and TE.aceAllowed(7, nil) == false, "nonsense is refused")
end

-- An operator name equal to another command's English name. FXServer: the first registration decides the ACE, the
-- last one the handler. Either order fails closed: no player without the right ACE runs anything.
do
    -- restricted English name first: command.economy stays closed, the later spelling takes over the handler
    load(true, { Commands = { furnish = "economy" } })
    local ran
    TE.command("economy", { restricted = true }, function(src) ran = "economy:" .. src end)
    TE.command("furnish", { restricted = true }, function(src) ran = "furnish:" .. src end)
    check(fx.everyone["command.economy"] == nil, "clash, economy first: command.economy is not opened")
    fx.run("economy", 8, {}, "economy")
    check(ran == nil, "clash, economy first: a player without ACEs runs nothing")
    fx.grant(9, "command.economy")
    fx.run("economy", 9, {}, "economy")
    check(ran == nil, "clash, economy first: the handler is furnish's now and wants command.furnish")
    fx.run("economy", 7, {}, "economy")
    check(ran == "furnish:7", "clash, economy first: the holder of command.furnish runs furnish")

    -- the unrestricted spelling first: command.economy is everybody's, so TE.aceAllowed refuses it for all
    load(true, { Commands = { furnish = "economy" } })
    ran = nil
    TE.command("furnish", { restricted = true }, function(src) ran = "furnish:" .. src end)
    TE.command("economy", { restricted = true }, function(src) ran = "economy:" .. src end)
    print = function(text) printed[#printed + 1] = tostring(text) end
    fx.run("economy", 8, {}, "economy")
    check(ran == nil, "clash, furnish first: a player without ACEs runs nothing")
    fx.run("economy", 7, {}, "economy")
    check(ran == nil, "clash, furnish first: command.economy of everyone is refused for its holders, too")
    print = realPrint
    check(warned("command.economy"), "clash, furnish first: named in the console")
end

-- another resource registers a spelling of ours, before or after
do
    load(true)
    TE.setLocale("de")
    local ran
    RegisterCommand("Furnish", function(src) ran = "foreign:" .. src end, false)   -- before, other case
    TE.command("furnish", { restricted = true }, function(src) ran = "ours:" .. src end)
    print = function(text) printed[#printed + 1] = tostring(text) end
    fx.run("furnish", 8, {}, "furnish")
    check(ran == nil, "foreign before: the ACE is everyone's, our handler refuses every player")
    print = realPrint
    fx.run("furnish", 0, {}, "furnish")
    check(ran == "ours:0", "foreign before: the last registration (ours) has the handler")

    load(true)
    TE.setLocale("de")
    ran = nil
    TE.command("furnish", { restricted = true }, function(src) ran = "ours:" .. src end)
    RegisterCommand("FURNISH", function(src) ran = "foreign:" .. src end, false)    -- after, other case
    check(fx.everyone["command.furnish"] == nil, "foreign after: command.furnish stays restricted")
    fx.run("furnish", 8, {}, "furnish")
    check(ran == nil, "foreign after: FXServer still refuses a player without the ACE")
    fx.run("einrichten", 8, {}, "einrichten")
    check(ran == nil, "foreign after: the language name of ours still checks command.furnish")
end

-- restricted counts for any value but false/nil; a refusal tells the player through te_bridge, the spellings are reported
do
    load(true)
    TE.setLocale("de")
    local refused, reported = {}, nil
    exports.te_bridge.refuseCommand = function(_, src) refused[#refused + 1] = src end
    exports.te_bridge.reportRestrictedCommand = function(_, names, ace) reported = { names = names, ace = ace } end
    local ran
    TE.command("furnish", { restricted = 1 }, function(src) ran = src end)
    check(fx.commands.furnish.restricted == true, "restricted = 1 registers restricted")
    check(reported and reported.ace == "command.furnish" and reported.names[2] == "einrichten",
        "the spellings of a restricted command are reported with their ACE")
    fx.run("einrichten", 8, {}, "einrichten")
    check(ran == nil and refused[1] == 8, "a refused player is told")
    fx.run("einrichten", 7, {}, "einrichten")
    check(ran == 7 and #refused == 1, "an allowed player is not")
    TE.command("tuning", { restricted = false }, function() end)
    check(fx.commands.tuning.restricted == false, "restricted = false is no restriction")

    -- suggestions: a spelling of a restricted command counts with the ACE of its English name
    exports.te_bridge.getRestrictedCommands = function() return { furnish = "command.furnish", einrichten = "command.furnish" } end
    GetRegisteredCommands = function()
        local list = {}
        for name in pairs(fx.commands) do list[#list + 1] = { name = name } end
        return list
    end
    local function has(list, name) for _, n in ipairs(list) do if n == name then return true end end return false end
    local mine, theirs = TE.allowedCommands(7), TE.allowedCommands(8)
    check(has(mine, "einrichten") and has(mine, "furnish") and has(mine, "tuning"), "suggestions: the holder sees both spellings")
    check(not has(theirs, "einrichten") and not has(theirs, "furnish") and has(theirs, "tuning"),
        "suggestions: others see neither spelling, only commands for everyone")
end

-- TE.admin.allowed: the ACE counts only while not every player holds it
do
    load(true)
    exports.te_bridge.canUseAdminTool = function() return false end
    check(TE.admin.allowed(7, "economy", "command.economy") == true, "admin tool: the ACE counts")
    check(TE.admin.allowed(8, "economy", "command.economy") == false, "admin tool: without the ACE refused")
    fx.grantEveryone("command.economy")
    print = function(text) printed[#printed + 1] = tostring(text) end
    check(TE.admin.allowed(7, "economy", "command.economy") == false, "admin tool: an ACE of everyone is refused")
    print = realPrint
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
