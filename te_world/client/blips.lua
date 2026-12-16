-- Client: map blips. One record = one blip; a change removes the old blip and sets a new one.

local blips = {}   -- [id] = blip handle

local function remove(id)
    if blips[id] then RemoveBlip(blips[id]) blips[id] = nil end
end

World.on('blip', function(id, b)
    remove(id)
    if not b or not b.enabled then return end
    local blip = AddBlipForCoord(b.x + 0.0, b.y + 0.0, b.z + 0.0)
    SetBlipSprite(blip, b.sprite)
    SetBlipDisplay(blip, 4)
    SetBlipScale(blip, b.scale + 0.0)
    SetBlipColour(blip, b.colour)
    SetBlipAsShortRange(blip, b.shortRange ~= false)
    BeginTextCommandSetBlipName('STRING')
    AddTextComponentSubstringPlayerName(b.title ~= '' and b.title or ' ')
    EndTextCommandSetBlipName(blip)
    blips[id] = blip
end)
