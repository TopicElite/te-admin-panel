fx_version 'cerulean'
game 'gta5'
lua54 'yes'

name 'te_world'
description 'te_world - map blips, standing NPCs, elevators and population, edited live from the TE Admin Panel and te_staff'
author 'TopicElite'
version '1.1.0-SNAPSHOT'

-- te_bridge: job of a player (elevator access), character loaded, settings (loadConfig), interaction
-- points (target script or help text) and the elevator menu.
dependencies {
    'te_bridge',
    'ox_lib',
    'oxmysql',
}
-- oldest te_bridge with every export this resource uses (te_bridge checks it at the start, docs/bridge-api.md#versions)
te_bridge_min '1.0.0'

-- Settings: config.default.lua holds the defaults, config.lua next to it only what differs (read
-- through te_bridge, like te_staff). The clients need them for the texts.
files {
    'config*.lua',
}

shared_scripts {
    '@ox_lib/init.lua',
    'shared/config.lua',
    'shared/locale.lua',
    -- Settings the panel may change, marker colour and ride time (plain Lua, tested outside FiveM).
    'shared/rules.lua',
}

client_scripts {
    'client/main.lua',
    'client/blips.lua',
    'client/npcs.lua',
    'client/elevators.lua',
    'client/population.lua',
}

server_scripts {
    '@oxmysql/lib/MySQL.lua',
    '@te_bridge/imports/schema.lua',
    -- Settings from config.lua and the panel (te_world_settings); main.lua starts them after the schema.
    'server/settings.lua',
    'server/schema.lua',
    -- Checks of what the panel sends (plain Lua), rows of the database.
    'server/validate.lua',
    'server/store.lua',
    'server/main.lua',
    'server/exports.lua',
}
