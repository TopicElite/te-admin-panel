/* =============================================
   WebUser View — Verfügbarkeit
   Konfiguration via #webuserConfig data-Attribute
   Tab-Navigation: switchViewTab ist im Template-Inline-Script definiert
   ============================================= */

const cfg        = document.getElementById('webuserConfig');
const _csrfToken  = cfg?.dataset.csrfToken  || '';
const _csrfHeader = cfg?.dataset.csrfHeader || 'X-CSRF-TOKEN';
const _webUserId  = cfg?.dataset.webUserId  || 0;

document.addEventListener('DOMContentLoaded', function () {
    const urlParams   = new URLSearchParams(window.location.search);
    const openSupport = urlParams.has('week')
        || urlParams.has('noPermissionForSupportRemark')
        || (urlParams.has('tab') && urlParams.get('tab') === 'support');

    if (openSupport && typeof switchViewTab === 'function') {
        const supportBtn = document.querySelector('.fivem-tabs .fivem-tab[data-view-tab="support"]');
        if (supportBtn) switchViewTab('support', supportBtn);
    }

    if (urlParams.get('tab') === 'ratings' && typeof switchViewTab === 'function') {
        const ratingsBtn = document.querySelector('.fivem-tabs .fivem-tab[data-view-tab="ratings"]');
        if (ratingsBtn) switchViewTab('ratings', ratingsBtn);
    }
});
