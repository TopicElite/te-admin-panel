-- Clothing slots: slot name → ped component (SetPedComponentVariation) or prop (SetPedPropIndex). The duty outfit
-- itself is the setting dutyOutfits (config/config.default.lua, config.lua) and comes from the server.

Config = Config or {}

Config.ClothesMap = {
    jacket           = { type = 'comp', id = 11 },
    shirt            = { type = 'comp', id = 8  },
    arms             = { type = 'comp', id = 3  },
    legs             = { type = 'comp', id = 4  },
    shoes            = { type = 'comp', id = 6  },
    hair             = { type = 'comp', id = 2  },
    mask             = { type = 'comp', id = 1  },
    chain            = { type = 'comp', id = 7  },
    decals           = { type = 'comp', id = 10 },
    bulletproof_vest = { type = 'comp', id = 9  },
    helmet           = { type = 'prop', id = 0  },
    glasses          = { type = 'prop', id = 1  },
    watches          = { type = 'prop', id = 6  },
    bracelets        = { type = 'prop', id = 7  },
}
