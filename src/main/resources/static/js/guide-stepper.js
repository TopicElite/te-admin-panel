/* =============================================
   guide-stepper.js — setup guide (/settings/guide/<step>)
   On narrow screens the step bar scrolls sideways; on load the current step
   (aria-current="step") is moved into the middle of the visible part, so a later
   step is not hidden on the right. Only the bar scrolls, never the page.
   ============================================= */
(function () {
    function centre(bar) {
        const current = bar.querySelector('[aria-current="step"]');
        if (!current || bar.scrollWidth <= bar.clientWidth) return;
        // .guide-stepper is position: relative, so offsetLeft counts from the bar
        bar.scrollLeft = Math.max(0, current.offsetLeft - (bar.clientWidth - current.offsetWidth) / 2);
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('.guide-stepper').forEach(centre);
    });

    if (typeof module !== 'undefined') module.exports = { centre };
})();
