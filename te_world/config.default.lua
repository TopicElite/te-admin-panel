-- Settings (defaults). Do not change this file: put what you change into config.lua next to it, same layout, only the
-- lines that differ (read through te_bridge, export loadConfig). Plain data, no functions. A key that
-- is not in this file is ignored with a warning; a list replaces the default list as a whole.
-- Blips, NPCs, elevators and the population values are not set here: they live in the database and
-- are edited in the game (command /world) or in the panel (FiveM → World).
--
-- The settings marked "panel" can also be changed in the game (/worldpopulation) or in the TE Admin Panel
-- (FiveM → World → Population). A value set there wins over this file and reaches the running server at once or
-- within a few seconds.

return {
    -- Language of the texts in the game: "en" or "de"
    locale = "en",

    -- Names of the chat commands (world, worldpopulation). Every command answers to its English name and to the name
    -- of the language. Here, keyed by the English name, a name of your own replaces the name of the language:
    -- { world = "x" }, per language { world = { de = "x" } }; false turns a command off; _english = false drops the
    -- English names. The ACE (command.<English name>) stays on the English name.
    commands = {},

    -- The editor is also an admin tool of te_bridge: /teadmin lists it, and te_staff shows it in its Staff Center while
    -- it runs. The ACE command.world always opens it. staffRight lets one more te_staff right count while te_staff
    -- runs: the name of an IC right or "*" for the panel's group with all IC rights; false = none. (te_staff itself
    -- already lets its right "World" open the editor.) Deleting always needs the ACE, the population its own
    -- ACE command.worldpopulation.
    staffRight = false,

    -- Distance in metres at which an NPC is spawned (and removed again further away)
    npcSpawnDistance = 120.0,

    -- Distance in metres at which the green marker of an elevator stop is drawn
    markerDistance = 12.0,

    -- Colour of the elevator marker: red, green, blue, alpha (0 to 255)
    markerColour = { 0, 182, 0, 140 },

    -- How long the screen stays black on an elevator ride, in milliseconds: base + per floor
    -- travelled. A passage (elevator with "direct") uses passageMs.
    elevatorRide = {
        baseMs = 300,
        perFloorMs = 500,
        passageMs = 150,
    },

    population = {
        -- true = te_world sets pedestrians, traffic, parked cars, scenario peds, boats, garbage trucks,
        -- random cops and the AI dispatch services to the stored values (/worldpopulation or panel).
        -- false = te_world leaves all of that alone (GTA, the framework or another script decides).
        -- An installation that ran te_world before this setting existed keeps it switched on: at the
        -- first start te_world stores "on" once as a panel value. (panel)
        enabled = false,
    },
}
