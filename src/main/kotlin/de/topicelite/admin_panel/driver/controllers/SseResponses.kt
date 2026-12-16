package de.topicelite.admin_panel.driver.controllers

import jakarta.servlet.http.HttpServletResponse

/**
 * For every SSE route. ⚠️ nginx buffers proxied answers (`proxy_buffering` is on) and passes the stream on only
 * in full blocks: small events would hang, the browser would see no progress, and Cloudflare cuts the line after
 * 100 s of silence.
 */
fun HttpServletResponse.disableProxyBuffering() {
    setHeader("X-Accel-Buffering", "no")
}
