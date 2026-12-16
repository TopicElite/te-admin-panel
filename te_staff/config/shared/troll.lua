-- Catalog of the troll menu, the one source for server, client and NUI. Names come from the locales
-- (troll.effect.<id>, troll.group.<id>).

TrollGroups = {
    { id = 'visual', right = 'trollvisual' },
    { id = 'physical', right = 'trollphysical' },
    { id = 'control', right = 'trollcontrol' },
}

TrollEffects = {
    drunkvision   = { right = 'trollvisual',   group = 'visual',   default = 30, max = 120, slot = 'camera' },
    drugtrip      = { right = 'trollvisual',   group = 'visual',   default = 20, max = 60,  slot = 'camera' },
    earthquake    = { right = 'trollvisual',   group = 'visual',   default = 8,  max = 20,  slot = 'camera' },
    blackout      = { right = 'trollvisual',   group = 'visual',   default = 3,  max = 5 },
    noradar       = { right = 'trollvisual',   group = 'visual',   default = 30, max = 120 },
    selfinvisible = { right = 'trollvisual',   group = 'visual',   default = 15, max = 60 },
    phantoms      = { right = 'trollvisual',   group = 'visual',   default = 20, max = 60 },

    slap          = { right = 'trollphysical', group = 'physical', instant = true },
    ragdoll       = { right = 'trollphysical', group = 'physical', instant = true, foot = true },
    spin          = { right = 'trollphysical', group = 'physical', default = 3,  max = 3,  foot = true },
    launch        = { right = 'trollphysical', group = 'physical', instant = true, foot = true, up = 30.0 },
    launchmid     = { right = 'trollphysical', group = 'physical', instant = true, foot = true, up = 45.0 },
    launchhigh    = { right = 'trollphysical', group = 'physical', instant = true, foot = true, up = 60.0 },
    carkick       = { right = 'trollphysical', group = 'physical', instant = true },
    carhop        = { right = 'trollphysical', group = 'physical', instant = true, vehicle = 'driver' },
    stall         = { right = 'trollphysical', group = 'physical', default = 4,  max = 8,  vehicle = 'driver' },
    doors         = { right = 'trollphysical', group = 'physical', default = 8,  max = 20, vehicle = 'driver' },
    eject         = { right = 'trollphysical', group = 'physical', instant = true, vehicle = 'inside' },

    nomove        = { right = 'trollcontrol',  group = 'control',  default = 10, max = 30,  slot = 'move' },
    invertmove    = { right = 'trollcontrol',  group = 'control',  default = 15, max = 60,  slot = 'move' },
    invertsteer   = { right = 'trollcontrol',  group = 'control',  default = 15, max = 60,  slot = 'steer', vehicle = 'driver' },
    drunkdrive    = { right = 'trollcontrol',  group = 'control',  default = 15, max = 45,  slot = 'steer', vehicle = 'driver' },
    nosprintjump  = { right = 'trollcontrol', group = 'control',  default = 30, max = 120 },
    noshoot       = { right = 'trollcontrol',  group = 'control',  default = 15, max = 60 },
    noexit        = { right = 'trollcontrol', group = 'control',  default = 20, max = 60,  vehicle = 'inside' },
    icegrip       = { right = 'trollcontrol',  group = 'control',  default = 15, max = 60,  vehicle = 'driver' },
}

TrollOrder = {
    'drunkvision', 'drugtrip', 'earthquake', 'blackout', 'noradar', 'selfinvisible', 'phantoms',
    'slap', 'ragdoll', 'spin', 'launch', 'launchmid', 'launchhigh', 'carkick', 'carhop', 'stall', 'doors', 'eject',
    'nomove', 'invertmove', 'invertsteer', 'drunkdrive', 'nosprintjump', 'noshoot', 'noexit', 'icegrip',
}

function TrollEffectLabel(effect)
    return T('troll.effect.' .. effect)
end

function TrollGroupLabel(group)
    return T('troll.group.' .. group)
end
