-- Texts in the game. Language from the setting `locale` ("en" or "de"); a missing key falls back to English.

local TEXTS = {
    en = {
        open_stash        = 'Open stash',
        open_cloakroom    = 'Open cloakroom',
        stash             = 'Stash',
        no_clothing       = 'No clothing script is set up.',
        faction_ban_set   = 'You may not join a faction until %s UTC.',
        faction_ban_off   = 'Your faction ban was lifted.',
        faction_ban_none  = 'You have no faction ban.',
        faction_ban_until = 'Faction ban until %s UTC.',
        faction_ban       = 'Faction ban',
        faction_ban_disabled  = 'There are no faction bans on this server.',
        faction_ban_dismissed = 'Your faction ban takes your job away: you are now %s.',
        faction_ban_hint      = 'keeps the character away from jobs of these types: %s',
        faction_ban_hint_none = 'no job type is set for faction bans',
        type_legal        = 'Legal',
        type_state        = 'State',
        type_crime        = 'Illegal',
        type_group_legal  = 'Companies',
        type_group_state  = 'State',
        type_group_crime  = 'Crime',
        hire_header       = 'Job offer',
        hire_text         = '%s wants to hire you at %s. Do you accept?',
        hire_done         = 'You now work at %s.',
        hire_declined     = '%s declined the offer.',
        bonus_got         = 'You got a bonus of $%d from %s.',
        ['command.factionban'] = 'factionban',
    },
    de = {
        open_stash        = 'Lager öffnen',
        open_cloakroom    = 'Umkleide öffnen',
        stash             = 'Lager',
        no_clothing       = 'Es ist kein Kleidungsskript eingerichtet.',
        faction_ban_set   = 'Du darfst bis %s UTC keiner Fraktion beitreten.',
        faction_ban_off   = 'Deine Fraktionssperre wurde aufgehoben.',
        faction_ban_none  = 'Du hast keine Fraktionssperre.',
        faction_ban_until = 'Fraktionssperre bis %s UTC.',
        faction_ban       = 'Fraktionssperre',
        faction_ban_disabled  = 'Auf diesem Server gibt es keine Fraktionssperren.',
        faction_ban_dismissed = 'Deine Fraktionssperre nimmt dir den Job: du bist jetzt %s.',
        faction_ban_hint      = 'hält den Charakter von Jobs dieser Typen fern: %s',
        faction_ban_hint_none = 'für Fraktionssperren ist kein Job-Typ eingestellt',
        type_legal        = 'Legal',
        type_state        = 'Staatlich',
        type_crime        = 'Illegal',
        type_group_legal  = 'Firmen',
        type_group_state  = 'Staat',
        type_group_crime  = 'Crime',
        hire_header       = 'Jobangebot',
        hire_text         = '%s möchte dich bei %s einstellen. Nimmst du an?',
        hire_done         = 'Du arbeitest jetzt bei %s.',
        hire_declined     = '%s hat das Angebot abgelehnt.',
        bonus_got         = 'Du hast einen Bonus von $%d von %s bekommen.',
        ['command.factionban'] = 'fraktionssperre',
    },
}

--- Text for `key` in the configured language, formatted with the extra arguments.
function L(key, ...)
    local lang = TEXTS[Config and Config.locale or 'en'] or TEXTS.en
    local text = lang[key] or TEXTS.en[key] or key
    if select('#', ...) > 0 then return text:format(...) end
    return text
end
