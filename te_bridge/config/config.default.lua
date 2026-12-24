-- Defaults of every setting. Do not change this file, every update replaces it: put the lines you
-- change into config.lua next to it, same layout, e.g.
--
--   return {
--       integrations = { fuel = "LegacyFuel", keys = "export:my_keys:GiveKeys" },
--   }
--
-- Both files are plain data and the clients read them too. Only secrets and connection data (panel address, key,
-- allowed IPs, tokens, webhooks) are convars in server.cfg, set with `set`, never `setr` (docs/bridge.md).

return {
    -- Log every request to and from the panel in the server console.
    debug = false,

    -- Name of the console command te_bridge (restricted: ACE command.te_bridge). Keyed by the English name, a name of
    -- your own replaces the name of the language: { te_bridge = "bridge" }; false turns it off. Every te_ resource
    -- has such a table (Commands or commands) in its own config.
    commands = {},

    -- `restart te_bridge` (or stop + start): FXServer stops every resource that needs te_bridge (te_staff, te_jobs,
    -- te_world …) but never starts them again. te_bridge starts those that went down with it once it runs again, and
    -- likewise those that went down with another resource (`restart te_garage` stops te_mechanic).
    -- false = leave them stopped until you `ensure` them. Server only.
    restartDependents = true,
    -- Before that start, wait until te_bridge runs again on the client of every connected player (at least 2 s, at
    -- most this many seconds): a client that starts te_staff & co. before te_bridge cannot load them. 0 = no wait.
    restartDependentsWait = 15,

    -- Look for newer releases of the te_ resources (two plain downloads from GitHub, no token, no server data) and
    -- name them in the console, in the panel and to admins in game. false = never, no request at all. Server only,
    -- read at the start of te_bridge: a change takes effect after a restart of te_bridge.
    updateCheck = true,

    -- How the framework builds the key of a character, the same template as in the panel (Settings →
    -- Servers → Database): "char{slot}:{license}" (ESX multicharacter, another prefix like
    -- "Char{slot}-{license}" works too), "{license}" (ESX, one character per player), "{citizenid}"
    -- (QBCore/Qbox). "auto" reads the slot out of any "<letters><slot>:<license>" key, every other key
    -- is slot 1.
    characterIdFormat = "auto",

    -- Where messages of the area notify appear, for providers that can place them (ox_lib): "top-right",
    -- "top", "top-left", "center-right", "center-left", "bottom-right", "bottom", "bottom-left". The default
    -- keeps them clear of the corner where framework HUDs put their logo, money and job. "" = the
    -- provider's own default.
    notifyPosition = "center-right",

    -- How players use the interaction points and NPCs of every resource that registers them through te_bridge
    -- (area target: te_jobs, te_world, te_banking, te_sellshop …). The panel (Settings → Game UI) wins over this.
    --   "auto"    a target script (ox_target, qb-target) when one runs, else a key prompt
    --   "target"  the same as auto: without a target script the key prompt is the normal way
    --   "prompt"  always a key prompt ("[E] …", area textui), also while a target script runs; several options at
    --             one spot open a small menu (area menu)
    -- A change in the panel applies at once, without a restart.
    interaction = "auto",

    -- Language of the few texts te_bridge shows in game itself (the key prompt, the hub /teadmin and the names of
    -- the tools in it): en | de; everything else is English.
    locale = "en",

    -- Look of the in-game UI of te_bridge and of every resource that uses its shared theme (TE.uiTheme()).
    -- Precedence per field: the panel (Settings → Game UI) > this table > the built-in default. An invalid value
    -- at either level is ignored with one console warning, and the next level applies.
    ui = {
        accent = "#9fb0c6",     -- "#rrggbb", any colour (slate like the panel)
        font = "fira",          -- fira | dm-sans
        corners = "sharp",      -- sharp | rounded
        motion = "normal",      -- normal | reduced (short fades instead of movement) | off (no animation)
        glow = "off",           -- off | on
        surface = "opaque",     -- opaque | translucent
        logo = "",              -- "" = none, an https:// address, or a file name in te_bridge/ui/logo/ ("logo.png";
                                -- png, jpg, jpeg, webp, svg)
        scale = 1,              -- size of the UI, 0.75 … 1.5
        currency = "USD",       -- ISO 4217 code in capitals: USD, EUR, GBP …
        numberLocale = "",      -- "" = the language of each resource, or a locale such as "de-DE", "en-US"
    },

    -- Web services other resources may ask through te_bridge (export externalRequest): a resource names a
    -- target and a path below its url, nothing else is reachable. methods = what the target accepts.
    -- A header "convar:<name>" is read from that server convar ("convar:a|b" = the first one set), so put
    -- the key into server.cfg with `set`, never `setr`. You can change a target here, not add new ones.
    external = {
        -- te_coinshop: looks up a Tebex payment (Tebex → Game servers → Secret key)
        tebex = {
            url = "https://plugin.tebex.io/",
            methods = { "GET" },
            headers = { ["X-Tebex-Secret"] = "convar:sv_tebexSecret", ["Accept"] = "application/json" },
        },
        -- te_phone: title and author of a YouTube video for the music app
        youtube = {
            url = "https://www.youtube.com/",
            methods = { "GET" },
            headers = {},
        },
        -- te_phone: one-time upload address for photos, videos and voice memos
        fivemanage = {
            url = "https://api.fivemanage.com/",
            methods = { "GET" },
            headers = { ["Authorization"] = "convar:te_phone_media_key|FIVEMANAGE_MEDIA_API_KEY" },
        },
    },

    -- Which script te_bridge uses per area:
    --   "auto"                          the first known script of the area that runs, else the fallback
    --   "<name>"                        exactly this known script (names per area below)
    --   "none"                          only the built-in fallback, where the area has one
    --   "export:<resource>:<function>"  your own export, called with the arguments of the area
    --   "event:<name>"                  your own local event, triggered with the arguments of the area
    -- framework, inventory, voice, multijob, hud and minigame need a provider in custom/ instead of export:/event:. The
    -- console command `te_bridge integrations` shows what each area uses right now.
    -- Built-in log provider "discord" (area log). The webhooks are secrets: in server.cfg with `set`, never `setr`:
    --   set te_bridge_log_webhook "https://discord.com/api/webhooks/…"           entries without a webhook of their own:
    --       team actions always, everything else from discordLog.minLevel on (default warn)
    --   set te_bridge_log_webhook_<category> "https://discord.com/api/webhooks/…" one category, every entry of it: the
    --       team actions menu, command, devtools, jobs, world, bundle; the category a resource sets; else the
    --       resource name (te_carsteal)
    -- After the start one console line says which category goes where.
    -- No webhook set = nothing goes to Discord. Team actions are stored in the panel either way.
    discordLog = {
        level = "info",     -- lowest level sent to any webhook: debug | info | warn | error
        minLevel = "warn",  -- te_bridge_log_webhook only: lowest level of entries that are no team action
        language = "en",    -- texts of the messages: en | de
        alongside = true,   -- the webhooks also get the entries while another log script is set (integrations.log);
                            -- false: they only send with log = "discord"
    },

    integrations = {
        -- server
        framework   = "auto",  -- qbox | qbcore | esx                                  no fallback
        inventory   = "auto",  -- qs-inventory | ox_inventory | qb-inventory | lj-inventory | ps-inventory (stashes) fallback: framework
        garage      = "auto",  -- te_garage | qb-garages | qbx_garages | esx_garage    fallback: world
        revive      = "auto",  -- esx_ambulancejob | qb-ambulancejob                   fallback: native
        log         = "auto",  -- discord (built in, only when set here; webhooks: discordLog) no fallback
        ban         = "auto",  -- WaveShield                                           fallback: kick
        banking     = "auto",  -- te_banking | Renewed-Banking | qb-banking | esx_banking | okokBanking | qb-core | esx
                               -- | events (export reportTransaction)                fallback: bridge (framework bank money)
                               -- auto finds te_banking, else only qb-core (resource qb-core); name esx or another
                               -- banking script here to use it (they count every money change of the framework)
        billing     = "auto",  -- te_banking | esx_billing (sending only)              no fallback (nothing sent)
        logout      = "auto",  -- ZSX_Multicharacter                                   no fallback
        immigration = "auto",  -- (none built in; export: = admit)                    fallback: events
        multijob    = "auto",  -- qbx_core (Qbox)                                     no fallback
        society     = "auto",  -- te_banking | Renewed-Banking | qb-management | esx_addonaccount  no fallback (nothing booked)
        whitelist   = "auto",  -- (none built in; export:/event: = changed)           nothing listens
        dispatch    = "auto",  -- cd_dispatch                                          fallback: notify (jobs of the call)
        licenses    = "auto",  -- qbcore (metadata licences) | esx_license            no fallback
        duty        = "auto",  -- (none built in; export: = onDuty)                   fallback: framework (duty flag of the job)
        anticheat   = "auto",  -- WaveShield                                           no fallback
        weather     = "auto",  -- te_weather | qb-weathersync (export: = current)     no fallback (no weather)
        prices      = "auto",  -- te_economy (export: = price)                         no fallback (no price; callers keep their own)
        admin       = "auto",  -- te_staff (its menu; export: = open(src))            fallback: hub (command teadmin)
        -- client and server
        persistence = "auto",  -- AdvancedParking                                      no fallback
        voice       = "auto",  -- yaca-voice | saltychat | pma-voice | mumble-voip    no fallback
                               -- auto tries them in this order; what each can do: getVoiceFeatures()
        -- client
        notify      = "auto",  -- te_hud | ox_lib | esx | qbcore                       no fallback
        announce    = "auto",  -- te_hud                                               fallback: notify
        fuel        = "auto",  -- ox_fuel | LegacyFuel | cdn-fuel | ps-fuel | lc_fuel | okokGasStation
                               -- | Renewed-Fuel                                      fallback: native
        repair      = "auto",  -- (none built in)                                      fallback: native
        keys        = "auto",  -- te_garage | qb-vehiclekeys | wasabi_carlock | qs-vehiclekeys
                               -- | MrNewbVehicleKeys | Renewed-Vehiclekeys | cd_garage no fallback
                               -- (server functions secure/removeKeys/hasKey: te_garage only)
        clothing    = "auto",  -- crm-appearance | qb-clothing | esx_skin              no fallback
        needs       = "auto",  -- esx_status | qb-smallresources                       no fallback
        invincible  = "auto",  -- (none built in)                                      no fallback
        target      = "auto",  -- ox_target | qb-target                                fallback: prompt (key prompt, setting interaction)
        menu        = "auto",  -- te_hud | ox_lib | qb-menu                            no fallback
        hud         = "auto",  -- te_hud                                               fallback: text (lines at the bottom)
        progress    = "auto",  -- te_hud | ox_lib | progressbar                        fallback: native (text, X cancels)
        minigame    = "auto",  -- te_hud                                               no fallback
        screenshot  = "auto",  -- screenshot-basic                                    no fallback (no picture)
        vehicleprops = "auto", -- esx | qbcore (also qbx_core)                        fallback: native (colours, mods, extras, damage)
        textui      = "auto",  -- te_hud | ox_lib                                      fallback: native (help text)
        input       = "auto",  -- te_hud | ox_lib                                      fallback: native (on-screen keyboard)
        skillcheck  = "auto",  -- te_hud | ox_lib                                      fallback: native (bar, E in the zone)
    },
}
