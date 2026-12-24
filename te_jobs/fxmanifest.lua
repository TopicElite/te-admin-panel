fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_jobs'
description 'te_jobs - job creator: jobs, grades, stashes and cloakrooms, faction bans; edited in the game or from the TE Admin Panel'
author 'TopicElite'
version '1.2.0-rc.1'

-- te_bridge: framework (ESX, QBCore, Qbox) for jobs, grades and players, clothing menu, settings,
-- target script and inventory (stashes need one that has them, e.g. ox_inventory or qb-inventory).
dependencies {
    'te_bridge',
    'ox_lib',
    'oxmysql',
}
-- oldest te_bridge with every export this resource uses (te_bridge checks it at the start, docs/bridge-api.md#versions)
te_bridge_min '1.2.0'

files {
    'config*.lua',
    'web/index.html',
    'web/app.css',
    'web/*.js',
    'web/te-ui/*.css',
    'web/te-ui/*.js',
    'web/te-ui/fonts/*.woff2',
}

ui_page 'web/index.html'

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
    'client/admin_texts.lua',
    'client/admin.lua',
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
    -- Entries of the app "Dienste": job data over Config.services.directory (plain Lua).
    'server/directory.lua',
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
    -- Admin UI: rights (plain Lua), command, admin tools of te_bridge, callbacks.
    'server/admin/access.lua',
    'server/admin/api.lua',
}
