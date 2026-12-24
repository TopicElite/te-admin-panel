fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_world'
description 'te_world - map blips, standing NPCs, elevators and population, edited live in the game or from the TE Admin Panel'
author 'TopicElite'
version '1.2.0-rc.1'

-- te_bridge: job of a player (elevator access), character loaded, settings (loadConfig), interaction
-- points (target script or help text), the elevator menu, commands, admin tools and the UI theme.
dependencies {
    'te_bridge',
    'ox_lib',
    'oxmysql',
}
-- oldest te_bridge with every export this resource uses (te_bridge checks it at the start, docs/bridge-api.md#versions)
te_bridge_min '1.2.0'

-- Settings: config.default.lua holds the defaults, config.lua next to it only what differs (read
-- through te_bridge, like te_staff). The clients need them for the texts.
files {
    'config*.lua',
    'locales/*.json',
    'web/index.html',
    'web/*.css',
    'web/*.js',
    'web/blip-sprites.png',
    'web/te-ui/*.css',
    'web/te-ui/*.js',
    'web/te-ui/fonts/*.woff2',
}

-- Editor in the game (commands world and worldpopulation, admin tools of te_bridge)
ui_page 'web/index.html'

shared_scripts {
    '@ox_lib/init.lua',
    '@te_bridge/imports/lib.lua',
    'shared/config.lua',
    -- Settings the panel may change, marker colour and ride time (plain Lua, tested outside FiveM).
    'shared/rules.lua',
}

client_scripts {
    'client/main.lua',
    'client/blips.lua',
    'client/npcs.lua',
    'client/elevators.lua',
    'client/population.lua',
    'client/admin.lua',
}

server_scripts {
    '@oxmysql/lib/MySQL.lua',
    '@te_bridge/imports/schema.lua',
    -- Settings from config.lua and the panel (te_world_settings); main.lua starts them after the schema.
    'server/settings.lua',
    'server/schema.lua',
    -- Checks of what the panel and the editor send (plain Lua), rows of the database.
    'server/validate.lua',
    'server/store.lua',
    'server/main.lua',
    'server/exports.lua',
    -- Editor in the game: rights and callbacks over the write paths of exports.lua.
    'server/admin.lua',
}
