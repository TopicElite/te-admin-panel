-- te_staff settings with their defaults.
-- Do not change this file: put what you change into config.lua next to it, same layout, only the
-- lines that differ (read through te_bridge, export loadConfig, like te_bridge/config/config.lua). Plain data,
-- no functions or convars. Webhook URLs are secrets and stay convars (config/server/config.lua).

return {
    -- debugPrint in the server console
    debug = false,

    -- Language of the menu and of every message of te_staff: "de" or "en". The convar te_staff_language
    -- (server.cfg) wins over this setting.
    language = "en",

    -- Buttons and logo of the cards in the connect window. The texts come from the panel (Settings →
    -- Discord → Templates). Empty = no button or no logo. The logo must be reachable over https
    -- (the client loads it).
    discordInvite = "",
    unbanUrl = "",
    cardLogo = "",

    -- Discord servers that do not count in the CheaterStats fallback (e.g. your own), as strings.
    cheaterstatsIgnored = {},

    -- Fallback check when the panel gives no verdict (unreachable, error): minimum Discord account age in
    -- days, 0 = no account age check. Applies only until the panel has answered once: from then on the
    -- fallback follows the panel's own account age check (Security configuration; off there = off here)
    -- and keeps that value across restarts.
    fallbackMinAccountAgeDays = 14,

    -- Queue while connecting. enabled = false: players connect directly (no queue, no priorities; a
    -- full server is refused by FiveM itself, maintenance mode still holds players back).
    -- maxConnecting: how many players may load into the server at the same time.
    queue = {
        enabled = true,
        maxConnecting = 20,
    },

    -- Duty mode of the admin menu.
    -- dutyOutfit: put on the outfit below when going on duty, the own clothes come back afterwards.
    -- dutyEndsWhenOutfitLost: taking the outfit off (another clothing script, ped change) ends duty; only
    -- with dutyOutfit. dutyFreezeNeeds: hunger and thirst do not drop while on duty (through te_bridge,
    -- area needs; without a needs script that can read and set them nothing happens).
    dutyOutfit = false,
    dutyEndsWhenOutfitLost = true,
    dutyFreezeNeeds = true,

    -- Outfit per ped (mp_m_freemode_01 = male, mp_f_freemode_01 = female), one entry per piece:
    --   { shirt = 15, texture = 0 }
    -- Slots: jacket, shirt, arms, legs, shoes, hair, mask, chain, decals, bulletproof_vest (components) and
    -- helmet, glasses, watches, bracelets (props). Drawable -1 leaves a component as it is and takes a prop
    -- off. A list in config.lua replaces the whole list.
    dutyOutfits = {
        male = {},
        female = {},
    },

    -- Names of the chat commands. Every command answers to its English name and to the name of the language
    -- (locales/). Here, keyed by the English name, a name of your own replaces the name of the language:
    -- { report = "ticket" }, per language { report = { de = "meldung", en = "ticket" } }; false turns a command off;
    -- _english = false drops the English names. Permissions (ACE command.<name>) and key bindings stay on the
    -- English name. The commands: report, te_quickmenu, te_fullpanel, te_duty_toggle, te_noclip_toggle,
    -- te_toggle_playerids, te_pe_debug, resetqueue, te_waveshield_watermark. The team chats name theirs below.
    commands = {},

    -- Team chats of the admin menu, in the order of their tabs. id: stored with each message (lower-case
    -- letters, digits, _; at most 20), command: chat command (/<command> <text>), permission: the IC right
    -- that may read and write: teamchat, highteamchat or guidechat (a further chat shares one of these
    -- rights). enabled = false hides a chat, its messages stay until they are deleted. A list in config.lua
    -- replaces the whole list.
    teamChats = {
        { id = "high_team", label = "High Team Chat", command = "htc", permission = "highteamchat", enabled = true },
        { id = "team",      label = "Team Chat",      command = "tmc", permission = "teamchat",     enabled = true },
        { id = "guide",     label = "Guide Chat",     command = "gdc", permission = "guidechat",    enabled = true },
    },

    -- Days team chat messages are kept, 0 = never deleted. Older messages are deleted at each start.
    teamchatRetentionDays = 7,

    -- "Add to database" (vehicle): garage of the new vehicle when the admin chose none. Empty = the first
    -- garage of the list for that vehicle type (te_bridge, area garage); without a list the garage column
    -- keeps its default.
    defaultGarage = "",

    -- Your own ped models for the ped spawner (and the NPC list of te_world in the panel), e.g. add-on peds
    -- you stream. One entry per model; label is the name in the list (default: the model), category is one
    -- of the ids at the top of config/client/peds.lua (default: from the model's prefix, which puts add-on
    -- models in "other" almost always). A list in config.lua replaces the whole list.
    --   customPeds = {
    --       { model = "my_dog", label = "My dog", category = "a_c" },
    --       { model = "my_santa", label = "Santa Claus", category = "other" },
    --   },
    customPeds = {},

    -- Notice to admins when they join: newer releases of the running te_ resources (te_bridge checks them,
    -- convar te_bridge_update_check). Shown to players with this ACE, once per join. "command" is the ACE the
    -- usual admin group has (add_ace group.admin command allow); false = no notice.
    updateNoticeAce = "command",
}
