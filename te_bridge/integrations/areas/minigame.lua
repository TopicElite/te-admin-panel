-- Minigames (client), drawn by a HUD script. The calling resource deals a round on its server and checks
-- the result there; the bridge only hands it to the script that draws it.
--   playMinigame(round, options) -> { won = bool, score = number, why = reason }   (waits, use a thread)
--     round   = { id, game, setup } as the caller's server dealt it
--     options = { title?, anchor? = vector3, leash? = metres }   the game ends when the player walks away
--   stopMinigame(why)   ends a running game
-- Without a script for minigames playMinigame returns { won = false, score = 0, why = "silent" } at once, so
-- the caller can tell the player that the server has no minigames.

Integrations.area("minigame", {
    side = "client",
    required = { "play", "stop" },
})

local TE_HUD = "te_hud"

Integrations.provide("minigame", {
    id = "te_hud",
    resources = { TE_HUD },
    play = function(round, options) return exports[TE_HUD]:PlayGame(round, options) end,
    stop = function(why) exports[TE_HUD]:StopGame(why) end,
})

local SILENT = { won = false, score = 0, why = "silent" }

--- The result as the caller gets it. Global for the tests.
function Minigame_cleanResult(result)
    if type(result) ~= "table" then return SILENT end
    return { won = result.won == true, score = tonumber(result.score) or 0, why = result.why }
end

if not Integrations.IS_SERVER then
    exports("playMinigame", function(round, options)
        if type(round) ~= "table" then return SILENT end
        local ok, result = Integrations.call("minigame", "play", round, type(options) == "table" and options or {})
        if not ok then return SILENT end
        return Minigame_cleanResult(result)
    end)

    exports("stopMinigame", function(why)
        return (Integrations.call("minigame", "stop", why))
    end)
end
