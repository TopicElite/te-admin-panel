-- Helpers for scripts that build on te_bridge, loaded into the calling resource:
--   shared_script '@te_bridge/imports/lib.lua'
-- Global table TE:
--   TE.callback.register(name, fn(src, ...) → ...)      server; client: fn(...) → ...
--   TE.callback.registerCb(name, fn(src, cb, ...))       server, callback style (old ESX callbacks)
--   TE.callback.await(name, ...)                         client → server; server: await(name, src, ...)
--   TE.callback.trigger(name, cb, ...)                   client, callback style
--   TE.locale(key, ...)                                  text from locales/<lang>.json (lang: TE.setLocale)
--   TE.setLocale(code) → short code                      'de-DE', 'en_US', ' DE ' → 'de', 'en'; nothing usable → 'en'
--   TE.languageCode(code), TE.getLocale()                the same shortening alone; the language set last
--   TE.command(name, def, handler)                       command under its English name + the language name
--   TE.aceAllowed(src, ace)                              server: player has the ACE; refused when everyone has it
--   TE.commandName(name), TE.keybind(name, def)          typed name in the language; key-only commands (client)
--   TE.keyCommands()                                     client: the key-only commands of every resource
--   TE.chatSuggestions()                                 client: the chat suggestions of every script since the join
--   TE.setCommands(tbl)                                  the operator's command names (default: Config.Commands)
--   TE.bridgeVersion(), TE.bridgeAtLeast('1.1.0')        version of the running te_bridge (since 1.1.0)
--   TE.parseVersion(text), TE.compareVersions(a, b)      MAJOR.MINOR.PATCH, compare → -1/0/1 by SemVer (since 1.1.0)
--   TE.uiTheme(), TE.onUiTheme(fn(theme))                theme of the in-game UI, a copy; on change (since 1.2.0)
--   TE.money(amount, language?)                          a whole amount as text, "$6,200" / "6.200 $" (since 1.2.0)
--   TE.date(epoch, withTime?, language?)                 Unix seconds as text, "2026-12-23 14:51" / "23.12.2026 14:51" (since 1.2.0)
--   TE.bridge, TE.bridgeReady()                          exports.te_bridge across a restart of te_bridge: calls kept,
--                                                        waited for or given up by class (TE.BRIDGE_CALLS, since 1.2.0)
-- Server: TE.getPlayer(src), TE.getPlayerByIdentifier(id), TE.getPlayers(), TE.notify(src, text, kind),
--         TE.onConfig(name, fn(data, revision)), TE.publishFileConfig(name, data), TE.publishConfig(name, data, author)
--         config channel (since 1.2.0)
--         TE.admin.register(tool), TE.admin.unregister(id), TE.admin.allowed(src, id, ace)   admin tools (since 1.2.0)
--         TE.warnForeign(list)   one console warning per running script that works against this one (since 1.2.0)
-- Client: TE.cache (ped, playerId, serverId, vehicle, seat, coords), TE.onCache(key, fn(new, old)),
--         TE.requestModel(model), TE.requestAnimDict(dict), TE.notify(text, kind), TE.getJob(),
--         TE.getCharacterId(), TE.isLoaded()  (the last three read a cache fed by te_bridge's events),
--         TE.waitForBridge(timeoutMs) → true once te_bridge runs on this client (start paths only, before its exports),
--         TE.prompt.show(key, text, opts) → may react now, TE.prompt.hide(key)   own key loops (since 1.2.0)
--         TE.sendUiTheme()  NUI message { action = "te:theme", theme } with TE.uiTheme() (since 1.2.0)
--         TE.nui.open(message, opts), TE.nui.send(message), TE.nui.close(message), TE.nui.isReady()
--                           messages and focus of the own NUI page, kept until the page reported ready (since 1.2.0)
-- Callbacks are events of the calling resource (`__te_cb:<resource>:<name>`); answers only count from
-- the player that was asked.

TE = TE or {}

local RESOURCE = GetCurrentResourceName()
local IS_SERVER = IsDuplicityVersion()
local bridge = exports.te_bridge
-- the exports of te_bridge without the restart handling below, for the version checks
local rawBridge = bridge
local TIMEOUT_MS = 15000

-- ---- whole numbers as coordinates ----

-- A native reads the bits of its argument as a float: the Lua integer -930 becomes NaN. A ped or vehicle put there is
-- synchronised and takes down every client around it ("Pool Full"), without a hint at the script. Whole numbers come
-- from config files, the panel (JSON) and the database, so the natives that place something turn them into floats here,
-- whatever the source. { first, last } = the float parameters; drawing natives are left out, they run every frame and
-- a wrong value only hides the marker.
local FLOAT_PARAMETERS = {
    SetEntityCoords = { 2, 4 }, SetEntityCoordsNoOffset = { 2, 4 }, SetPedCoordsKeepVehicle = { 2, 4 },
    SetEntityHeading = { 2, 2 }, SetEntityRotation = { 2, 4 }, SetEntityVelocity = { 2, 4 },
    SetEntityAngularVelocity = { 2, 4 }, ApplyForceToEntity = { 3, 8 }, ApplyForceToEntityCenterOfMass = { 3, 5 },
    AttachEntityToEntity = { 4, 9 }, NetworkResurrectLocalPlayer = { 1, 4 },
    CreatePed = { 3, 6 }, CreateVehicle = { 2, 5 }, CreateVehicleServerSetter = { 3, 6 },
    CreateObject = { 2, 4 }, CreateObjectNoOffset = { 2, 4 }, AddDoorToSystem = { 3, 5 }, AddRope = { 1, 7 },
    AddExplosion = { 1, 3 }, ClearAreaLeaveVehicleHealth = { 1, 4 },
    RequestCollisionAtCoord = { 1, 3 }, NewLoadSceneStart = { 1, 7 }, SetFocusPosAndVel = { 1, 6 },
    AddBlipForCoord = { 1, 3 }, AddBlipForRadius = { 1, 4 }, SetBlipCoords = { 2, 4 }, SetNewWaypoint = { 1, 2 },
    SetCamCoord = { 2, 4 }, SetCamRot = { 2, 4 }, PointCamAtCoord = { 2, 4 }, CreateCamWithParams = { 2, 8 },
    TaskGoStraightToCoord = { 2, 5 }, TaskFollowNavMeshToCoord = { 2, 5 }, TaskWanderInArea = { 2, 5 },
    GetClosestVehicle = { 1, 4 }, GetClosestObjectOfType = { 1, 4 }, GetInteriorAtCoords = { 1, 3 },
    GetSafeCoordForPed = { 1, 3 },
}
-- a vector fills as many parameters as it has parts
local VECTOR_WIDTH = { vector2 = 2, vector3 = 3, vector4 = 4, quat = 4 }

for name, range in pairs(FLOAT_PARAMETERS) do
    local native, first, last = _G[name], range[1], range[2]
    if type(native) == "function" then
        _G[name] = function(...)
            local args, parameter = table.pack(...), 1
            for i = 1, args.n do
                if parameter > last then break end
                local value = args[i]
                if parameter >= first and math.type(value) == "integer" then args[i] = value + 0.0 end
                parameter = parameter + (VECTOR_WIDTH[type(value)] or 1)
            end
            return native(table.unpack(args, 1, args.n))
        end
    end
end

-- ---- callbacks ----

TE.callback = {}
local pending, sequence = {}, 0

local function requestEvent(name) return ("__te_cb:%s:%s"):format(RESOURCE, name) end
local REPLY_EVENT = ("__te_cbr:%s"):format(RESOURCE)

--- The values without the nils at their end. An event with a hole in its arguments that also ends in nil can lose
--- everything from the hole on: FiveM unpacks the list with a length that is only reliable when the last value is set.
local function trimmed(...)
    local n = select("#", ...)
    while n > 0 and (select(n, ...)) == nil do n = n - 1 end
    return table.unpack({ ... }, 1, n)
end

local function sendReply(target, id, ...)
    if IS_SERVER then TriggerClientEvent(REPLY_EVENT, target, id, ...) else TriggerServerEvent(REPLY_EVENT, id, ...) end
end
local function reply(target, id, ...) sendReply(target, id, trimmed(...)) end

RegisterNetEvent(REPLY_EVENT, function(id, ...)
    local entry = pending[id]
    if not entry then return end
    if IS_SERVER and entry.target ~= source then return end
    pending[id] = nil
    entry.promise:resolve(table.pack(...))
end)

function TE.callback.register(name, fn)
    RegisterNetEvent(requestEvent(name), function(id, ...)
        local src = source
        local result
        if IS_SERVER then
            result = table.pack(pcall(fn, src, ...))
        else
            result = table.pack(pcall(fn, ...))
        end
        if not result[1] then
            print(("^1[%s] callback %s failed: %s^0"):format(RESOURCE, name, tostring(result[2])))
            reply(src, id)
            return
        end
        reply(src, id, table.unpack(result, 2, result.n))
    end)
end

function TE.callback.registerCb(name, fn)
    TE.callback.register(name, function(src, ...)
        local p = promise.new()
        fn(src, function(...) p:resolve(table.pack(...)) end, ...)
        local result = Citizen.Await(p)
        return table.unpack(result, 1, result.n)
    end)
end

local function request(name, target, id, ...)
    if IS_SERVER then TriggerClientEvent(requestEvent(name), target, id, ...) else TriggerServerEvent(requestEvent(name), id, ...) end
end

local function await(name, target, ...)
    sequence = sequence + 1
    local id = sequence
    local p = promise.new()
    pending[id] = { promise = p, target = target }
    request(name, target, id, trimmed(...))
    SetTimeout(TIMEOUT_MS, function()
        if pending[id] then
            pending[id] = nil
            p:resolve(table.pack())
        end
    end)
    local result = Citizen.Await(p)
    return table.unpack(result, 1, result.n)
end

if IS_SERVER then
    function TE.callback.await(name, src, ...) return await(name, tonumber(src), ...) end
else
    function TE.callback.await(name, ...) return await(name, nil, ...) end
    function TE.callback.trigger(name, cb, ...)
        local args = table.pack(...)
        CreateThread(function() cb(await(name, nil, table.unpack(args, 1, args.n))) end)
    end
end

-- ---- texts ----

local texts, fallbackTexts = nil, nil
local language = "en"
local languageSet = false

--- The two-letter code of a language code: 'de-DE', 'en_US', ' DE ' → 'de', 'en'; anything else 'en'.
function TE.languageCode(code)
    if type(code) ~= "string" then return "en" end
    return code:lower():match("^%s*(%a%a)%f[%A]") or "en"
end

local function loadTexts(lang)
    local raw = LoadResourceFile(RESOURCE, ("locales/%s.json"):format(lang))
    return raw and json.decode(raw) or nil
end

--- Loads locales/<code>.json of the calling resource; returns the short code, so a resource can store it
--- (Config.Locale = TE.setLocale(Config.Locale)) and hand the same code to its UI.
function TE.setLocale(lang)
    language = TE.languageCode(lang)
    languageSet = true
    texts = loadTexts(language)
    fallbackTexts = language ~= "en" and loadTexts("en") or texts
    return language
end

function TE.locale(key, ...)
    if not fallbackTexts then TE.setLocale(language) end
    local text = (texts and texts[key]) or (fallbackTexts and fallbackTexts[key]) or key
    if select("#", ...) > 0 then
        local ok, formatted = pcall(string.format, text, ...)
        if ok then return formatted end
    end
    return text
end

--- The language set with TE.setLocale ("en" until then).
function TE.getLocale() return language end

-- ---- commands ----
-- Every command of a te_ resource goes through TE.command: it answers to its English name (always, for
-- documentation, support and key bindings) and to the name of the configured language. The language name is
-- the text of `command.<name>` in locales/<lang>.json, or def.localized for resources with their own texts.
-- A restricted command checks the ACE `command.<English name>` for every spelling, so one ACE line covers all.
-- The operator renames commands in the resource's config, table Commands (configs with lower-case keys:
-- commands), keyed by the English name:
--   Commands = { furnish = 'moebel' }                       this name instead of the language name
--   Commands = { furnish = { de = 'moebel', en = 'decorate' } }   per language (a missing language keeps its name)
--   Commands = { furnish = false }                          the command is off ('' as well)
--   Commands = { _english = false }                         the English name only where nothing else is left
-- A value equal to the English name changes nothing. ACE and key bindings stay on the English name.

local commandNames = {}       -- English name → name in the language (false when there is none)
local commandConfig = nil     -- set by TE.setCommands; nil = Config.Commands / Config.commands

--- A usable command word: trimmed, without a leading slash and without spaces; nil otherwise.
local function cleanName(name)
    if type(name) ~= "string" then return nil end
    name = name:gsub("^%s+", ""):gsub("%s+$", ""):gsub("^/", "")
    if name == "" or name:find("%s") then return nil end
    return name
end

--- Sets the table of command names of the operator (see above). Without a call the table Commands of the global
--- Config counts (Config.commands for configs with lower-case keys). Call it before the first TE.command.
function TE.setCommands(tbl)
    commandConfig = type(tbl) == "table" and tbl or {}
end

local function operatorTable()
    if commandConfig then return commandConfig end
    local config = rawget(_G, "Config")
    if type(config) ~= "table" then return {} end
    local tbl = config.Commands
    if type(tbl) ~= "table" then tbl = config.commands end
    return type(tbl) == "table" and tbl or {}
end

local function commandLanguage(def)
    if type(def.lang) == "string" then return TE.languageCode(def.lang) end
    if languageSet then return language end
    local config = rawget(_G, "Config")
    if type(config) == "table" then
        local lang = config.Locale or config.locale
        if type(lang) == "string" then return TE.languageCode(lang) end
    end
    return language
end

--- The operator's name for a command: a name, false (off) or nil (none set). def.legacy is the value of an older
--- config key that named the command; it counts when the table has no entry.
local function operatorName(name, def)
    local value = operatorTable()[name]
    if value == nil then value = def.legacy end
    if type(value) == "table" then value = value[commandLanguage(def)] end
    if value == false or value == "" then return false end
    value = cleanName(value)
    if not value or value:lower() == name:lower() then return nil end
    return value
end

local function languageName(name, def)
    local localized = def.localized
    local key = def.key or ("command." .. name)
    if localized == nil then
        if not fallbackTexts then TE.setLocale(language) end
        localized = texts and texts[key]
    end
    if localized == key then return nil end
    localized = cleanName(localized)
    if not localized or localized:lower() == name:lower() then return nil end
    return localized
end

local MAX_COMMAND_PARAMS = 10

--- The text of a key through def.text (resources with their own texts) or locales/<lang>.json; nil when there is none.
--- A missing text comes back as its key, from some lookups without the leading part of it.
local function commandText(def, key)
    local value = (type(def.text) == "function" and def.text or TE.locale)(key)
    if type(value) ~= "string" or value == "" or key:sub(-#value) == value then return nil end
    return value
end

--- Description and parameters of a command for the chat: def.help / def.params, else the texts "<key>.help" and
--- "<key>.param1", "<key>.param2" … ("name: what is expected").
local function commandHelp(name, def)
    local key = def.key or ("command." .. name)
    local help, params = def.help or commandText(def, key .. ".help"), def.params
    if not params then
        params = {}
        -- bounded: a def.text that answers every key with some text must not hang the start of the server
        for i = 1, MAX_COMMAND_PARAMS do
            local text = commandText(def, ("%s.param%d"):format(key, i))
            if not text then break end
            local label, expected = text:match("^(.-):%s+(.+)$")
            params[#params + 1] = { name = label or text, help = expected or "" }
        end
    end
    return help, params
end

-- An ACE that builtin.everyone holds protects nothing. FXServer grants command.<name> to everyone for every command
-- registered without restriction, so a check of that ACE opens the action to every player.
local everyoneWarned = {}

local function aceAnswer(res) return res == true or res == 1 end

--- Server: whether player src has the ACE `ace` (the console, src 0, always has). Refused for every player while
--- builtin.everyone itself holds the ACE, with one console warning per ACE. Since 1.2.0.
function TE.aceAllowed(src, ace)
    if not IS_SERVER or type(ace) ~= "string" or ace == "" then return false end
    if src == 0 or src == "0" then return true end
    if tonumber(src) == nil then return false end
    if aceAnswer(IsPrincipalAceAllowed("builtin.everyone", ace)) then
        if not everyoneWarned[ace] then
            everyoneWarned[ace] = true
            print(("^1[%s] WARNING: every player holds the ACE %s, so it is refused for all players until that is"
                .. " fixed. Likely cause: a script registers the command %s without restriction, or the server.cfg"
                .. " grants it to builtin.everyone.^0"):format(RESOURCE, ace, ace:match("^command%.(.+)$") or ace))
        end
        return false
    end
    return aceAnswer(IsPlayerAceAllowed(tostring(src), ace))
end

--- Server: the names of the registered commands player src may run, for chat suggestions. A spelling of a restricted
--- TE.command counts with the ACE of its English name: FXServer grants the spelling itself to everyone. Since 1.2.0.
function TE.allowedCommands(src)
    if not IS_SERVER then return {} end
    local ok, guarded = pcall(function() return bridge:getRestrictedCommands() end)
    guarded = ok and type(guarded) == "table" and guarded or {}
    local list = {}
    for _, command in ipairs(GetRegisteredCommands() or {}) do
        local name = type(command) == "table" and command.name
        if type(name) == "string" then
            local ace = guarded[name:lower()]
            local allowed
            if ace then allowed = TE.aceAllowed(src, ace)
            else allowed = src == 0 or aceAnswer(IsPlayerAceAllowed(tostring(src), "command." .. name)) end
            if allowed then list[#list + 1] = name end
        end
    end
    return list
end

--- One entry of getMultijobs as name, grade; nil for an entry without a name. Multijob scripts differ in the keys
--- (te_bridge's own providers say job and grade, older scripts name/jobname and rank), so readers go through here.
function TE.multijobEntry(entry)
    if type(entry) ~= "table" then return nil end
    local name = entry.job or entry.name or entry.jobname
    if type(name) ~= "string" or name == "" then return nil end
    return name, tonumber(entry.grade or entry.rank) or 0
end

--- Server: the jobs a character holds as { [name] = grade }: the framework job (`job` = { name, grade }) and the
--- further jobs of a multijob script for the character key `identifier`. A job listed twice counts with its higher
--- grade.
function TE.heldJobs(job, identifier)
    local out = {}
    if type(job) == "table" and type(job.name) == "string" then out[job.name] = tonumber(job.grade) or 0 end
    if not IS_SERVER or identifier == nil then return out end
    local ok, list = pcall(function() return bridge:getMultijobs(identifier) end)
    if not ok or type(list) ~= "table" then return out end
    for _, entry in ipairs(list) do
        local name, grade = TE.multijobEntry(entry)
        if name and (out[name] == nil or grade > out[name]) then out[name] = grade end
    end
    return out
end

--- Registers a command under its English name and the name of the language (or the operator's name).
--- def (optional): key (locale key of the language name, default "command.<name>"), localized (the language name
--- itself, for resources with their own texts), lang (language for per-language operator names, default the one of
--- TE.setLocale, else Config.Locale / Config.locale), legacy (value of an older config key naming the command),
--- restricted (server: console and ACE command.<name> only, for every spelling; the English name is registered
--- restricted, the other spellings are checked here, see TE.aceAllowed),
--- help + params ({ { name, help } }: chat suggestion for every spelling, for a restricted command only to players with
--- its ACE; default: the texts command.<name>.help and command.<name>.param1, .param2 … as "name: what is expected"),
--- text (function(key) → text, for resources with their own texts),
--- aliases (further names), keymap ({ description, key, mapper = "keyboard" }: client, bound to the English name,
--- so a player's binding survives a change of language).
--- handler(source, args, raw, rest): like RegisterCommand; rest = the text after the command word.
--- Returns the registered names, the English one first (without it when the operator switched English off;
--- empty when the command is off).
function TE.command(name, def, handler)
    if type(def) == "function" then def, handler = nil, def end
    def = def or {}
    name = cleanName(name)
    if not name or type(handler) ~= "function" then
        print(("^1[%s] TE.command: invalid command %s^0"):format(RESOURCE, tostring(name)))
        return {}
    end
    local restricted = IS_SERVER and def.restricted ~= nil and def.restricted ~= false
    local function run(src, args, raw)
        if restricted and not TE.aceAllowed(src, "command." .. name) then
            pcall(function() bridge:refuseCommand(src) end)
            return
        end
        local rest = tostring(raw or ""):match("^%s*/?%S*%s*(.-)%s*$") or ""
        return handler(src, args, raw, rest)
    end

    local own = operatorName(name, def)
    if own == false then
        commandNames[name] = false
        return {}
    end
    local localized = own or languageName(name, def)
    local english = operatorTable()._english ~= false or not localized or (def.keymap and not IS_SERVER)

    local names, seen = {}, {}
    -- Unrestricted, FXServer grants command.<spelling> to everyone. The English name of a restricted command is
    -- registered restricted so command.<name> stays closed; the other spellings stay unrestricted, otherwise each would
    -- need its own ACE, and run checks command.<name> for them.
    local function add(n)
        n = cleanName(n)
        if not n or seen[n:lower()] then return end
        seen[n:lower()] = true
        names[#names + 1] = n
        RegisterCommand(n, run, restricted and n:lower() == name:lower())
    end
    if english then add(name) end
    add(localized)
    for _, alias in ipairs(def.aliases or {}) do add(alias) end
    commandNames[name] = localized or false

    if def.keymap and not IS_SERVER then
        RegisterKeyMapping(name, def.keymap.description or name, def.keymap.mapper or "keyboard", def.keymap.key or "")
    end
    -- te_bridge hands it to the chat of every player who may run the command
    local help, params = commandHelp(name, def)
    if help and #names > 0 then
        pcall(function() bridge:reportCommandHelp(name, names, help, params, restricted and "command." .. name or nil) end)
    end
    -- a chat that lists commands needs to know which spellings stand for a restricted one
    if restricted and #names > 0 then pcall(function() bridge:reportRestrictedCommand(names, "command." .. name) end) end
    return names
end

--- The name a player types in the configured language (the English name when the language has none). Works for
--- commands registered on the other side as well (same config and locales there).
function TE.commandName(name)
    local typed = commandNames[name]
    if typed == nil then
        local own = operatorName(name, {})
        typed = own == nil and languageName(name, {}) or own
    end
    return typed or name
end

--- A command only for a key binding (never typed, so never translated: a new name would drop the player's binding).
--- def: description, key, mapper ("keyboard"), press (fn), release (fn: registers "+name" and "-name").
function TE.keybind(name, def)
    name = cleanName(name)
    if not name or IS_SERVER then return end
    if def.release then
        name = name:gsub("^[+-]", "")
        RegisterCommand("+" .. name, def.press or function() end, false)
        RegisterCommand("-" .. name, def.release, false)
        pcall(function() bridge:reportKeyCommand("-" .. name) end)
        name = "+" .. name
    else
        RegisterCommand(name, def.press, false)
    end
    pcall(function() bridge:reportKeyCommand(name) end)
    RegisterKeyMapping(name, def.description or name, def.mapper or "keyboard", def.key or "")
end

--- Client: { [name in lower case] = true } of the commands that exist only for a key binding (TE.keybind of any
--- resource); a chat leaves them out of its suggestions.
function TE.keyCommands()
    if IS_SERVER then return {} end
    local ok, list = pcall(function() return bridge:getKeyCommands() end)
    return ok and type(list) == "table" and list or {}
end

--- Client: { { name = "/cmd", help, params = { { name, help } } } }, the command suggestions scripts sent since the
--- player joined (chat:addSuggestion(s), without the removed ones). A chat reads them at its start: most scripts send
--- theirs only once. Since 1.2.0.
function TE.chatSuggestions()
    if IS_SERVER then return {} end
    local ok, list = pcall(function() return bridge:getChatSuggestions() end)
    return ok and type(list) == "table" and list or {}
end

-- ---- versions ----

--- "1.2.3", "v1.2.3", "1.2.3-rc.1", "1.2.3+build" → { 1, 2, 3, pre = "rc.1" }; nil when it is no MAJOR.MINOR.PATCH.
function TE.parseVersion(text)
    if type(text) ~= "string" then return nil end
    local major, minor, patch, rest = text:match("^%s*v?(%d+)%.(%d+)%.(%d+)(.-)%s*$")
    if not major then return nil end
    local pre, build = rest:match("^%-([%w%.%-]+)(.*)$")
    if not pre then build = rest end
    if build ~= "" and not build:match("^%+[%w%.%-]+$") then return nil end
    if pre and (pre:find("..", 1, true) or pre:sub(1, 1) == "." or pre:sub(-1) == ".") then return nil end
    return { tonumber(major), tonumber(minor), tonumber(patch), pre = pre }
end

-- One identifier of a pre-release: numbers below text, numbers by value, text by ASCII (SemVer 2.0 §11).
local function compareIdentifier(a, b)
    local na, nb = a:match("^%d+$") and tonumber(a), b:match("^%d+$") and tonumber(b)
    if na and nb then return na == nb and 0 or (na < nb and -1 or 1) end
    if na then return -1 end
    if nb then return 1 end
    return a == b and 0 or (a < b and -1 or 1)
end

-- No pre-release ranks above one; otherwise identifier by identifier, the shorter list below the longer.
local function comparePre(a, b)
    if a == b then return 0 end
    if not a then return 1 end
    if not b then return -1 end
    local ia, ib = {}, {}
    for part in a:gmatch("[^%.]+") do ia[#ia + 1] = part end
    for part in b:gmatch("[^%.]+") do ib[#ib + 1] = part end
    for i = 1, math.min(#ia, #ib) do
        local c = compareIdentifier(ia[i], ib[i])
        if c ~= 0 then return c end
    end
    return #ia == #ib and 0 or (#ia < #ib and -1 or 1)
end

--- -1, 0 or 1 after Semantic Versioning 2.0, as the panel orders versions: a pre-release is older than the release of
--- its number (1.2.0-SNAPSHOT < 1.2.0-rc.1 < 1.2.0 < 1.2.1-SNAPSHOT), build metadata (+…) does not count; nil when one
--- is unreadable.
function TE.compareVersions(a, b)
    local va, vb = TE.parseVersion(a), TE.parseVersion(b)
    if not va or not vb then return nil end
    for i = 1, 3 do
        if va[i] ~= vb[i] then return va[i] < vb[i] and -1 or 1 end
    end
    return comparePre(va.pre, vb.pre)
end

--- A development state, no release: the working tree between two releases says the next version with -SNAPSHOT
--- (1.2.0-SNAPSHOT), a release says what was tagged; an unreadable version is one as well. 0.x releases are releases
--- (docs/bridge-api.md#versions).
function TE.isDevelopmentVersion(text)
    local v = TE.parseVersion(text)
    if not v then return true end
    for part in (v.pre or ""):gmatch("[^%.]+") do
        if part:upper() == "SNAPSHOT" then return true end
    end
    return false
end

--- Does te_bridge `version` meet a manifest entry te_bridge_min `min`? true/false, nil when one is unreadable. A
--- pre-release of te_bridge (1.2.0-SNAPSHOT, 1.2.0-rc.1) counts as its release number here: it already carries the
--- exports of that version, and the resources of the same state name it as their minimum.
function TE.bridgeMeets(version, min)
    local vb, vm = TE.parseVersion(version), TE.parseVersion(min)
    if not vb or not vm then return nil end
    local cmp = TE.compareVersions(("%d.%d.%d"):format(vb[1], vb[2], vb[3]), min)
    return cmp >= 0
end

--- The version of the running te_bridge ("1.1.0"), nil while it does not run.
function TE.bridgeVersion()
    local ok, version = pcall(function() return rawBridge:version() end)
    if ok and type(version) == "string" then return version end
    version = GetResourceMetadata("te_bridge", "version", 0)
    return type(version) == "string" and version ~= "" and version or nil
end

--- True when the running te_bridge is at least `min` ("1.1.0", TE.bridgeMeets: 1.1.0-SNAPSHOT is); a te_bridge without
--- a readable version (own build) always is, an unreadable `min` never.
function TE.bridgeAtLeast(min)
    local version = TE.bridgeVersion()
    if not version then return false end
    if not TE.parseVersion(version) then return TE.parseVersion(min) ~= nil end
    return TE.bridgeMeets(version, min) == true
end

-- The manifest entry te_bridge_min of this resource against the running te_bridge. te_bridge checks every start itself
-- (one error line); this line is for a te_bridge that cannot: it runs an older state than the folder this file came
-- from (folder replaced, te_bridge not restarted), so it has no export version().
if IS_SERVER and RESOURCE ~= "te_bridge" then
    pcall(function()
        local min = GetResourceMetadata(RESOURCE, "te_bridge_min", 0)
        if type(min) ~= "string" or min == "" then return end
        if pcall(function() return rawBridge:version() end) then return end
        local running = GetResourceMetadata("te_bridge", "version", 0)
        if TE.bridgeMeets(running, min) ~= false then return end   -- nil: not running or unreadable, no verdict
        print(("^1[%s] needs te_bridge >= %s, this is %s — update te_bridge^0"):format(RESOURCE, min, tostring(running)))
    end)
end

-- ---- UI theme ----
-- te_bridge publishes the theme of the in-game UI as the replicated GlobalState.teUiTheme (server/panel/uitheme.lua:
-- panel > its Config.ui > defaults, already checked). This file runs in other resources and cannot
-- see te_bridge's Config, so it keeps its own copy of the defaults for the time the state is not set yet.
local UI_THEME_KEY = "teUiTheme"
local UI_THEME_DEFAULTS = {
    accent = "#9fb0c6", font = "fira", corners = "sharp", motion = "normal", glow = "off", surface = "opaque",
    logo = "", scale = 1, currency = "USD", numberLocale = "",
}

local function themeCopy(value)
    local copy = {}
    for k, v in pairs(UI_THEME_DEFAULTS) do copy[k] = v end
    if type(value) == "table" then
        for k, v in pairs(value) do copy[k] = v end
    end
    return copy
end

-- The change handler runs before GlobalState holds the new value: while the listeners run, this is the theme that counts.
local incomingTheme = nil

--- The theme of the in-game UI ({ accent, font, corners, motion, glow, surface, logo, scale, currency, numberLocale },
--- logo already a loadable address or ""); a copy, the defaults while te_bridge has not published one. Since 1.2.0.
function TE.uiTheme()
    return themeCopy(incomingTheme or GlobalState[UI_THEME_KEY])
end

local CURRENCY_SIGNS = { USD = "$", EUR = "€", GBP = "£" }

--- A whole amount for a message, like TEUI.fmt.money in the windows: currency and number locale of the theme, else the
--- language (default: the one of TE.setLocale). "$6,200", German "6.200 $". Since 1.2.0.
function TE.money(amount, languageCode)
    local theme = TE.uiTheme()
    local german = TE.languageCode(theme.numberLocale ~= "" and theme.numberLocale or languageCode or TE.getLocale()) == "de"
    local value = math.floor(tonumber(amount) or 0)
    local digits = ("%d"):format(math.abs(value)):reverse():gsub("(%d%d%d)", german and "%1." or "%1,"):reverse()
    digits = digits:gsub("^[.,]", "")
    local minus = value < 0 and "-" or ""
    local sign = CURRENCY_SIGNS[theme.currency]
    if german then return minus .. digits .. " " .. (sign or theme.currency) end
    return minus .. (sign or theme.currency .. " ") .. digits
end

--- Days since 1970-01-01 of a date and back (proleptic Gregorian calendar).
local function daysOf(y, m, d)
    if m <= 2 then y = y - 1 end
    local era = y // 400
    local yoe = y - era * 400
    local doy = (153 * (m + (m > 2 and -3 or 9)) + 2) // 5 + d - 1
    return era * 146097 + yoe * 365 + yoe // 4 - yoe // 100 + doy - 719468
end

local function dateOf(days)
    local z = days + 719468
    local era = z // 146097
    local doe = z - era * 146097
    local yoe = (doe - doe // 1460 + doe // 36524 - doe // 146096) // 365
    local doy = doe - (365 * yoe + yoe // 4 - yoe // 100)
    local mp = (5 * doy + 2) // 153
    local m = mp + (mp < 10 and 3 or -9)
    return yoe + era * 400 + (m <= 2 and 1 or 0), m, doy - (153 * mp + 2) // 5 + 1
end

--- Year, month, day, hour, minute on the clock of this side. The game has no os.date on the client, but it knows the
--- local and the UTC time of the player's computer.
local function clockParts(epoch)
    if IS_SERVER then
        local t = os.date("*t", epoch)
        return t.year, t.month, t.day, t.hour, t.min
    end
    local ly, lm, ld, lh, lmin = GetLocalTime()
    local uy, um, ud, uh, umin = GetUtcTime()
    local minutes = (daysOf(ly, lm, ld) - daysOf(uy, um, ud)) * 1440 + (lh - uh) * 60 + lmin - umin
    -- every time zone lies on a quarter of an hour; the two clocks may have been read around a full minute
    local there = epoch + math.floor(minutes / 15 + 0.5) * 900
    local y, m, d = dateOf(there // 86400)
    return y, m, d, there % 86400 // 3600, there % 3600 // 60
end

--- A moment (Unix seconds) as text for a message, 24 hours in the time zone of this side: "2026-12-23 14:51", German
--- "23.12.2026 14:51"; language as in TE.money. withTime = false leaves the time out, "only" the date. What a player
--- should read in his own time zone goes to the client or a window as seconds. Since 1.2.0.
function TE.date(epoch, withTime, languageCode)
    local y, m, d, h, min = clockParts(math.floor(tonumber(epoch) or 0))
    if withTime == "only" then return ("%02d:%02d"):format(h, min) end
    local theme = TE.uiTheme()
    local german = TE.languageCode(theme.numberLocale ~= "" and theme.numberLocale or languageCode or TE.getLocale()) == "de"
    local day = german and ("%02d.%02d.%04d"):format(d, m, y) or ("%04d-%02d-%02d"):format(y, m, d)
    return withTime == false and day or ("%s %02d:%02d"):format(day, h, min)
end

local themeListeners = nil

--- fn(theme) on every change of the theme (a copy each time, defaults when it is cleared). Listens to the state
--- bag, no polling; one handler per resource however many listeners. Since 1.2.0.
function TE.onUiTheme(fn)
    if not themeListeners then
        themeListeners = {}
        AddStateBagChangeHandler(UI_THEME_KEY, "global", function(_, _, value)
            local theme = themeCopy(value)
            incomingTheme = theme
            for _, listener in ipairs(themeListeners) do
                local ok, err = pcall(listener, themeCopy(theme))
                if not ok then print(("^1[%s] TE.onUiTheme: %s^0"):format(RESOURCE, tostring(err))) end
            end
            if incomingTheme == theme then incomingTheme = nil end
        end)
    end
    themeListeners[#themeListeners + 1] = fn
end

-- ---- calls into te_bridge across its restart (since 1.2.0) ----
-- `restart te_bridge`, or a client that starts this resource before te_bridge, leaves a window in which a call to
-- exports.te_bridge fails ("No such export") or is lost. This file wraps the global `exports` of the resource once:
-- exports.te_bridge (and TE.bridge) is a proxy that handles that window by the class of the export in BRIDGE_CALLS.
--   queue     no result needed (log lines, team actions, messages, reports to the panel): kept in order and sent once
--             te_bridge runs again, at most QUEUE_MAX calls, each for its maxAge; `durable` ones (server) also go into
--             the KVP of this resource, which survives its own stop (FXServer stops it together with te_bridge)
--   skip      a snapshot or a transient UI step: a late call is worth nothing, dropped while te_bridge is down
--   register  state te_bridge keeps in memory for this resource (target points, HUD modules, stashes, item hooks):
--             remembered while this resource runs and repeated after every start of te_bridge
--   forget    the matching removal: drops what `register` remembered, calls te_bridge only while it runs
--   write     changes money, items, jobs, vehicles or other data: waits up to WRITE_WAIT_MS, then gives up without
--             calling (false, a callback gets its failure values) and tells the player it is briefly unavailable;
--             never kept for later, so nothing is booked late or half
--   read      waits up to READ_WAIT_MS, then nil (a callback gets its failure values)
-- While te_bridge runs every call goes straight through, errors included. Waiting needs a thread or an event handler;
-- in the main chunk of a script (loadConfig at the top of a file) a call fails at once while te_bridge is down.
-- Every export of te_bridge has a class here (src/test/js/bridge-calls.test.js); an unknown name counts as read.

TE.BRIDGE_CALLS = {}
TE.bridge = bridge
function TE.bridgeReady() return true end

if RESOURCE ~= "te_bridge" then
    local BRIDGE = "te_bridge"
    local WRITE_WAIT_MS, READ_WAIT_MS = 5000, 3000
    local QUEUE_MAX, DURABLE_MAX = 200, 500
    local DURABLE_MAX_AGE_S = 24 * 3600
    local FLUSH_DELAY_MS = 1000
    local NOTICE_GAP_MS = 5000
    local KVP_PREFIX = "__te_bridge_queue:"
    local NOTICE_EVENT = ("__te_unavailable:%s"):format(RESOURCE)
    local NOTICE = {
        en = "This is briefly unavailable, please try again in a moment.",
        de = "Das ist gerade kurz nicht verfügbar, bitte versuche es gleich noch einmal.",
    }
    local FAILED = "te_bridge unavailable"

    local function key(prefix, i)
        return function(args)
            local v = args[i]
            if type(v) == "table" then v = v.name end
            if v == nil or v == "" then return nil end
            return prefix .. tostring(v)
        end
    end
    local function isTeam(args) return type(args[5]) == "table" and args[5].team ~= nil and args[5].team ~= false end
    -- an admin tool is keyed by its id, so registering the same tool again replaces the remembered call
    local function adminKey(args)
        local tool = args[1]
        if type(tool) ~= "table" or type(tool.id) ~= "string" or tool.id == "" then return nil end
        return "admin:" .. tool.id
    end

    -- The class of every export of te_bridge. player = index of the player's server id (server: notice, and a
    -- queued call is dropped when the player left); cb = index of a callback and the values it gets when the call
    -- gives up; maxAge = seconds a queued call stays (default 300); durable = kept in the KVP (true or fn(args)).
    local CALLS = {
        queue = {
            log = { durable = isTeam }, logAction = { durable = true },
            notify = { player = 1, maxAge = 30 }, announce = { maxAge = 30 }, dispatch = { maxAge = 60 },
            notifyPlayerJoin = { durable = true }, notifyPlayerDrop = { durable = true },
            notifyCharLogin = { durable = true }, notifyCharLogout = { durable = true },
            notifyStaffDuty = { durable = true }, syncStaffDuty = {},
            sendTxAdminBan = { durable = true }, sendAntiCheatBan = { durable = true },
            sendAntiCheatMedia = { durable = true }, syncWhitelistToBackend = { durable = true },
            whitelistChanged = {}, reportTransaction = {}, reportScreenshot = { maxAge = 60 },
            immigrationStarted = { player = 1 }, immigrationCompleted = { player = 1 },
            immigrationOfficerDuty = { player = 1 },
            reportConfig = {}, publishFileConfig = {},
        },
        skip = {
            sendPlayerList = {}, sendPlayerPositions = {}, hideTextUI = {}, cancelProgress = {}, stopMinigame = {},
            closeInventory = {}, closeStashForPlayer = {}, setRadioTalking = {}, refuseCommand = {},
            refreshCommandHelp = {},
        },
        register = {
            addTargetPoint = { key = key("point:", 1) }, addTargetEntity = { key = key("entity:", 1), entity = 1 },
            addTargetModels = { key = key("models:", 1) }, addTargetVehicles = { key = key("vehicles:", 1) },
            claimPrompt = { key = key("prompt:", 1) },
            registerHudModule = { key = key("hud:", 1) },
            -- the last values of a HUD module, repeated right after the module
            setHudModule = { attach = key("hud:", 1), merge = 2 },
            setHudHidden = { key = function() return "hudHidden" end },
            registerStash = { key = key("stash:", 1) },
            registerUsableItem = { key = key("usable:", 1) },
            registerInventoryHook = { key = false },
            registerAdminTool = { key = adminKey },
            reportRestrictedCommand = { key = key("command:", 2) },
            reportKeyCommand = { key = key("keycmd:", 1) },
            reportCommandHelp = { key = key("commandHelp:", 1) },
        },
        forget = {
            releasePrompt = { key = key("prompt:", 1) },
            removeTargetPoint = { key = key("point:", 1) }, removeTargetPoints = { prefix = key("point:", 1) },
            removeTargetEntity = { key = key("entity:", 1) }, removeTargetModels = { key = key("models:", 1) },
            removeTargetVehicles = { key = key("vehicles:", 1) }, removeHudModule = { key = key("hud:", 1) },
            removeAdminTool = { key = key("admin:", 1) },
        },
        write = {
            addMoney = { player = 1 }, removeMoney = { player = 1 }, setMoney = { player = 1 }, removeOfflineMoney = {},
            setJob = { player = 1 }, setDuty = { player = 1 },
            addItem = { player = 1 }, removeItem = { player = 1 }, clearInventory = { player = 1 },
            openStashForPlayer = { player = 1 }, payInvoice = { player = 1 },
            bankTransfer = { player = 1 }, setBankPin = { player = 1 },
            addOwnedVehicle = { player = 1, cb = 3, fail = { false, FAILED } },
            storeVehicle = { cb = 2, fail = { false } }, deleteOwnedVehicle = { cb = 3, fail = { false } },
            externalRequest = { cb = 3, fail = { 0, nil, FAILED } },
            persistentAction = { cb = 3, fail = { 0, {} } }, reportCreate = { cb = 2, fail = { nil } },
            uploadScreenshot = { cb = 4, fail = { nil } },
            clearStash = { forget = key("stash:", 1) },
            openAdminTool = { player = 1 }, openAdminHub = { player = 1 },
            saveJob = {}, deleteJob = {}, publishConfig = {}, addStashItem = {}, removeStashItem = {}, setStashSlots = {},
            createTemporaryStash = {}, setItemMetadata = {}, unloadInventory = {}, removeWorldVehicle = {},
            addSocietyMoney = {}, removeSocietyMoney = {}, createInvoice = {},
            addMultijob = {}, removeMultijob = {}, setMultijobGrade = {},
            revivePlayer = {}, banPlayer = {}, logoutPlayer = {}, secureVehicle = {}, removeKeys = {},
            anticheatGrace = {}, registerWeapon = {}, releaseVehicle = {}, deleteVehicle = {},
            addVehicleItem = {}, removeVehicleItem = {}, dropItems = {},
            grantLicense = {}, revokeLicense = {},
            setVoiceMuted = {}, setRadioFrequency = {}, setRadioRangeSecured = {}, setRadioRangePermitted = {},
            setPhoneCall = {}, setPhoneSpeaker = {}, setPhoneMuted = {},
            -- client
            giveKeys = {}, setFuel = {}, repairVehicle = {}, setVehicleProperties = {}, setNeed = {}, fillNeeds = {},
            openStash = {}, openClothing = {}, openOutfitMenu = {}, setInventoryBusy = {}, setInvincible = {},
            showTextUI = {}, progress = {}, showMenu = {}, inputDialog = {}, confirmDialog = {}, skillCheck = {},
            playMinigame = {}, setActiveRadioChannel = {}, setVoiceListenTarget = {}, setRadioEnabled = {},
            setRadioChannelFrequency = {}, selectRadioChannel = {}, setRadioChannelMuted = {},
            setRadioChannelVolume = {},
        },
        read = {
            getFramework = {}, getCharacter = {}, getCharacterId = {}, getCharacterName = {}, getPlaytime = {},
            getCharacterNames = {},
            getSourceByCharacterId = {}, getCharacterSources = {}, getJob = {}, jobExists = {}, getJobs = {},
            getJobMembers = {}, getJobEmployees = {}, getMoney = {},
            isPlateTaken = { cb = 2, fail = { nil, "failed" } }, getOwnedVehicles = { cb = 2, fail = { {} } },
            getGarageNames = { cb = 1, fail = { { names = {} } } },
            getVehicleSchema = {}, getVehicleOwnerValues = {},
            getInventorySystem = {}, getItemCount = {}, canCarryItem = {}, getItemLabel = {}, getItems = {},
            getInventory = {}, getInventoryFeatures = {}, getInventoryItems = {}, getItemDefinition = {},
            getVehicleItemCount = {}, getSocietyMoney = {}, getInvoices = {},
            getBankingFeatures = {}, getBankAccounts = {}, getBankAccountNumber = {}, findBankAccount = {}, getVoiceFeatures = {},
            getConfig = {}, getPrice = {}, getItemPrice = {}, getGang = {}, seedPrices = {},
            getBankTransactions = {}, checkBankPin = {}, getMultijobs = {}, getMultijobLimit = {},
            getDownState = {}, medicalHoldsVoice = {}, hasLicense = {}, getLicenses = {}, getLicenseHolders = {},
            isOnDuty = {}, getOnDutySources = {}, isImmigrationDone = {}, isVoiceMuted = {},
            getRadioPermittedRanges = {}, getWeather = {}, listGarages = {}, pickGarage = {}, hasKey = {}, getIntegration = {}, loadConfig = {},
            version = {}, getUpdates = {}, replayAt = {},
            getAdminTools = {}, canUseAdminTool = {}, getRestrictedCommands = {}, getKeyCommands = {},
            getChatSuggestions = {},
            checkPlayerConnect = { cb = 2, fail = { nil } }, fetchPlayersInfo = { cb = 2, fail = { {} } },
            fetchUserConfig = { cb = 2, fail = { nil } }, fetchGroupSync = { cb = 1, fail = { nil } },
            fetchResolvedGroup = { cb = 3, fail = { nil } }, fetchGroupAces = { cb = 1, fail = { nil } },
            fetchIcGroup = { cb = 2, fail = { nil } }, fetchCharConfig = { cb = 2, fail = { nil, 0 } },
            loadAdminRank = { cb = 2, fail = { nil, nil } }, cheaterStatsLookup = { cb = 2, fail = { nil } },
            fetchMaintenance = { cb = 1, fail = { nil } }, fetchMaintenanceKickList = { cb = 2, fail = { nil } },
            fetchGameTexts = { cb = 1, fail = { nil } }, fetchItemImageBase = { cb = 1, fail = { nil } },
            fetchPlateFormat = { cb = 1, fail = { nil } }, fetchReportConfig = { cb = 1, fail = { nil } },
            -- client
            isPlayerLoaded = {}, isPlayerDown = {}, getPlayerJob = {}, getPlayerCharacterId = {}, getVehicleProperties = {},
            getNeed = {}, isHudHidden = {}, isPlayerTalking = {}, getVoiceListenTarget = {}, getVoiceState = {},
            isRadioChannelMuted = {}, getRadioChannelVolume = {}, listTargets = {},
        },
    }
    for kind, list in pairs(CALLS) do
        for name, spec in pairs(list) do
            spec.kind = kind
            TE.BRIDGE_CALLS[name] = spec
        end
    end
    local UNKNOWN = { kind = "read" }

    local rawExports = exports
    local up = GetResourceState(BRIDGE) == "started"
    local function raw() return rawExports[BRIDGE] end

    --- True while te_bridge runs (as this side sees it: on a client te_bridge may start after this resource).
    function TE.bridgeReady() return up end

    local function now() return os.time() end
    local function playerPresent(src)
        src = tonumber(src)
        return src ~= nil and src > 0 and GetPlayerName(src) ~= nil
    end

    local function copy(value, depth)
        if type(value) ~= "table" or (depth or 0) > 8 then return value end
        local out = {}
        for k, v in pairs(value) do out[k] = copy(v, (depth or 0) + 1) end
        return out
    end

    -- ---- the player is told ----
    local noticeAt = {}
    local function noticeText()
        local lang = commandLanguage({})
        return NOTICE[lang] or NOTICE.en
    end
    local function feed(text)
        BeginTextCommandThefeedPost("STRING")
        AddTextComponentSubstringPlayerName(text)
        EndTextCommandThefeedPostTicker(false, false)
    end
    local function tellUnavailable(spec, args)
        local target = IS_SERVER and tonumber(spec.player and args[spec.player]) or 0
        if IS_SERVER and not playerPresent(target) then return end
        local at = GetGameTimer()
        if noticeAt[target] and at - noticeAt[target] < NOTICE_GAP_MS then return end
        noticeAt[target] = at
        if IS_SERVER then TriggerClientEvent(NOTICE_EVENT, target, noticeText()) else feed(noticeText()) end
    end
    if not IS_SERVER then
        RegisterNetEvent(NOTICE_EVENT, function(text)
            if type(text) == "string" then feed(text) end
        end)
    end

    -- ---- remembered registrations ----
    local registered, registeredSeq, entityAdds = {}, 0, 0

    local function pruneEntities()
        for id, entry in pairs(registered) do
            if entry.spec.entity and not DoesEntityExist(entry.args[entry.spec.entity]) then registered[id] = nil end
        end
    end

    local function remember(name, spec, args)
        if spec.attach then
            local entry = registered[spec.attach(args) or ""]
            if entry and type(args[spec.merge]) == "table" then
                entry.values = entry.values or {}
                for k, v in pairs(args[spec.merge]) do entry.values[k] = copy(v) end
            end
            return
        end
        local id
        if spec.key == false then id = "#" .. (registeredSeq + 1) else id = spec.key(args) end
        if not id then return end
        registeredSeq = registeredSeq + 1
        registered[id] = { id = id, seq = registeredSeq, name = name, spec = spec, args = copy(args) }
        if spec.entity then
            entityAdds = entityAdds + 1
            if entityAdds % 100 == 0 then pruneEntities() end
        end
    end

    local function forget(spec, args)
        if spec.prefix then
            local prefix = spec.prefix(args)
            if not prefix then return end
            for id in pairs(registered) do
                if id:sub(1, #prefix) == prefix then registered[id] = nil end
            end
            return
        end
        local id = (spec.key or spec.forget)(args)
        if id then registered[id] = nil end
    end

    -- ---- kept calls ----
    local queue = {}   -- { name, spec, args, at, kvp }
    local fullSaid = false

    local function durableEntry(spec, args)
        if not IS_SERVER then return false end
        local durable = spec.durable
        if type(durable) == "function" then durable = durable(args) end
        return durable == true
    end

    local kvpSeq = 0
    local function kvpKey()
        kvpSeq = kvpSeq + 1
        return ("%s%012d%06d"):format(KVP_PREFIX, now(), kvpSeq % 1000000)
    end

    local function packArgs(args)
        local packed = { n = args.n }
        for i = 1, args.n do packed[tostring(i)] = args[i] end
        return packed
    end
    local function unpackArgs(packed)
        local args = { n = tonumber(packed.n) or 0 }
        for i = 1, args.n do args[i] = packed[tostring(i)] end
        return args
    end

    local function dropOldest()
        local first = table.remove(queue, 1)
        if first and first.kvp then DeleteResourceKvp(first.kvp) end
        if not fullSaid then
            fullSaid = true
            print(("^3[%s] te_bridge is not running: more than %d calls kept, the oldest are dropped^0"):format(RESOURCE, QUEUE_MAX))
        end
    end

    local function keep(name, spec, args)
        if name == "log" and type(args[5]) == "table" and args[5].resource == nil then
            args[5].resource = RESOURCE   -- the replay runs in te_bridge, which would name itself
        end
        local entry = { name = name, spec = spec, args = args, at = now() }
        if durableEntry(spec, args) then
            local ok, encoded = pcall(json.encode, { name = name, at = entry.at, args = packArgs(args) })
            if ok and type(encoded) == "string" then
                entry.kvp = kvpKey()
                SetResourceKvp(entry.kvp, encoded)
            end
        end
        queue[#queue + 1] = entry
        local durableCount = 0
        for _, e in ipairs(queue) do if e.kvp then durableCount = durableCount + 1 end end
        while #queue > QUEUE_MAX + durableCount or durableCount > DURABLE_MAX do
            if queue[1].kvp then durableCount = durableCount - 1 end
            dropOldest()
        end
    end

    -- Durable calls of an earlier run of this resource (it went down together with te_bridge, or the server stopped).
    local function restoreDurable()
        if not IS_SERVER then return end
        local keys = {}
        local handle = StartFindKvp(KVP_PREFIX)
        if handle == -1 then return end
        repeat
            local k = FindKvp(handle)
            if k then keys[#keys + 1] = k end
        until not k
        EndFindKvp(handle)
        table.sort(keys)
        for _, k in ipairs(keys) do
            local ok, stored = pcall(json.decode, GetResourceKvpString(k) or "")
            local spec = ok and type(stored) == "table" and CALLS.queue[stored.name]
            if spec and type(stored.args) == "table" and now() - (tonumber(stored.at) or 0) <= DURABLE_MAX_AGE_S then
                queue[#queue + 1] = { name = stored.name, spec = spec, args = unpackArgs(stored.args),
                    at = tonumber(stored.at), kvp = k }
            else
                DeleteResourceKvp(k)
            end
        end
    end

    local function expired(entry)
        local maxAge = entry.kvp and DURABLE_MAX_AGE_S or entry.spec.maxAge or 300
        if now() - entry.at > maxAge then return true end
        return IS_SERVER and entry.spec.player ~= nil and not playerPresent(entry.args[entry.spec.player])
    end

    local function callRaw(name, args)
        local target = raw()
        return target[name](target, table.unpack(args, 1, args.n))
    end

    local function send(entry)
        if IS_SERVER and now() - entry.at >= 1 then
            local target = raw()
            return target:replayAt(entry.at * 1000, entry.name, table.unpack(entry.args, 1, entry.args.n))
        end
        return callRaw(entry.name, entry.args)
    end

    local flushing = false
    local function flush()
        if flushing then return end
        flushing = true
        local list = {}
        for _, entry in pairs(registered) do list[#list + 1] = entry end
        table.sort(list, function(a, b) return a.seq < b.seq end)
        for _, entry in ipairs(list) do
            if not up then break end
            local ok, result = pcall(callRaw, entry.name, entry.args)
            if ok and result == false then
                if registered[entry.id] == entry then registered[entry.id] = nil end
            elseif ok and entry.values then
                pcall(callRaw, "setHudModule", { n = 2, entry.args[1], entry.values })
            elseif not ok then
                print(("^1[%s] repeating %s after the start of te_bridge failed: %s^0"):format(RESOURCE, entry.name, tostring(result)))
            end
        end
        local sent = 0
        while up and queue[1] do
            local entry = table.remove(queue, 1)
            if not expired(entry) then
                local ok, err = pcall(send, entry)
                if not ok then print(("^1[%s] kept call %s failed: %s^0"):format(RESOURCE, entry.name, tostring(err))) end
                sent = sent + 1
            end
            if entry.kvp then DeleteResourceKvp(entry.kvp) end
        end
        if sent > 0 then print(("^2[%s] sent %d call(s) kept while te_bridge was not running^0"):format(RESOURCE, sent)) end
        fullSaid = false
        flushing = false
    end

    local function scheduleFlush(delay)
        Citizen.CreateThread(function()
            Wait(delay)
            if up then flush() end
        end)
    end

    local function waitUp(ms)
        if up or not coroutine.isyieldable() then return up end
        local deadline = GetGameTimer() + ms
        while not up and GetGameTimer() < deadline do Wait(100) end
        return up
    end

    local function giveUp(spec, args)
        local fail = spec.fail or {}
        local cb = spec.cb and args[spec.cb]
        if cb then
            local ok, err = pcall(cb, table.unpack(fail, 1, #fail > 0 and #fail or 1))
            if not ok then print(("^1[%s] callback after te_bridge was unavailable: %s^0"):format(RESOURCE, tostring(err))) end
        end
        if spec.kind == "write" then return false end
        return nil
    end

    local function call(name, ...)
        local spec = TE.BRIDGE_CALLS[name] or UNKNOWN
        local kind = spec.kind
        local args = table.pack(...)
        if kind == "register" then
            remember(name, spec, args)
        elseif kind == "forget" then
            forget(spec, args)
        elseif kind == "write" and spec.forget then
            forget({ key = spec.forget }, args)
        end
        if up then return callRaw(name, args) end
        if kind == "queue" then
            keep(name, spec, copy(args))
            return true
        elseif kind == "register" or kind == "forget" then
            return true
        elseif kind == "skip" then
            return nil
        end
        if waitUp(kind == "write" and WRITE_WAIT_MS or READ_WAIT_MS) then return callRaw(name, args) end
        if kind == "write" then tellUnavailable(spec, args) end
        return giveUp(spec, args)
    end

    local proxy = setmetatable({}, {
        __index = function(t, name)
            -- exports.te_bridge:name(...) passes the proxy as self, like the exports of FXServer
            local fn = function(_, ...) return call(name, ...) end
            rawset(t, name, fn)
            return fn
        end,
    })
    TE.bridge = proxy
    bridge = proxy

    exports = setmetatable({}, {
        __index = function(_, resource)
            if resource == BRIDGE then return proxy end
            return rawExports[resource]
        end,
        __newindex = function(_, k, v) rawExports[k] = v end,
        __call = function(_, ...) return rawExports(...) end,
    })

    local START_EVENT = IS_SERVER and "onResourceStart" or "onClientResourceStart"
    local STOP_EVENT = IS_SERVER and "onResourceStop" or "onClientResourceStop"
    AddEventHandler(START_EVENT, function(name)
        if name ~= BRIDGE then return end
        up = true
        scheduleFlush(FLUSH_DELAY_MS)
    end)
    AddEventHandler(STOP_EVENT, function(name)
        if name == BRIDGE then up = false end
    end)

    restoreDurable()
    if up and #queue > 0 then scheduleFlush(0) end
end

-- ---- server ----

if IS_SERVER then
    local function wrapJob(job)
        job = job or { name = "unemployed", label = "", grade = 0 }
        return { name = job.name, label = job.label, grade = tonumber(job.grade) or 0,
            grade_label = job.gradeLabel, grade_name = job.gradeName or job.gradeLabel, boss = job.boss == true }
    end

    --- The character of a player as an object with the usual fields and methods, nil when none is loaded.
    function TE.getPlayer(src)
        src = tonumber(src)
        if not src then return nil end
        local c = bridge:getCharacter(src)
        if not c then return nil end
        local p = { source = src, identifier = c.id, name = c.name }
        p.job = wrapJob(bridge:getJob(src))
        function p.getJob() p.job = wrapJob(bridge:getJob(src)) return p.job end
        function p.getName() return c.name end
        function p.getAccount(account)
            local money = bridge:getMoney(src) or {}
            local key = account == "money" and "cash" or account == "black_money" and "black" or account
            return { name = account, money = tonumber(money[key]) or 0 }
        end
        function p.getMoney() return p.getAccount("cash").money end
        function p.addAccountMoney(account, amount) return bridge:addMoney(src, account, amount) end
        function p.removeAccountMoney(account, amount) return bridge:removeMoney(src, account, amount) end
        function p.addMoney(amount) return bridge:addMoney(src, "cash", amount) end
        function p.removeMoney(amount) return bridge:removeMoney(src, "cash", amount) end
        function p.getInventoryItem(item) return { name = item, count = tonumber(bridge:getItemCount(src, item)) or 0 } end
        function p.addInventoryItem(item, count, metadata) return bridge:addItem(src, item, count, metadata) end
        function p.removeInventoryItem(item, count, metadata) return bridge:removeItem(src, item, count, metadata) end
        function p.canCarryItem(item, count) return bridge:canCarryItem(src, item, count) end
        function p.setJob(name, grade) return bridge:setJob(src, name, grade) end
        return p
    end

    function TE.getPlayerByIdentifier(id)
        local src = bridge:getSourceByCharacterId(id)
        return src and TE.getPlayer(src) or nil
    end

    --- Sources of all players with a loaded character.
    function TE.getPlayers() return bridge:getCharacterSources() or {} end

    function TE.notify(src, text, kind, title)
        bridge:notify(src, { text = text, kind = kind, title = title })
    end

    -- ---- config channel ----
    -- [name] = { fn, running, again }: a notice while the handler runs makes it run once more afterwards
    local configBlocks = nil

    local function applyConfig(name)
        local block = configBlocks[name]
        if block.running then block.again = true return end
        block.running = true
        repeat
            block.again = false
            local ok, data, revision, problem = pcall(function() return bridge:getConfig(RESOURCE, name) end)
            if not ok then
                print(("^3[%s] config %s: te_bridge has no config channel (older than 1.2.0?), the file counts^0"):format(RESOURCE, name))
            elseif not tonumber(revision) then
                print(("^3[%s] config %s not readable (%s), keeping the current values^0"):format(RESOURCE, name,
                    tostring(problem or "te_bridge did not answer")))
            else
                -- the export says false where the handler gets nil (ConfigChannel.exportGet)
                local called, accepted, reason = pcall(block.fn, data or nil, revision)
                if not called then accepted, reason = false, tostring(accepted) end
                pcall(function() bridge:reportConfig(RESOURCE, name, revision, accepted ~= false, reason) end)
            end
        until not block.again
        block.running = false
    end

    --- fn(data, revision) with the block `name` of this resource from the panel: once at the start, after every
    --- change and after te_bridge started again. data nil (revision 0) = no panel value, the files of the resource
    --- count. Return false, problem to refuse a revision; the resource keeps what it has and the panel shows the
    --- problem. Return true, problem when it was taken without the invalid parts; the panel then shows both. problem:
    --- a text or a list of texts (an empty list = none). Runs in a thread of its own. Since 1.2.0.
    function TE.onConfig(name, fn)
        if not configBlocks then
            configBlocks = {}
            AddEventHandler("te_bridge:configChanged", function(resource, block)
                if resource ~= RESOURCE or not configBlocks[block] then return end
                CreateThread(function() applyConfig(block) end)
            end)
            AddEventHandler("onResourceStart", function(resource)
                if resource ~= "te_bridge" then return end
                for block in pairs(configBlocks) do CreateThread(function() applyConfig(block) end) end
            end)
        end
        configBlocks[name] = { fn = fn }
        CreateThread(function() applyConfig(name) end)
    end

    --- Writes `data` as a new revision of the block `name` of this resource from the game server itself (e.g. an
    --- admin saving in game); the handler of TE.onConfig then runs with it. Call from a thread. → revision, or nil
    --- and the problem. Since 1.2.0.
    function TE.publishConfig(name, data, author)
        local ok, revision, problem = pcall(function() return bridge:publishConfig(RESOURCE, name, data, author) end)
        if not ok then return nil, "te_bridge has no config channel (older than 1.2.0?)" end
        return revision or nil, problem
    end

    --- Stores the block `name` as the files of this resource define it (the default without the panel, shown in
    --- the panel). Call at the start. → true, or false and the problem. Since 1.2.0.
    function TE.publishFileConfig(name, data)
        local ok, done, problem = pcall(function() return bridge:publishFileConfig(RESOURCE, name, data) end)
        if not ok then return false, "te_bridge has no config channel (older than 1.2.0?)" end
        return done, problem
    end

    -- ---- admin tools (area admin) ----
    -- The registration goes through TE.bridge: it is remembered and sent again whenever te_bridge starts, and te_bridge
    -- drops the tools of this resource when it stops, so neither start order needs extra code here.
    TE.admin = {}

    --- Registers an admin tool of this resource (docs/bridge-api.md#admin-tools). → key, or false and the problem.
    --- Since 1.2.0.
    function TE.admin.register(tool)
        local ok, key, problem = pcall(function() return bridge:registerAdminTool(tool) end)
        if not ok then return false, "te_bridge has no admin tools (older than 1.2.0?)" end
        return key, problem
    end

    function TE.admin.unregister(id)
        local ok, removed = pcall(function() return bridge:removeAdminTool(id) end)
        return ok and removed == true
    end

    --- Whether src may use the tool `id` of this resource: its ACE, or the staff right it names while te_staff runs.
    --- Check it in every server callback of the tool. Without te_bridge 1.2.0 only the ACE counts.
    function TE.admin.allowed(src, id, ace)
        if ace and TE.aceAllowed(src, ace) then return true end
        local ok, allowed = pcall(function() return bridge:canUseAdminTool(src, id) end)
        return ok and allowed == true
    end

    -- ---- other scripts for the same job ----

    --- Names every running resource of `list` that works against this one, once in the server console. Nothing is
    --- stopped: which of the two stays is the operator's decision.
    --- list = { { resource = "qb-garages", effect = "what goes wrong", advice = "what to do", when = fn? } }; `when`
    --- returns false while the entry does not count (the feature is switched off). Both start orders are covered, and a
    --- resource that is only installed says nothing. Since 1.2.0.
    function TE.warnForeign(list)
        local entries, warned = {}, {}
        local function warn(entry)
            if warned[entry.resource] or (entry.when and entry.when() == false) then return end
            warned[entry.resource] = true
            print(("^3[%s] WARNING: %s is running as well. %s %s^0"):format(RESOURCE, entry.resource, entry.effect,
                entry.advice or ("Use only one of them: stop " .. entry.resource .. ".")))
        end
        for _, entry in ipairs(list) do
            entries[entry.resource] = entry
            if GetResourceState(entry.resource) == "started" then warn(entry) end
        end
        AddEventHandler("onServerResourceStart", function(resource)
            if entries[resource] then warn(entries[resource]) end
        end)
    end
    return
end

-- ---- client ----

-- ped, vehicle and seat come from ONE loop in te_bridge (client/cache.lua, event te_bridge:cache) instead of a
-- loop in every resource; coords are read when asked. While te_bridge is not running, a slow loop here reads
-- them itself.
local COORDS = "coords"
TE.cache = setmetatable({ playerId = PlayerId(), serverId = GetPlayerServerId(PlayerId()) }, {
    __index = function(_, key)
        if key == COORDS then return GetEntityCoords(PlayerPedId()) end
        return nil
    end,
})
local watchers = {}
local CACHE_KEYS = { ped = true, vehicle = true, seat = true }

function TE.onCache(key, fn)
    watchers[key] = watchers[key] or {}
    table.insert(watchers[key], fn)
end

local function set(key, value)
    local old = rawget(TE.cache, key)
    if old == value then return end
    for _, fn in ipairs(watchers[key] or {}) do pcall(fn, value, old) end
    TE.cache[key] = value
end

local function refresh()
    local ped = PlayerPedId()
    set("ped", ped)
    local vehicle = GetVehiclePedIsIn(ped, false)
    if vehicle == 0 then vehicle = false end
    set("vehicle", vehicle)
    local seat = false
    if vehicle then
        for i = -1, GetVehicleMaxNumberOfPassengers(vehicle) - 1 do
            if GetPedInVehicleSeat(vehicle, i) == ped then seat = i break end
        end
    end
    set("seat", seat)
end

AddEventHandler("te_bridge:cache", function(key, value)
    if CACHE_KEYS[key] then set(key, value) end
end)

refresh()
TriggerEvent("te_bridge:cacheRequest")
CreateThread(function()
    while true do
        if GetResourceState("te_bridge") == "started" then
            Wait(1000)
        else
            refresh()
            Wait(100)
        end
    end
end)

--- Waits until te_bridge runs on this client, at most timeoutMs (default 15 s); true when it does. For start paths
--- that call exports of te_bridge: after `restart te_bridge` a client may start this resource first.
function TE.waitForBridge(timeoutMs)
    local deadline = GetGameTimer() + (timeoutMs or 15000)
    while GetResourceState("te_bridge") ~= "started" do
        if GetGameTimer() > deadline then return false end
        Wait(100)
    end
    return true
end

function TE.requestModel(model, timeout)
    model = type(model) == "string" and joaat(model) or model
    if not IsModelInCdimage(model) then return nil end
    RequestModel(model)
    local deadline = GetGameTimer() + (timeout or 10000)
    while not HasModelLoaded(model) do
        if GetGameTimer() > deadline then return nil end
        Wait(0)
    end
    return model
end

function TE.requestAnimDict(dict, timeout)
    RequestAnimDict(dict)
    local deadline = GetGameTimer() + (timeout or 10000)
    while not HasAnimDictLoaded(dict) do
        if GetGameTimer() > deadline then return nil end
        Wait(0)
    end
    return dict
end

function TE.notify(text, kind, title)
    bridge:notify({ text = text, kind = kind, title = title })
end

--- Sends the current UI theme to this resource's NUI as { action = "te:theme", theme = … } (TEUI.listen() applies it).
--- Call it when the UI opens, and from TE.onUiTheme for changes while it is open. Since 1.2.0.
function TE.sendUiTheme()
    SendNUIMessage({ action = "te:theme", theme = TE.uiTheme() })
end

-- ---- one owner of the key ----
-- For a loop that reads a key itself (park the car at this spot): te_bridge shows the hint and keeps its own key prompt
-- quiet meanwhile, so one press never does two things. A claim ends with hide(), or when the resource stops.
TE.prompt = {}
local promptClaims = {}    -- [key] = { text, priority, passive } as te_bridge has it
local promptHolder = nil   -- "<resource>|<key>" of who may react now

AddEventHandler("te_bridge:promptHolder", function(id) promptHolder = id end)
AddEventHandler("onClientResourceStop", function(name) if name == "te_bridge" then promptHolder = nil end end)

--- Claims the prompt for `key` with this hint (nil: no text, the resource shows its own) and tells whether this
--- resource may react to its key now: not while another claim is stronger or a window is open. May be called every
--- frame, te_bridge only hears of changes. opts: priority (default 10, higher wins, the older one on a tie), passive (a
--- hint for another key than E: shown only while there is nothing else, blocks nothing). Since 1.2.0.
function TE.prompt.show(key, text, opts)
    local priority, passive = opts and opts.priority, opts and opts.passive
    local c = promptClaims[key]
    if not c or c.text ~= text or c.priority ~= priority or c.passive ~= passive then
        promptClaims[key] = { text = text, priority = priority, passive = passive }
        bridge:claimPrompt(key, text, { priority = priority, passive = passive })
    end
    return promptHolder == RESOURCE .. "|" .. key
end

function TE.prompt.hide(key)
    if not promptClaims[key] then return end
    promptClaims[key] = nil
    bridge:releasePrompt(key)
end

-- ---- NUI page ----
-- SendNUIMessage before the page has loaded is lost, while SetNuiFocus works at once: the player would hold a cursor
-- over nothing. The page reports TEUI.ready() (NUI callback te:ready); until then messages wait here and the focus
-- stays with the game. Of each message only the latest per `action` (or `type`) waits, in the order of the calls.
local NUI_TIMEOUT_MS = 10000
local NUI_TIMEOUT_TEXT = {
    en = "This window could not be loaded, please try again.",
    de = "Dieses Fenster konnte nicht geladen werden, bitte versuche es noch einmal.",
}
local nuiReady = false
local nuiWaiting = {}      -- messages in order
local nuiWindow = nil      -- { message, opts } of the window that waits for the page

local function nuiKey(message)
    return message.action or message.type or ""
end

local function nuiForget(message)
    for i = #nuiWaiting, 1, -1 do
        if nuiWaiting[i] == message then table.remove(nuiWaiting, i) end
    end
end

local function nuiKeep(message)
    for i = #nuiWaiting, 1, -1 do
        if nuiKey(nuiWaiting[i]) == nuiKey(message) then table.remove(nuiWaiting, i) end
    end
    nuiWaiting[#nuiWaiting + 1] = message
end

local function nuiFocus(opts)
    SetNuiFocus(true, opts.cursor ~= false)
    if opts.keepInput ~= nil then SetNuiFocusKeepInput(opts.keepInput == true) end
end

local function nuiCancel()
    if nuiWindow and nuiWindow.message then nuiForget(nuiWindow.message) end
    nuiWindow = nil
end

TE.nui = {}

--- Has the page of this resource reported that it can take messages?
function TE.nui.isReady() return nuiReady end

--- A message that describes a lasting state (open data, a card, a language): sent at once, before the page is ready
--- kept. Something that only counts in its moment (a clock, a hit marker) goes through SendNUIMessage.
function TE.nui.send(message)
    if nuiReady then SendNUIMessage(message) else nuiKeep(message) end
end

--- Opens a window: the UI theme and `message` (nil: focus only, the messages went through TE.nui.send), then the focus.
--- Before the page is ready the window waits and a newer open replaces it. opts: cursor (default true), keepInput
--- (SetNuiFocusKeepInput, nil = untouched), timeout in ms (default 10000), onTimeout() to take back the own "is open"
--- state when the page never came; the player is told then and the window does not open late. Returns true when it is
--- open now, false while it waits.
function TE.nui.open(message, opts)
    opts = opts or {}
    nuiCancel()
    if nuiReady then
        if message then
            pcall(TE.sendUiTheme)   -- a failing theme must not keep the window away
            SendNUIMessage(message)
        end
        nuiFocus(opts)
        return true
    end
    local window = { message = message, opts = opts }
    nuiWindow = window
    if message then nuiKeep(message) end
    local timeout = opts.timeout or NUI_TIMEOUT_MS
    SetTimeout(timeout, function()
        if nuiWindow ~= window then return end
        nuiCancel()
        print(("^1[%s] the NUI page did not report ready within %d ms, the window was not opened^0"):format(RESOURCE, timeout))
        pcall(TE.notify, NUI_TIMEOUT_TEXT[commandLanguage({})] or NUI_TIMEOUT_TEXT.en, "error")
        if opts.onTimeout then opts.onTimeout() end
    end)
    return false
end

--- Closes the window: a waiting one is dropped, the focus goes back to the game, `message` (optional) tells the page.
function TE.nui.close(message)
    nuiCancel()
    SetNuiFocus(false, false)
    if message and nuiReady then SendNUIMessage(message) end
end

if (GetResourceMetadata(RESOURCE, "ui_page", 0) or "") ~= "" then
    RegisterNUICallback("te:ready", function(_, cb)
        cb({ ok = true })
        nuiReady = true
        local waiting, window = nuiWaiting, nuiWindow
        nuiWaiting, nuiWindow = {}, nil
        pcall(TE.sendUiTheme)
        for _, message in ipairs(waiting) do SendNUIMessage(message) end
        if window then nuiFocus(window.opts) end
    end)
end

-- ---- own character ----
-- Job, character id and loaded flag are kept in THIS resource: an export call returns the job table across the
-- resource border (serialized every time; the profiler showed up to 2.4 ms per call from a 750 ms loop). The
-- cache is filled once from the exports and then only by the local events of te_bridge (client/player.lua):
-- te_bridge:playerLoaded(job, characterId), te_bridge:playerUnloaded(), te_bridge:jobChanged(job). Handlers of
-- this file run before the resource's own ones, so those already read the new value.
local player = { fetched = false, loaded = false, job = nil, characterId = nil }

local function fetchPlayer()
    if GetResourceState("te_bridge") ~= "started" then
        player.fetched, player.loaded, player.job, player.characterId = false, false, nil, nil
        return
    end
    local ok, loaded = pcall(function() return bridge:isPlayerLoaded() end)
    if not ok then return end
    player.loaded = loaded == true
    player.job = player.loaded and bridge:getPlayerJob() or nil
    player.characterId = player.loaded and bridge:getPlayerCharacterId() or nil
    player.fetched = true
end

AddEventHandler("te_bridge:playerLoaded", function(job, characterId)
    player.fetched, player.loaded, player.job = true, true, job
    -- older te_bridge sent only the job
    player.characterId = characterId
    if characterId == nil then fetchPlayer() end
end)

AddEventHandler("te_bridge:playerUnloaded", function()
    player.fetched, player.loaded, player.job, player.characterId = true, false, nil, nil
end)

AddEventHandler("te_bridge:jobChanged", function(job)
    player.job = job
end)

-- te_bridge restarted or stopped: its state starts empty and arrives again as te_bridge:playerLoaded.
AddEventHandler("onClientResourceStart", function(name)
    if name == "te_bridge" then player.fetched = false end
end)
AddEventHandler("onClientResourceStop", function(name)
    if name == "te_bridge" then player.fetched, player.loaded, player.job, player.characterId = false, false, nil, nil end
end)

-- Rare check against a missed te_bridge:playerLoaded / playerUnloaded / jobChanged (start order, reconnect).
CreateThread(function()
    while true do
        Wait(60000)
        if player.fetched then fetchPlayer() end
    end
end)

local function ensurePlayer()
    if not player.fetched then fetchPlayer() end
end

--- The job of the own character ({ name, label, grade, gradeLabel, gradeName, boss, onDuty }) or nil. A copy:
--- changing it does not change the cache.
function TE.getJob()
    ensurePlayer()
    local job = player.job
    if type(job) ~= "table" then return job end
    local copy = {}
    for k, v in pairs(job) do copy[k] = v end
    return copy
end

function TE.getCharacterId()
    ensurePlayer()
    return player.characterId
end

function TE.isLoaded()
    ensurePlayer()
    return player.loaded == true
end
