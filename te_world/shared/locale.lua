-- Texts in the game. Language from the setting `locale` ("en" or "de"); a missing key falls back to English.

local TEXTS = {
    en = {
        elevator          = 'Elevator',
        passage           = 'Passage',
        floor             = 'Floor %d',
        you_are_here      = 'You are here',
        no_access         = 'No access',
    },
    de = {
        elevator          = 'Fahrstuhl',
        passage           = 'Durchgang',
        floor             = 'Etage %d',
        you_are_here      = 'Du bist hier',
        no_access         = 'Kein Zugang',
    },
}

--- Text for `key` in the configured language, formatted with the extra arguments.
function L(key, ...)
    local lang = TEXTS[Config and Config.locale or 'en'] or TEXTS.en
    local text = lang[key] or TEXTS.en[key] or key
    if select('#', ...) > 0 then return text:format(...) end
    return text
end
