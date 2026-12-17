/* =============================================
   TE Admin Panel - Shared Utility Functions
   Loaded on every page via the layout.html scripts fragment.
   ============================================= */

/**
 * Escapes HTML special characters to prevent XSS.
 * Also escapes " and ' — so the output cannot break out of an attribute value
 * (title="…", value="…"). textContent/innerHTML alone leaves quotes in place.
 * Does not check URL schemes: in href/src `javascript:` stays dangerous, the caller has to block it.
 * @param {string} text
 * @returns {string}
 */
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML.replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

/**
 * Lets only http(s) addresses and relative paths through for href/src, with allowDataImage also
 * `data:image/…`. Everything else (`javascript:`, `data:text/html`, `vbscript:` …) becomes ''.
 * Does not replace escaping: still pass the result through escapeHtml().
 * @param {string} url
 * @param {boolean} [allowDataImage]
 * @returns {string}
 */
function safeUrl(url, allowDataImage) {
    const s = String(url == null ? '' : url).trim();
    if (!s) return '';
    if (allowDataImage && /^data:image\//i.test(s)) return s;
    try {
        const parsed = new URL(s, window.location.href);
        return parsed.protocol === 'http:' || parsed.protocol === 'https:' ? s : '';
    } catch (_) {
        return '';
    }
}

/**
 * Converts a Date into a datetime-local input string (YYYY-MM-DDTHH:MM).
 * @param {Date} date
 * @returns {string}
 */
function formatDatetimeLocal(date) {
    const pad = n => String(n).padStart(2, '0');
    return date.getFullYear() + '-'
        + pad(date.getMonth() + 1) + '-'
        + pad(date.getDate()) + 'T'
        + pad(date.getHours()) + ':'
        + pad(date.getMinutes());
}

/**
 * Closes a success/error banner with an animation.
 * Called by the delegated [data-close-banner] listener in modal.js.
 * @param {HTMLElement} button
 */
function closeBanner(button) {
    const banner = button.parentElement;
    banner.style.opacity = '0';
    banner.style.transform = 'translateY(-10px)';
    setTimeout(() => banner.remove(), 200);
}

/**
 * Form POST via fetch with the CSRF header — for AJAX endpoints without <form th:action>.
 * Expects the usual holder in the template:
 *   <div id="csrf-holder" th:data-token="${_csrf.token}" th:data-header="${_csrf.headerName}" style="display:none"></div>
 * @param {string} url
 * @param {Object} body  key-value pairs, URL-encoded
 * @returns {Promise<Response>}
 */
function tePost(url, body) {
    const holder = document.getElementById('csrf-holder');
    return fetch(url, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            [holder.dataset.header]: holder.dataset.token,
        },
        body: new URLSearchParams(body).toString(),
    });
}
