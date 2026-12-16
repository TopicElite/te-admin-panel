-- Immigration: a new character waits until an officer lets them in. The immigration script reports what
-- happens through three exports (docs/bridge-api.md → "Immigration"):
--   immigrationStarted(playerId)                 the player waits for immigration now
--   immigrationCompleted(playerId, options)      an officer let the player in;
--       options = { officer = <server id> or officerDiscordId = "…", note = "…" }
--   immigrationOfficerDuty(playerId, onDuty)     an officer goes on or off immigration duty
-- A provider (custom/) is only needed where te_bridge has to ask the script:
--   admit(officerId, targetId, note) -> true | false, errorCode   the panel's "Admit"
--   waitingPlayers() -> { { id, identifier, characterName, discord, sessionSeconds } }   (optional)
--   isOnDuty(playerId) -> boolean                                  (optional, heals a missed event)
--   isAdmitted(playerId) -> boolean                                (optional, export isImmigrationDone)
-- Error codes the panel translates: not_supported, officer_offline, target_offline, not_loaded,
-- already_admitted, busy, failed; any other text is shown as it is.

Integrations.area("immigration", {
    side = "server",
    optional = { "admit", "waitingPlayers", "isOnDuty", "isAdmitted" },
    custom = "admit",
    fallback = "events",
})

-- built in: everything from the events, nothing to admit with
Integrations.provide("immigration", {
    id = "events",
    admit = function() return false, "not_supported" end,
})

if not Integrations.IS_SERVER then return end

-- The duty list goes out on every change and again as a safety net (lost request, panel restart, week
-- rollover), asking the provider's isOnDuty where it has one.
local DUTY_CHECK_MS   = 60000
local DUTY_RESEND_SEC = 300
-- An admission from the panel counts as "panel" when the script reports it within this time.
local PANEL_WINDOW_SEC = 15
local START_DELAY_MS = 10000   -- the immigration script starts first

Immigration = {}

local waiting = {}       -- [src] = os.time() of immigrationStarted
local onDuty = {}        -- [src] = true
local fromPanel = {}     -- [target src] = os.time() of the panel's admit
local eventsSeen = false -- an immigrationStarted ever arrived: the waiting list is ours to give

local function online(src)
    return src and GetPlayerName(src) ~= nil
end

local function identifierOf(src, kind)
    local value = GetPlayerIdentifierByType(src, kind)
    if not value or value == "" then return nil end
    return value
end

--- Discord id of a player as text, nil without Discord.
function Immigration.discordOf(src)
    local value = identifierOf(src, "discord")
    return value and value:gsub("^discord:", "") or nil
end

local function provider()
    return Integrations.get("immigration")
end

local lastSignature, lastSentAt = nil, 0

local function dutyIds()
    local ids, seen = {}, {}
    local function add(src)
        local id = Immigration.discordOf(src)
        if id and not seen[id] then
            seen[id] = true
            ids[#ids + 1] = id
        end
    end
    for src in pairs(onDuty) do
        if online(src) then add(src) else onDuty[src] = nil end
    end
    local p = provider()
    if p and type(p.isOnDuty) == "function" then
        for _, value in ipairs(GetPlayers()) do
            local src = tonumber(value)
            local ok, duty = Integrations.call("immigration", "isOnDuty", src)
            if ok and duty then add(src) end
        end
    end
    table.sort(ids)
    return ids
end

--- Sends the full duty list when it changed, at the first call, and every DUTY_RESEND_SEC while someone is on duty.
function Immigration.pushDuty()
    local ids = dutyIds()
    local signature = table.concat(ids, ",")
    local due = #ids > 0 and os.time() - lastSentAt >= DUTY_RESEND_SEC
    if signature == lastSignature and not due then return end
    if signature ~= lastSignature then
        debugPrint("[Immigration] on duty: %s", signature ~= "" and signature or "nobody")
    end
    Panel.syncImmigrationDuty(ids)
    lastSignature, lastSentAt = signature, os.time()
end

--- Hands one admission to the panel (event queue). data = { officerDiscordId, character, characterName,
--- license, note, source = "ingame" | "panel" }. The panel needs the officer to count the admission.
function Immigration.report(data)
    if type(data) ~= "table" or not data.officerDiscordId or tostring(data.officerDiscordId) == "" then
        errorPrint("[Immigration] admission of %s without an officer's Discord id is not sent",
            tostring(type(data) == "table" and (data.characterName or data.character) or "?"))
        return false
    end
    Panel.reportImmigration({
        officerDiscordId = tostring(data.officerDiscordId),
        character        = data.character and tostring(data.character) or "",
        characterName    = data.characterName and tostring(data.characterName) or "",
        license          = data.license and tostring(data.license) or "",
        note             = data.note and tostring(data.note) or "",
        source           = data.source == "panel" and "panel" or "ingame",
    })
    return true
end

--- { available, players }: available = false when neither a provider nor the events know the list, then
--- the panel reads the waiting characters from the database.
function Immigration.waiting()
    local p = provider()
    if p and type(p.waitingPlayers) == "function" then
        local ok, list = Integrations.call("immigration", "waitingPlayers")
        if ok and type(list) == "table" then return { available = true, players = list } end
    end
    if not eventsSeen then return { available = false, players = {} } end
    local players, now = {}, os.time()
    for src, since in pairs(waiting) do
        if online(src) then
            local character = Framework.call("getCharacter", src)
            players[#players + 1] = {
                id             = src,
                identifier     = character and character.id or nil,
                characterName  = character and character.name or GetPlayerName(src),
                discord        = Immigration.discordOf(src),
                sessionSeconds = now - since,
            }
        else
            waiting[src] = nil
        end
    end
    table.sort(players, function(a, b) return a.sessionSeconds > b.sessionSeconds end)
    return { available = true, players = players }
end

--- Lets a player in from the panel. Returns true, or false + error code.
function Immigration.admit(officerSrc, targetSrc, note)
    officerSrc, targetSrc = tonumber(officerSrc), tonumber(targetSrc)
    if not online(officerSrc) then return false, "officer_offline" end
    if not online(targetSrc) then return false, "target_offline" end
    fromPanel[targetSrc] = os.time()
    local handled, result, errorCode = Integrations.call("immigration", "admit", officerSrc, targetSrc, note or "")
    if not handled then
        fromPanel[targetSrc] = nil
        return false, "not_supported"
    end
    if result == true then return true end
    fromPanel[targetSrc] = nil
    return false, errorCode and tostring(errorCode) or "failed"
end

exports("immigrationStarted", function(playerId)
    local src = tonumber(playerId)
    if not online(src) then return false end
    eventsSeen = true
    waiting[src] = waiting[src] or os.time()
    return true
end)

exports("immigrationCompleted", function(playerId, options)
    local src = tonumber(playerId)
    if not online(src) then return false end
    options = type(options) == "table" and options or {}
    waiting[src] = nil
    local panelAt = fromPanel[src]
    fromPanel[src] = nil
    local officer = tonumber(options.officer)
    local character = Framework.call("getCharacter", src)
    return Immigration.report({
        officerDiscordId = options.officerDiscordId or (officer and Immigration.discordOf(officer)),
        character        = character and character.id or nil,
        characterName    = character and character.name or GetPlayerName(src),
        license          = identifierOf(src, "license"),
        note             = options.note,
        source           = options.source
            or ((panelAt and os.time() - panelAt <= PANEL_WINDOW_SEC) and "panel" or "ingame"),
    })
end)

exports("immigrationOfficerDuty", function(playerId, duty)
    local src = tonumber(playerId)
    if not online(src) then return false end
    onDuty[src] = duty == true or nil
    Immigration.pushDuty()
    return true
end)

AddEventHandler("playerDropped", function()
    local src = tonumber(source)
    waiting[src], fromPanel[src] = nil, nil
    if onDuty[src] then
        onDuty[src] = nil
        Immigration.pushDuty()
    end
end)

CreateThread(function()
    Wait(START_DELAY_MS)
    while true do
        Immigration.pushDuty()
        Wait(DUTY_CHECK_MS)
    end
end)

--- Has the player's character been let in? true/false from the provider's isAdmitted; without one false
--- while the player waits (immigrationStarted), else nil = unknown. For scripts with a "newcomers only after
--- immigration" rule (te_creatorcode).
exports("isImmigrationDone", function(playerId)
    local src = tonumber(playerId)
    if not online(src) then return nil end
    local p = provider()
    if p and type(p.isAdmitted) == "function" then
        local ok, admitted = Integrations.call("immigration", "isAdmitted", src)
        if ok and admitted ~= nil then return admitted == true end
    end
    if waiting[src] then return false end
    return nil
end)
