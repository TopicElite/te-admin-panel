-- Settings with their defaults. Copy only the lines you change into a config.lua next to this file (it returns a table as well);
-- te_bridge merges it in key by key, a list replaces the default list as a whole. A key that is not
-- in this file is ignored with a warning.
--
-- The settings marked "panel" can also be changed in the game (/jobadmin -> Game rules) and in the TE Admin Panel
-- (FiveM config -> Jobs -> Game rules). A value set there wins over this file and reaches the running server within a few seconds.

return {
    -- Language of the texts in the game: "en" or "de".
    locale = "en",

    -- Names of the chat commands (factionban, jobadmin). Every command answers to its English name and to the name of
    -- the language. Here, keyed by the English name, a name of your own replaces the name of the language:
    -- { factionban = "x" }, per language { factionban = { de = "x" } }; false turns a command off; _english = false drops
    -- the English names. ACE (command.<English name>) and key bindings stay on the English name.
    commands = {},

    -- Job editor in the game: /jobadmin, also listed by /teadmin of te_bridge and, while te_staff runs, in its Staff
    -- Center. The ACE command.jobadmin always opens all of it. The two settings let a staff right count as well while
    -- te_staff runs: the name of an IC right, "*" for the panel's group with all IC rights, false = none.
    admin = {
        -- everything, like the ACE: also delete jobs, game rules, faction bans
        staffRight = false,
        -- only jobs, grades, locations and the settings of a job ("editjobs" = the right "Job creator" in the panel)
        staffEditRight = "editjobs",
    },

    -- Job a character falls back to: after a faction ban, when the job is taken away. It can never be
    -- deleted. Must exist in the framework (ESX `jobs`, QBCore/Qbox shared jobs). (panel)
    defaultJob = "unemployed",

    -- Further jobs that cannot be deleted in the game or from the panel (defaultJob always counts).
    protectedJobs = { "unemployed" },

    -- Distance in metres up to which the marker of a stash or cloakroom is drawn.
    markerDistance = 15.0,

    -- Colour of that marker: red, green, blue, alpha (0 to 255).
    markerColour = { 0, 182, 0, 160 },

    -- Size a new stash starts with: slots (1 to 500) and weight in
    -- grams (1000 to 1000000000). Existing stashes keep theirs. (panel)
    stash = {
        slots = 50,
        maxWeight = 100000,
    },

    -- Job types a faction ban keeps a character out of: "legal", "state", "crime". (panel)
    factionBanTypes = { "state", "crime" },

    -- App "Dienste" of te_apps (company directory, own jobs, boss menu); in te_apps set Services.resource = "te_jobs".
    services = {
        -- Default entries of the directory, job name -> entry. The card "Services app" of a job (in
        -- /jobadmin or the panel) overrides show, call, message, place and blips per job, and label, logo, top, shop, menu and
        -- autoDuty where it sets them (field by field); a job without it uses this entry. E.g.
        --   police = { place = "Mission Row", call = true, message = true, top = true,
        --              blips = { { x = 428.0, y = -981.0, title = "Mission Row" } } },
        --   burgershot = { shop = true, menu = true },
        -- label (default: label of the job), place (text), call/message (default true), top = listed first,
        -- shop = opened and closed by hand (otherwise open while somebody is on duty), menu = menu card in the
        -- boss menu, autoDuty = always on duty in this job, logo = https picture link until a boss sets one, blips.
        directory = {},
        -- days of faction ban when a character leaves a job whose type faction bans cover (0 = none)
        leaveBanDays = 0,
        -- highest bonus a boss may pay at once
        bonusMax = 10000,
        -- highest amount of one deposit into or withdrawal from the business account
        moneyMax = 10000000,
        -- hosts (with their subdomains) a menu card may load its pictures from: whoever looks at a page contacts that
        -- host, so a host of a player's choice would learn the IP addresses of the others
        imageHosts = { 'fivemanage.com' },
        -- pages of a menu card
        menuPages = 10,
        -- metres within which a boss can hire somebody
        hireDistance = 5.0,
    },

    factionBan = {
        -- false = no faction bans at all: nothing is enforced, no /factionban, the panel and te_staff
        -- hide them. Existing bans stay stored and count again once this is switched back on. (panel)
        enabled = true,
        -- Longest ban in days (1 to 3650). (panel)
        maxDays = 365,
        -- Duration suggested when a ban is set (1 to maxDays). (panel)
        defaultDays = 5,
        -- true = setting a ban also takes away a faction job the character has right now (online at
        -- once, offline at the next login): the character falls back to defaultJob. (panel)
        dismissOnSet = false,
    },
}
