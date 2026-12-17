Config = {}

-- Settings from config/config.default.lua + config/config.lua (read by te_bridge, export loadConfig).
-- Secrets (the webhooks below) stay convars.
local okSettings, settings = pcall(function() return exports.te_bridge:loadConfig(GetCurrentResourceName(), 'config/') end)
if not okSettings or type(settings) ~= 'table' then
    print('^1[te_staff] settings not readable (is te_bridge running?), the defaults apply^0')
    settings = {}
end

Config.Debug = settings.debug == true

-- Language of all texts (setting language); the client and the NUI follow the state bag.
Config.Language = Locale.set(Locale.choose(settings.language))
do
    local legacy = Locale.legacyConvarWarning(GetConvar('te_staff_language', ''))
    if legacy then print('^3[te_staff] WARN: ' .. legacy .. '^0') end
end
GlobalState:set('teStaffLanguage', Config.Language, true)

-- The operator's command names (setting commands, keyed by the English name), before any command is registered.
TE.setCommands(settings.commands)

-- Buttons and logo of the cards in the connect window; the texts come from the panel (server/core/gametexts.lua).
Config.discordInviteUrl = settings.discordInvite or ''
Config.unbanUrl         = settings.unbanUrl or ''
Config.deferralLogoUrl  = settings.cardLogo or ''

-- Fallback check when the panel gives no verdict (timeout or error), server/connect/fallback.lua.
Config.Fallback = {
    -- te_bridge asks CheaterStats (convar te_bridge_cheaterstats_token); here only the Discord servers that do
    -- not count (setting cheaterstatsIgnored).
    CheaterStats = {
        IgnoredServers = {},
    },
    -- Account age in days until the panel has reported its own value (fallbackMinAccountAgeDays, 0 = no check).
    MinAccountAgeDays = ConnectRules.configuredFallbackDays(settings),
}
for _, id in ipairs(settings.cheaterstatsIgnored or {}) do
    table.insert(Config.Fallback.CheaterStats.IgnoredServers, tostring(id))
end

Config.Queue = ConnectRules.queueSettings(settings)

-- Whether duty is required comes per session from the panel (IC permission group, `dutyRequired`).
local dutyProblems
Config.Duty, dutyProblems = StaffRules.duty(settings)

local chatProblems
Config.TeamChats, chatProblems = StaffRules.teamChats(settings)
Config.TeamChatRetentionDays = StaffRules.retentionDays(settings)

Config.DefaultGarage = StaffRules.defaultGarageSetting(settings)

-- ACE of the players who get the update notice when they join (server/features/updates.lua); nil = off.
Config.UpdateNoticeAce = type(settings.updateNoticeAce) == 'string' and settings.updateNoticeAce ~= ''
    and settings.updateNoticeAce or nil
if settings.updateNoticeAce == nil then Config.UpdateNoticeAce = 'command' end

for _, problem in ipairs(dutyProblems) do print('^3[te_staff] ' .. problem .. '^0') end
for _, problem in ipairs(chatProblems) do print('^3[te_staff] ' .. problem .. '^0') end

-- Webhook for WaveShield screenshots and videos, a convar in the server's configs/webhooks.cfg; may stay empty.
Config.AnticheatWebhook = GetConvar("webhook_te_staff_anticheat", "")
