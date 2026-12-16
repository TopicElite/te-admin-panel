/* =============================================
   TE Admin Panel - Shared Utility Functions
   Geladen auf allen Seiten via layout.html scripts-Fragment.
   ============================================= */

/**
 * Escaped HTML-Sonderzeichen zur Verhinderung von XSS.
 * Maskiert auch " und ' — die Ausgabe kann damit nicht aus einem Attributwert ausbrechen
 * (title="…", value="…"). textContent/innerHTML allein lässt Anführungszeichen stehen.
 * Prüft kein URL-Schema: in href/src bleibt `javascript:` gefährlich, das muss der Aufrufer sperren.
 * @param {string} text
 * @returns {string}
 */
function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML.replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

/**
 * Lässt für href/src nur http(s)-Adressen und relative Pfade durch, mit allowDataImage auch
 * `data:image/…`. Alles andere (`javascript:`, `data:text/html`, `vbscript:` …) wird zu ''.
 * Ersetzt das Escaping nicht: das Ergebnis trotzdem durch escapeHtml() schicken.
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
 * Konvertiert ein Date-Objekt in einen datetime-local Input-String (YYYY-MM-DDTHH:MM).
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
 * Schließt ein Success/Error-Banner mit Animation.
 * Wird via onclick="closeBanner(this)" in Templates aufgerufen.
 * @param {HTMLElement} button
 */
function closeBanner(button) {
    const banner = button.parentElement;
    banner.style.opacity = '0';
    banner.style.transform = 'translateY(-10px)';
    setTimeout(() => banner.remove(), 200);
}

/**
 * Form-POST per fetch mit CSRF-Header — für AJAX-Endpoints ohne <form th:action>.
 * Erwartet im Template den üblichen Holder:
 *   <div id="csrf-holder" th:data-token="${_csrf.token}" th:data-header="${_csrf.headerName}" style="display:none"></div>
 * @param {string} url
 * @param {Object} body  Key-Value-Paare, werden URL-encodiert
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
