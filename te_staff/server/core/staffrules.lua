-- Duty settings, team chats, the default garage and the all-rights flag of a session, read from
-- config.default.lua + config.lua. Plain Lua without natives, so src/test/lua/staff_rules_test.lua can run it.

StaffRules = {}

local DEFAULT_RETENTION_DAYS = 7
local MAX_RETENTION_DAYS     = 3650
local CHAT_ID_MAX            = 20    -- te_teamchat_messages.chat_type is VARCHAR(20)
local CHAT_LABEL_MAX         = 50
local CHAT_COMMAND_MAX       = 32

-- A chat needs one of the three IC rights of the panel: the config file cannot create rights, and a chat
-- without a right would be open to every admin session.
StaffRules.CHAT_PERMISSIONS = { teamchat = true, highteamchat = true, guidechat = true }

local function isWhole(value)
    return type(value) == "number" and value == value and value == math.floor(value)
end

local function flag(value, default)
    if type(value) == "boolean" then return value end
    return default
end

--- One piece of an outfit: { <slot> = drawable, texture = n }. nil when it is not that shape.
local function outfitPiece(entry)
    if type(entry) ~= "table" then return nil end
    local slot, drawable = nil, nil
    for key, value in pairs(entry) do
        if key ~= "texture" then
            if slot or type(key) ~= "string" or not isWhole(value) or value < -1 then return nil end
            slot, drawable = key, value
        end
    end
    if not slot then return nil end
    local texture = entry.texture
    if texture ~= nil and (not isWhole(texture) or texture < 0) then return nil end
    return { [slot] = drawable, texture = texture or 0 }
end

local function outfit(list, problems, name)
    local pieces = {}
    if type(list) ~= "table" then return pieces end
    for i, entry in ipairs(list) do
        local piece = outfitPiece(entry)
        if piece then
            pieces[#pieces + 1] = piece
        else
            problems[#problems + 1] = ("dutyOutfits.%s[%d] is not { <slot> = drawable, texture = n }, skipped"):format(name, i)
        end
    end
    return pieces
end

--- Duty settings: { outfit, endsWhenOutfitLost, freezeNeeds, outfits = { male, female } }, problems.
--- endsWhenOutfitLost only counts with an outfit.
function StaffRules.duty(settings)
    settings = type(settings) == "table" and settings or {}
    local problems = {}
    local outfits = type(settings.dutyOutfits) == "table" and settings.dutyOutfits or {}
    local duty = {
        outfit      = flag(settings.dutyOutfit, false),
        freezeNeeds = flag(settings.dutyFreezeNeeds, true),
        outfits     = {
            male   = outfit(outfits.male, problems, "male"),
            female = outfit(outfits.female, problems, "female"),
        },
    }
    duty.endsWhenOutfitLost = duty.outfit and flag(settings.dutyEndsWhenOutfitLost, true)
    return duty, problems
end

--- Enabled team chats in the configured order: { { id, label, command, permission } }, problems.
--- Invalid entries and repeated IDs or commands are left out (one line each in problems).
function StaffRules.teamChats(settings)
    local list = type(settings) == "table" and settings.teamChats or nil
    local chats, problems = {}, {}
    if type(list) ~= "table" then return chats, problems end
    local ids, commands = {}, {}
    for i, entry in ipairs(list) do
        local function skip(reason)
            problems[#problems + 1] = ("teamChats[%d]: %s, skipped"):format(i, reason)
        end
        if type(entry) ~= "table" then
            skip("not a table")
        elseif entry.enabled == false then
            -- switched off on purpose
        elseif type(entry.id) ~= "string" or #entry.id > CHAT_ID_MAX or not entry.id:match("^[a-z][a-z0-9_]*$") then
            skip(("id must be lower-case letters, digits and _ (at most %d)"):format(CHAT_ID_MAX))
        elseif type(entry.command) ~= "string" or #entry.command > CHAT_COMMAND_MAX or not entry.command:match("^%a[%w_]*$") then
            skip("command must be a word (letters, digits, _)")
        elseif not StaffRules.CHAT_PERMISSIONS[entry.permission] then
            skip("permission must be teamchat, highteamchat or guidechat")
        elseif ids[entry.id] then
            skip(("id %s is used twice"):format(entry.id))
        elseif commands[entry.command:lower()] then
            skip(("command %s is used twice"):format(entry.command))
        else
            ids[entry.id] = true
            commands[entry.command:lower()] = true
            local label = type(entry.label) == "string" and entry.label ~= "" and entry.label:sub(1, CHAT_LABEL_MAX) or entry.id
            chats[#chats + 1] = { id = entry.id, label = label, command = entry.command, permission = entry.permission }
        end
    end
    return chats, problems
end

--- The chat with this ID, nil when it is not enabled.
function StaffRules.chat(chats, id)
    for _, chat in ipairs(chats or {}) do
        if chat.id == id then return chat end
    end
    return nil
end

--- Days team chat messages are kept (teamchatRetentionDays); 0 = never deleted, 7 when invalid.
function StaffRules.retentionDays(settings)
    local days = type(settings) == "table" and settings.teamchatRetentionDays or nil
    if not isWhole(days) or days < 0 or days > MAX_RETENTION_DAYS then return DEFAULT_RETENTION_DAYS end
    return days
end

--- Configured default garage (defaultGarage), "" when none.
function StaffRules.defaultGarageSetting(settings)
    local value = type(settings) == "table" and settings.defaultGarage or nil
    if type(value) ~= "string" then return "" end
    return (value:match("^%s*(.-)%s*$"))
end

--- Garage for "add vehicle to database" when the admin chose none: the configured one, otherwise the
--- first garage of the list for that vehicle type; nil = no garage (the column keeps its default).
function StaffRules.defaultGarage(configured, garages, vehicleType)
    if type(configured) == "string" and configured ~= "" then return configured end
    for _, garage in ipairs(garages or {}) do
        if garage.type == vehicleType then return garage.name end
    end
    return nil
end

--- true when a session has every IC right: the panel says so (_allRights, from the setting "FiveM group
--- with all IC rights"); a panel or te_bridge that does not send the flag yet falls back to the group
--- "superadmin" as before. Character sessions (rank "char") never.
function StaffRules.allRights(rank, permissions)
    if rank == "char" then return false end
    if type(permissions) == "table" and type(permissions._allRights) == "boolean" then
        return permissions._allRights
    end
    return rank == "superadmin"
end
