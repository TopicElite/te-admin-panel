-- Theme of the in-game UI: the panel's values (GET /api/fivem/server/ui-theme, only the fields set there) and
-- Config.ui merged by UiTheme.merge (shared/uitheme.lua) and published as the replicated
-- GlobalState.teUiTheme. Resources read it with TE.uiTheme() / TE.onUiTheme() (imports/lib.lua). The same answer
-- carries the interaction style (field interaction > Config.interaction), published as GlobalState.teInteraction.
-- The panel pushes a change to the route /v1/ui/theme (server/routes/bridge.lua), which fetches again.

UiThemeSync = {}

local STATE_KEY = "teUiTheme"
local MODE_KEY = "teInteraction"
-- Safety net only: a change in the panel arrives as a push; this catches a push that got lost.
local REFRESH_MS = 10 * 60 * 1000

local panelValues = {}     -- last answer of the panel; kept when a fetch fails
local warned = {}          -- warnings already printed, each once

local function publish()
    local theme, warnings = UiTheme.merge(panelValues, Config.ui)
    for _, line in ipairs(warnings) do
        if not warned[line] then
            warned[line] = true
            print(("^3[te_bridge] %s^0"):format(line))
        end
    end
    -- The interaction style rides on the same fetch and push (panel tab Game UI), but is no theme field: the
    -- target area of te_bridge reads it, not the NUI of the resources.
    local mode, modeWarnings = Target_mode(panelValues.interaction, Config.interaction)
    for _, line in ipairs(modeWarnings) do
        if not warned[line] then
            warned[line] = true
            print(("^3[te_bridge] %s^0"):format(line))
        end
    end
    if GlobalState[MODE_KEY] ~= mode then
        GlobalState:set(MODE_KEY, mode, true)
        debugPrint("interaction published: %s", mode)
    end
    if UiTheme.equal(GlobalState[STATE_KEY], theme) then return end
    GlobalState:set(STATE_KEY, theme, true)
    debugPrint("UI theme published: accent %s, font %s, surface %s", theme.accent, theme.font, theme.surface)
end

--- Fetches the panel's values (without a bridge key: none) and publishes the merged theme.
function UiThemeSync.refresh()
    if (Config.Key or "") == "" then
        panelValues = {}
        return publish()
    end
    Panel.request("GET", "/api/fivem/server/ui-theme", nil, function(status, data)
        if status == Panel.MODULE_OFF then
            panelValues = {}
        elseif status == 200 and data then
            panelValues = data
        else
            Panel.failed("fetchUiTheme", status, debugPrint)
        end
        publish()
    end)
end

-- Publish Config.ui at once, so resources never wait for the panel; then the loop with the panel's values.
Citizen.CreateThread(function()
    publish()
    while true do
        UiThemeSync.refresh()
        Wait(REFRESH_MS)
    end
end)
