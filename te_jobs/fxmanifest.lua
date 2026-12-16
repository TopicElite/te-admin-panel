fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_jobs'
description 'te_jobs - job creator: jobs, grades, stashes and cloakrooms, faction bans; edited from the TE Admin Panel and te_staff'
author 'TopicElite'
version '0.1.0'

-- te_bridge: framework (ESX, QBCore, Qbox) for jobs, grades and players, clothing menu, settings,
-- target script and inventory (stashes need one that has them, e.g. ox_inventory or qb-inventory).
dependencies {
    'te_bridge',
    'ox_lib',
    'oxmysql',
}

files {
    'config*.lua',
}

shared_scripts {
    -- TE.command and friends of te_bridge (commands with an English name and one per language)
    '@te_bridge/imports/lib.lua',
    '@ox_lib/init.lua',
    'shared/config.lua',
    'shared/locale.lua',
}

client_scripts {
    'client/points.lua',
    'client/services.lua',
}

server_scripts {
    '@oxmysql/lib/MySQL.lua',
    '@te_bridge/imports/schema.lua',
    -- First: creates the tables, the other files wait for it (TeJobs.AwaitSchema).
    'server/schema.lua',
    'server/support.lua',
    -- Game rules: plain checks (rules.lua), values from config.lua and the panel (settings.lua).
    'server/rules.lua',
    'server/settings.lua',
    -- Jobs: grade checks (plain Lua), cache and framework, exports.
    'server/jobs/grades.lua',
    'server/jobs/store.lua',
    'server/jobs/exports.lua',
    'server/points.lua',
    -- Cooled stashes: perishable items keep while they lie in it (inventory with item hooks).
    'server/cooled.lua',
    'server/factionban.lua',
    -- App "Dienste" of te_apps: directory, own jobs, boss menu.
    'server/services.lua',
}
