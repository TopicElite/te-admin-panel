-- Dialogs that wait for the local player (client). Block the calling thread.
--   inputDialog(title, fields) → { value, … } in the order of the fields, nil when cancelled
--       fields = { { label, type? = "input" | "number" | "textarea", default?, min?, max?, required? } }
--   confirmDialog({ title, text }) → true when confirmed
-- Without a dialog script the fallback uses the GTA on-screen keyboard (one field after the other)
-- and a help text with E / Backspace for the confirmation.

Integrations.area("input", {
    side = "client",
    required = { "input", "confirm" },
    fallback = "native",
})

--- The cleaned-up fields, nil when there is none. Global for the tests.
function Input_cleanFields(fields)
    if type(fields) ~= "table" then return nil end
    local list = {}
    for _, f in ipairs(fields) do
        if type(f) == "table" and type(f.label) == "string" then
            local kind = (f.type == "number" or f.type == "textarea") and f.type or "input"
            list[#list + 1] = { label = f.label, type = kind, default = f.default, min = tonumber(f.min),
                max = tonumber(f.max), required = f.required == true }
        end
    end
    return #list > 0 and list or nil
end

Integrations.provide("input", {
    id = "te_hud",
    resources = { "te_hud" },
    priority = 10,
    input = function(title, fields) return exports.te_hud:InputDialog(title, fields) end,
    confirm = function(data) return exports.te_hud:ConfirmDialog(data) == true end,
})

Integrations.provide("input", {
    id = "ox_lib",
    resources = { "ox_lib" },
    input = function(title, fields)
        return exports.ox_lib:inputDialog(title, fields)
    end,
    confirm = function(data)
        return exports.ox_lib:alertDialog({ header = data.title, content = data.text, centered = true,
            cancel = true }) == "confirm"
    end,
})

-- ---- fallback: on-screen keyboard and help text ----

local function keyboard(field)
    local default = field.default ~= nil and tostring(field.default) or ""
    AddTextEntry("TE_BRIDGE_INPUT", field.label)
    DisplayOnscreenKeyboard(1, "TE_BRIDGE_INPUT", "", default, "", "", "", field.type == "textarea" and 255 or 64)
    while UpdateOnscreenKeyboard() == 0 do Wait(0) end
    if UpdateOnscreenKeyboard() ~= 1 then return nil, true end
    local text = GetOnscreenKeyboardResult()
    if field.type == "number" then
        local n = tonumber(text)
        if n and field.min and n < field.min then n = field.min end
        if n and field.max and n > field.max then n = field.max end
        return n, false
    end
    return text, false
end

Integrations.provide("input", {
    id = "native",
    input = function(_, fields)
        local values = {}
        for i, field in ipairs(fields) do
            local value, cancelled = keyboard(field)
            if cancelled or (field.required and (value == nil or value == "")) then return nil end
            values[i] = value
        end
        return values
    end,
    confirm = function(data)
        -- E answers this question and nothing else
        Prompt_claim("te_bridge", "confirm", nil, 100)
        local function answer(value)
            Prompt_release("te_bridge", "confirm")
            return value
        end
        while true do
            BeginTextCommandDisplayHelp("STRING")
            AddTextComponentSubstringPlayerName(("%s~n~~INPUT_PICKUP~ OK  ~INPUT_FRONTEND_CANCEL~ X")
                :format(data.text ~= "" and data.text or data.title))
            EndTextCommandDisplayHelp(0, false, false, -1)
            if IsControlJustReleased(0, 38) then return answer(true) end
            if IsControlJustReleased(0, 194) or IsControlJustReleased(0, 202) then return answer(false) end
            Wait(0)
        end
    end,
})

if not Integrations.IS_SERVER then
    exports("inputDialog", function(title, fields)
        fields = Input_cleanFields(fields)
        if not fields then return nil end
        local ok, values = Integrations.call("input", "input", type(title) == "string" and title or "", fields)
        return ok and type(values) == "table" and values or nil
    end)
    exports("confirmDialog", function(data)
        data = type(data) == "table" and data or {}
        local ok, confirmed = Integrations.call("input", "confirm", {
            title = type(data.title) == "string" and data.title or "",
            text = type(data.text) == "string" and data.text or "",
        })
        return ok and confirmed == true
    end)
end
