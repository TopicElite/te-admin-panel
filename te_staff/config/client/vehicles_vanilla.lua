-- Base list of vanilla vehicles (vehicle spawner, category "Import"). A model counts as VANILLA when it
--   1. is listed here (base game, NOT from a DLC pack), OR
--   2. is reported at runtime by GetNumDlcVehicles()/GetDlcVehicleModel(i) (Rockstar DLC, so new GTA updates need no
--      care of this list).
-- Everything else also lands in the category "Import" (vehicles.lua).
-- One model too many is harmless. A missing one puts an original vehicle under "Import" by mistake: add its spawn
-- name here. That mostly hits DLC vehicles WITHOUT a shop entry (mission, NPC, train and trailer models), the DLC
-- natives only know the packs' shop data. Lower case, as GetAllVehicleModels() gives them.

Config.VanillaBaseVehicles = {
    -- compacts / sedans / coupés
    'asea', 'asea2', 'asterope', 'blista', 'blista2', 'cogcabrio', 'dilettante', 'dilettante2',
    'emperor', 'emperor2', 'emperor3', 'exemplar', 'f620', 'felon', 'felon2', 'fugitive', 'ingot',
    'intruder', 'issi2', 'jackal', 'oracle', 'oracle2', 'panto', 'premier', 'prairie', 'primo',
    'regina', 'rhapsody', 'romero', 'schafter2', 'sentinel', 'sentinel2', 'stanier', 'stratum',
    'stretch', 'superd', 'surge', 'tailgater', 'washington', 'windsor', 'zion', 'zion2',

    -- sport / super / classics
    'adder', 'banshee', 'bullet', 'buffalo', 'buffalo2', 'carbonizzare', 'cheetah', 'comet2',
    'coquette', 'coquette2', 'elegy2', 'entityxf', 'feltzer2', 'fusilade', 'futo', 'infernus',
    'jb700', 'khamelion', 'manana', 'monroe', 'ninef', 'ninef2', 'peyote', 'penumbra', 'pigalle',
    'rapidgt', 'rapidgt2', 'schwarzer', 'stinger', 'stingergt', 'sultan', 'surano', 'tornado',
    'tornado2', 'tornado3', 'tornado4', 'vacca', 'voltic', 'ztype', 'btype', 'turismor', 'zentorno',
    'massacro', 'massacro2', 'jester', 'jester2', 'alpha', 'huntley',

    -- Muscle
    'blade', 'buccaneer', 'dominator', 'dukes', 'dukes2', 'gauntlet', 'hotknife', 'phoenix',
    'picador', 'ratloader', 'ratloader2', 'ruiner', 'sabregt', 'slamvan', 'slamvan2', 'stalion',
    'stalion2', 'vigero', 'voodoo2', 'virgo',

    -- SUV / off-road / pick-ups
    'baller', 'baller2', 'bfinjection', 'bifta', 'bjxl', 'blazer', 'blazer2', 'blazer3', 'bodhi2',
    'cavalcade', 'cavalcade2', 'dloader', 'dubsta', 'dubsta2', 'dubsta3', 'dune', 'dune2', 'fq2',
    'granger', 'gresley', 'habanero', 'huntley', 'kalahari', 'landstalker', 'marshall', 'mesa',
    'mesa2', 'mesa3', 'monster', 'patriot', 'radi', 'rancherxl', 'rancherxl2', 'rebel', 'rebel2',
    'rocoto', 'sadler', 'sadler2', 'sandking', 'sandking2', 'seminole', 'serrano', 'xls',

    -- vans / buses / transporters
    'bison', 'bison2', 'bison3', 'bobcatxl', 'boxville', 'boxville2', 'boxville3', 'boxville4',
    'burrito', 'burrito2', 'burrito3', 'burrito4', 'burrito5', 'bus', 'camper', 'coach',
    'gburrito', 'gburrito2', 'journey', 'minivan', 'paradise', 'pony', 'pony2', 'rentalbus',
    'rumpo', 'rumpo2', 'speedo', 'speedo2', 'surfer', 'surfer2', 'taco', 'tourbus', 'youga',
    'pbus', 'airbus', 'trash', 'trash2',

    -- industrial / utility / service
    'airtug', 'benson', 'biff', 'bulldozer', 'caddy', 'caddy2', 'cutter', 'dump', 'docktug',
    'flatbed', 'forklift', 'handler', 'hauler', 'mixer', 'mixer2', 'mower', 'mule', 'mule2',
    'mule3', 'packer', 'phantom', 'pounder', 'ripley', 'rubble', 'scrap', 'stockade', 'stockade3',
    'tiptruck', 'tiptruck2', 'towtruck', 'towtruck2', 'tractor', 'tractor2', 'tractor3',
    'utillitruck', 'utillitruck2', 'utillitruck3', 'taxi',

    -- trailers
    'armytanker', 'armytrailer', 'armytrailer2', 'baletrailer', 'boattrailer', 'docktrailer',
    'freighttrailer', 'graintrailer', 'proptrailer', 'raketrailer', 'tanker', 'tanker2',
    'tr2', 'tr3', 'tr4', 'trailerlogs', 'trailers', 'trailers2', 'trailers3', 'trailersmall',
    'trflat', 'tvtrailer',

    -- trains / cable car
    'cablecar', 'freight', 'freightcar', 'freightcont1', 'freightcont2', 'freightgrain',
    'metrotrain', 'tankercar',

    -- emergency / military
    'ambulance', 'barracks', 'barracks2', 'barracks3', 'crusader', 'fbi', 'fbi2', 'firetruk',
    'lguard', 'pranger', 'police', 'police2', 'police3', 'police4', 'policeb', 'policeold1',
    'policeold2', 'policet', 'polmav', 'riot', 'rhino', 'sheriff', 'sheriff2', 'pbus2',

    -- motorcycles / bicycles
    'akuma', 'bagger', 'bati', 'bati2', 'bmx', 'carbonrs', 'cruiser', 'daemon', 'double',
    'enduro', 'faggio2', 'fixter', 'hexer', 'innovation', 'lectro', 'nemesis', 'pcj', 'ruffian',
    'sanchez', 'sanchez2', 'scorcher', 'sovereign', 'thrust', 'tribike', 'tribike2', 'tribike3',
    'vader', 'hakuchou', 'vindicator',

    -- helicopters
    'annihilator', 'buzzard', 'buzzard2', 'cargobob', 'cargobob2', 'cargobob3', 'cargobob4',
    'frogger', 'frogger2', 'maverick', 'skylift', 'swift', 'swift2', 'savage', 'valkyrie',

    -- planes / blimps
    'besra', 'blimp', 'blimp2', 'cargoplane', 'cuban800', 'dodo', 'duster', 'hydra', 'jet',
    'lazer', 'luxor', 'luxor2', 'mammatus', 'miljet', 'shamal', 'stunt', 'titan', 'velum',
    'velum2', 'vestra',

    -- boats
    'dinghy', 'dinghy2', 'dinghy3', 'jetmax', 'marquis', 'predator', 'seashark', 'seashark2',
    'seashark3', 'speeder', 'squalo', 'submersible', 'submersible2', 'suntrap', 'toro', 'tropic',
    'tropic2',
}
