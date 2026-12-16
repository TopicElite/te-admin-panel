-- Helpers every server file of te_jobs uses. Loaded right after schema.lua.

TeJobs = TeJobs or {}

--- Text without surrounding whitespace, cut to `maxLen`; nil becomes ''.
function TeJobs.trim(v, maxLen)
    v = tostring(v or ''):gsub('^%s+', ''):gsub('%s+$', '')
    if maxLen and #v > maxLen then v = v:sub(1, maxLen) end
    return v
end

--- JSON text of a `data` column as table; {} for NULL or broken JSON.
function TeJobs.decodeTable(raw)
    local ok, data = pcall(json.decode, raw or '{}')
    return (ok and type(data) == 'table') and data or {}
end

--- Name of the actor for updated_by: { name, id } or text.
function TeJobs.actorId(actor)
    if type(actor) == 'table' then return tostring(actor.id or actor.name or 'unknown'):sub(1, 100) end
    return tostring(actor or 'unknown'):sub(1, 100)
end

--- Calls the te_bridge export `fn`; nil when te_bridge is not running or the call throws.
function TeJobs.bridge(fn, ...)
    local ok, result = pcall(function(...) return exports.te_bridge[fn](exports.te_bridge, ...) end, ...)
    if not ok then
        print(('^1[te_jobs] te_bridge:%s failed: %s^0'):format(fn, tostring(result)))
        return nil
    end
    return result
end

--- An export across resources returns only its first value: a refusal travels as { error = reason }.
function TeJobs.exported(fn)
    return function(...)
        local v, reason = fn(...)
        if v == nil or v == false then return { error = reason or 'bad_data' } end
        return v
    end
end
