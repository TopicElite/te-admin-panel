-- Vehicle list of the vehicle spawner. Categories follow the GTA V vehicle classes; their names come from the locales
-- (vehicles.category.<id>). The NUI splits the list into two rows of filter buttons ("all" first, ★ second), the
-- first row gets the bigger half; classic→muscle, sedan→coupe, utility→commercial are matched by the filter in the
-- NUI (no button of their own).
-- `import` is NO vehicle class but an extra filter: an import vehicle keeps its class category and also carries
-- import = true (_buildVehicleList). Hence it stands first next to "all": both are meta filters, and the team looks for
-- the server's own vehicles most often.
Config.VehicleCategories = {
    { id = 'import' },  -- extra filter by import = true
    { id = 'super' },
    { id = 'sport' },
    { id = 'muscle' },  -- also matches 'classic'
    { id = 'coupe' },  -- also matches 'sedan'
    { id = 'compact' },
    { id = 'suv' },
    { id = 'offroad' },
    { id = 'van' },
    { id = 'commercial' },  -- also matches 'utility'
    { id = 'military' },
    { id = 'emergency' },
    { id = 'bike' },
    { id = 'heli' },
    { id = 'plane' },
    { id = 'boat' },
    { id = 'custom' },
}

-- GTA vehicle class (0–22) → category
local CLASS_MAP = {
    [0]  = 'compact',
    [1]  = 'coupe',      -- Sedans
    [2]  = 'suv',
    [3]  = 'coupe',
    [4]  = 'muscle',
    [5]  = 'muscle',     -- Sports Classics
    [6]  = 'sport',
    [7]  = 'super',
    [8]  = 'bike',
    [9]  = 'offroad',
    [10] = 'commercial', -- Industrial
    [11] = 'commercial', -- Utility
    [12] = 'van',
    [13] = 'bike',       -- Cycles
    [14] = 'boat',
    [15] = 'heli',
    [16] = 'plane',
    [17] = 'custom',     -- Service
    [18] = 'emergency',
    [19] = 'military',
    [20] = 'commercial',
    [21] = 'custom',     -- Trains
    [22] = 'custom',     -- Open Wheel
}

Config.Vehicles = {}

-- Hashes as unsigned 32 bit: GetHashKey and GetDlcVehicleModel give negative integers for some values, the same hash
-- would otherwise differ.
local function _u32(hash)
    return (tonumber(hash) or 0) & 0xFFFFFFFF
end

--- Hash set of every vanilla model: the static base list (base game) + Rockstar DLC at runtime.
--- ⚠️ The DLC natives read the shop data of the DLC packs; streamed addons normally put nothing there and stay out.
local function _buildVanillaSet()
    local set = {}
    for _, name in ipairs(Config.VanillaBaseVehicles or {}) do
        set[_u32(GetHashKey(name))] = true
    end
    local okNum, numDlc = pcall(GetNumDlcVehicles)
    local dlcCount = 0
    if okNum and type(numDlc) == 'number' then
        for i = 0, numDlc - 1 do
            local okModel, hash = pcall(GetDlcVehicleModel, i)
            if okModel and hash and hash ~= 0 then
                set[_u32(hash)] = true
                dlcCount = dlcCount + 1
            end
        end
    else
        logger.warn('vehicles: GetNumDlcVehicles not available, import detection only by the base list')
    end
    return set, dlcCount
end

local function _buildVehicleList()
    local vanilla, dlcCount = _buildVanillaSet()
    local models  = GetAllVehicleModels()
    local list    = {}
    local imports = 0
    for _, model in ipairs(models) do
        local displayKey = GetDisplayNameFromVehicleModel(model)
        if displayKey and displayKey ~= 'NONE' then
            local label    = GetLabelText(displayKey)
            if not label or label == '' or label == 'NULL' then label = model end
            local hash     = GetHashKey(model)
            local class    = GetVehicleClassFromName(hash)
            local category = CLASS_MAP[class] or 'custom'
            -- import besides the class category: search and class filter stay as they are
            local isImport = not vanilla[_u32(hash)]
            if isImport then imports = imports + 1 end
            list[#list + 1] = { model = model, label = label, category = category, import = isImport }
        end
    end
    table.sort(list, function(a, b) return a.label:lower() < b.label:lower() end)
    Config.Vehicles = list
    logger.info('vehicles: %d vehicles loaded, %d of them import (%d DLC models found)',
        #list, imports, dlcCount)
end

-- wait until the session started and every resource has loaded
Citizen.CreateThread(function()
    while not NetworkIsSessionStarted() do
        Citizen.Wait(1000)
    end
    Citizen.Wait(3000)
    _buildVehicleList()
end)
