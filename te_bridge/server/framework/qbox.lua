-- Qbox adapter (qbx_core): the QBCore player object through the exports of qbx_core. No item
-- functions, Qbox keeps its items in ox_inventory.

QbFamily.create("qbox", "qbx_core", {
    getPlayer            = function(src) return exports.qbx_core:GetPlayer(src) end,
    getPlayerByCitizenId = function(id) return exports.qbx_core:GetPlayerByCitizenId(id) end,
    getPlayers           = function() return exports.qbx_core:GetQBPlayers() end,
    getJobs              = function() return exports.qbx_core:GetJobs() end,
    createUseableItem    = function(item, fn) exports.qbx_core:CreateUseableItem(item, fn) end,
    -- CreateJobs adds or replaces
    upsertJob            = function(jobName, job) return exports.qbx_core:CreateJobs({ [jobName] = job }) end,
    removeJob            = function(jobName) return exports.qbx_core:RemoveJob(jobName) end,
    gradeKey             = function(grade) return math.tointeger(grade) or grade end,
    groupsTable          = true,
})
