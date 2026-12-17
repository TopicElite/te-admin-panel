-- Settings with their defaults. Copy only the lines you change into a config.lua next to this file (it returns a table as well);
-- te_bridge merges it in key by key, a list replaces the default list as a whole. A key that is not
-- in this file is ignored with a warning.
--
-- The settings marked "panel" can also be changed in the TE Admin Panel (FiveM config -> Jobs ->
-- Game rules). A value set there wins over this file and reaches the running server within 10 seconds.

return {
    -- Language of the texts in the game: "en" or "de".
    locale = "en",

    -- Names of the chat commands (factionban). Every command answers to its English name and to the name of
    -- the language. Here, keyed by the English name, a name of your own replaces the name of the language:
    -- { factionban = "x" }, per language { factionban = { de = "x" } }; false turns a command off; _english = false drops
    -- the English names. ACE (command.<English name>) and key bindings stay on the English name.
    commands = {},

    -- Job a character falls back to: after a faction ban, when the job is taken away. It can never be
    -- deleted. Must exist in the framework (ESX `jobs`, QBCore/Qbox shared jobs). (panel)
    defaultJob = "unemployed",

    -- Further jobs that cannot be deleted from the panel or te_staff (defaultJob always counts).
    protectedJobs = { "unemployed" },

    -- Distance in metres up to which the marker of a stash or cloakroom is drawn.
    markerDistance = 15.0,

    -- Colour of that marker: red, green, blue, alpha (0 to 255).
    markerColour = { 0, 182, 0, 160 },

    -- Size of a new stash when the panel or te_staff sends none: slots (1 to 500) and weight in
    -- grams (1000 to 1000000000). Existing stashes keep theirs. (panel)
    stash = {
        slots = 50,
        maxWeight = 100000,
    },

    -- Job types a faction ban keeps a character out of: "legal", "state", "crime". (panel)
    factionBanTypes = { "state", "crime" },

    -- App "Dienste" of te_apps (company directory, own jobs, boss menu); in te_apps set Services.resource = "te_jobs".
    services = {
        -- Default entries of the directory, job name -> entry. The card "Services app" of a job in the panel's
        -- job creator overrides show, call, message, place and blips per job, and label, logo, top, shop, menu and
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
        -- Duration suggested in the panel and in te_staff (1 to maxDays). (panel)
        defaultDays = 5,
        -- true = setting a ban also takes away a faction job the character has right now (online at
        -- once, offline at the next login): the character falls back to defaultJob. (panel)
        dismissOnSet = false,
    },
}
