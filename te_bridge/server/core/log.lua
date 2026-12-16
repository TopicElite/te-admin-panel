function debugPrint(fmt, ...)
    if Config.Debug then print(("^5[te_bridge] DEBUG: " .. fmt .. "^0"):format(...)) end
end

function consolePrint(fmt, ...)
    print(("^2[te_bridge] " .. fmt .. "^0"):format(...))
end

function errorPrint(fmt, ...)
    print(("^1[te_bridge] ERROR: " .. fmt .. "^0"):format(...))
end
