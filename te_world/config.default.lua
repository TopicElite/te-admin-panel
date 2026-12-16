-- Settings (defaults). Do not change this file: put what you change into config.lua next to it, same layout, only the
-- lines that differ (read through te_bridge, export loadConfig). Plain data, no functions. A key that
-- is not in this file is ignored with a warning; a list replaces the default list as a whole.
-- Blips, NPCs, elevators and the population values are not set here: they live in the database and
-- are edited in the panel (FiveM → World) or in te_staff (tab "World").
--
-- The settings marked "panel" can also be changed in the TE Admin Panel (FiveM → World → Population).
-- A value set there wins over this file and reaches the running server within 10 seconds.

return {
    -- Language of the texts in the game: "en" or "de"
    locale = "en",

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
        -- random cops and the AI dispatch services to the values from the panel.
        -- false = te_world leaves all of that alone (GTA, the framework or another script decides).
        -- An installation that ran te_world before this setting existed keeps it switched on: at the
        -- first start te_world stores "on" once as a panel value. (panel)
        enabled = false,
    },
}
