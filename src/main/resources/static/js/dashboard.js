/* =============================================
   Dashboard — stats cards + SSE live counter
   Configured via the data attributes of #dashboardConfig
   ============================================= */

function addLiveBadge(card) {
    // Do NOT tie this to the heading level. The level is structure (exactly one
    // <h1> per page, everything below <h2>) and may change: with a single level
    // in the selector querySelector returns null, the next line throws, and
    // since this call sits inside the await handler EVERY card after it stays
    // on "loading".
    const heading = card.querySelector('.card-content :is(h1, h2, h3, h4)');
    // And if there is none after all: a missing heading may cost one card,
    // not the page.
    if (!heading) { return; }

    const badge = document.createElement('span');
    badge.className = 'live-badge';
    badge.innerHTML = '<span class="live-dot"></span>LIVE';
    // A class instead of inline styles: an inline `display` beats every rule
    // and cannot be corrected from outside.
    heading.classList.add('has-live-badge');
    heading.appendChild(badge);
}

document.addEventListener('DOMContentLoaded', async function () {
    const cfg                = document.getElementById('dashboardConfig');
    const canViewUser        = cfg?.dataset.canViewUser === 'true';
    const canChangeObsAnalyse = cfg?.dataset.canChangeObservationAnalyse === 'true';
    const canWhitelist       = cfg?.dataset.canWhitelist === 'true';
    const canManageDeploy    = cfg?.dataset.canManageDeploy === 'true';

    const fetchPromises = [];
    if (canWhitelist) {
        fetchPromises.push(fetch('/api/dashboard/counts/immigration').then(r => r.json()));
    }
    if (canViewUser) {
        fetchPromises.push(fetch('/api/dashboard/counts/online').then(r => r.json()));
        fetchPromises.push(fetch('/api/dashboard/counts/multipleids').then(r => r.json()));
        fetchPromises.push(fetch('/api/dashboard/counts/sharedids').then(r => r.json()));
        fetchPromises.push(fetch('/api/dashboard/counts/observation').then(r => r.json()));
    }
    if (canChangeObsAnalyse) {
        fetchPromises.push(fetch('/api/dashboard/counts/observationanalyse').then(r => r.json()));
    }
    if (canManageDeploy) {
        fetchPromises.push(fetch('/api/dashboard/counts/deploy').then(r => r.json()));
    }

    const results = await Promise.allSettled(fetchPromises);
    let idx = 0;

    // ── Row 1: immigration cards (live, 30s polling) ──
    if (canWhitelist) {
        const immigrationRes  = results[idx++];
        const waitingCard  = document.getElementById('immigrationWaitingCard');
        const waitingCount = document.getElementById('immigrationWaitingCount');
        const dutyCard     = document.getElementById('immigrationDutyCard');
        const dutyCount    = document.getElementById('immigrationDutyCount');

        function applyImmigrationData(immigration, duty) {
            waitingCount.textContent = immigration;
            if (immigration === 0) {
                waitingCard.className = waitingCard.className.replace(/\b(info|warning|success)\b/g, '').trim() + ' success';
                waitingCard.querySelector('.card-icon').innerHTML = '&#10003;';
                waitingCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.immigration-waiting.none');
            } else {
                waitingCard.className = waitingCard.className.replace(/\b(info|warning|success)\b/g, '').trim() + ' warning';
                waitingCard.querySelector('.card-icon').innerHTML = '&#9992;';
                waitingCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.immigration-waiting.some');
            }

            dutyCount.textContent = duty;
            if (duty === 0) {
                dutyCard.className = dutyCard.className.replace(/\b(info|warning|success)\b/g, '').trim() + ' warning';
                dutyCard.querySelector('.card-icon').innerHTML = '&#9888;';
                dutyCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.immigration-duty.none');
            } else {
                dutyCard.className = dutyCard.className.replace(/\b(info|warning|success)\b/g, '').trim() + ' success';
                dutyCard.querySelector('.card-icon').innerHTML = '&#128101;';
                dutyCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.immigration-duty.some');
            }
        }

        if (immigrationRes.status === 'fulfilled') {
            applyImmigrationData(immigrationRes.value.immigration, immigrationRes.value.duty);
        } else {
            waitingCount.textContent = '?';
            dutyCount.textContent = '?';
        }
        waitingCard.classList.remove('loading');
        dutyCard.classList.remove('loading');
        addLiveBadge(waitingCard);
        addLiveBadge(dutyCard);

        setInterval(() => {
            fetch('/api/dashboard/counts/immigration')
                .then(r => r.ok ? r.json() : null)
                .then(data => { if (data) applyImmigrationData(data.immigration, data.duty); })
                .catch(() => {});
        }, 30000);
    }

    // ── Row 1: duty mode (IC menu, live, 30s polling) ──
    // Own request outside `results` so the indices of the other cards stay the same.
    // Separate from the immigration service: this is the duty switch in the IC menu (te_staff).
    if (canViewUser) {
        const staffCard  = document.getElementById('staffDutyCard');
        const staffCount = document.getElementById('staffDutyCount');

        function applyStaffDuty(data) {
            staffCount.textContent = data.duty;
            const names = data.dutyStaff || [];
            staffCard.title = names.length ? names.join(', ') : '';
            staffCard.className = staffCard.className.replace(/\b(info|warning|success)\b/g, '').trim() + (data.duty === 0 ? ' info' : ' success');
            staffCard.querySelector('.card-content p').textContent = data.duty === 0
                ? TEI18n.t('js.dashboard.staff-duty.none')
                : (names.length <= 3 ? names.join(', ') : names.slice(0, 3).join(', ') + ' +' + (names.length - 3));
        }

        function loadStaffDuty() {
            return fetch('/api/dashboard/counts/staffduty')
                .then(r => r.ok ? r.json() : null)
                .then(data => { if (data) applyStaffDuty(data); else staffCount.textContent = '?'; })
                .catch(() => { staffCount.textContent = '?'; });
        }

        loadStaffDuty().finally(() => {
            staffCard.classList.remove('loading');
            addLiveBadge(staffCard);
        });
        setInterval(loadStaffDuty, 30000);
    }

    // ── Row 1: Online Players (SSE live) ──
    if (canViewUser) {
        const onlineCard  = document.getElementById('onlinePlayersCard');
        const onlineCount = document.getElementById('onlinePlayersCount');
        const onlineRes   = results[idx++];
        onlineCount.textContent = onlineRes.status === 'fulfilled' ? onlineRes.value.count : '?';
        onlineCard.classList.remove('loading');
        addLiveBadge(onlineCard);

        let eventSource = null;
        function connectSse() {
            if (eventSource) eventSource.close();
            eventSource = new EventSource('/api/dashboard/sse/online');
            eventSource.addEventListener('online-count', e => {
                onlineCount.textContent = e.data;
            });
        }
        connectSse();
        document.addEventListener('visibilitychange', () => {
            if (document.hidden) {
                eventSource?.close();
                eventSource = null;
            } else {
                connectSse();
            }
        });

        // ── Row 3: Multiple IDs ──
        const multipleCard  = document.getElementById('multipleIdsCard');
        const multipleCount = document.getElementById('multipleIdsCount');
        const multipleRes   = results[idx++];
        if (multipleRes.status === 'fulfilled') {
            const count = multipleRes.value.count;
            multipleCount.textContent = count;
            if (count === 0) {
                multipleCard.classList.replace('warning', 'success');
                multipleCard.querySelector('.card-icon').innerHTML = '&#10003;';
                multipleCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.multiple-ids.none');
            }
        } else {
            multipleCount.textContent = '?';
        }
        multipleCard.classList.remove('loading');

        // ── Row 3: Shared IDs ──
        const sharedCard  = document.getElementById('sharedIdsCard');
        const sharedCount = document.getElementById('sharedIdsCount');
        const sharedRes   = results[idx++];
        if (sharedRes.status === 'fulfilled') {
            const count = sharedRes.value.count;
            sharedCount.textContent = count;
            if (count === 0) {
                sharedCard.classList.replace('danger', 'success');
                sharedCard.querySelector('.card-icon').innerHTML = '&#10003;';
                sharedCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.shared-ids.none');
            }
        } else {
            sharedCount.textContent = '?';
        }
        sharedCard.classList.remove('loading');

        // ── Row 2: Observation ──
        const obsCard  = document.getElementById('observationCard');
        const obsCount = document.getElementById('observationCount');
        const obsRes   = results[idx++];
        if (obsRes.status === 'fulfilled') {
            const count = obsRes.value.count;
            obsCount.textContent = count;
            if (count === 0) {
                obsCard.classList.replace('observation', 'success');
                obsCard.querySelector('.card-icon').innerHTML = '&#10003;';
                obsCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.observation.none');
            }
        } else {
            obsCount.textContent = '?';
        }
        obsCard.classList.remove('loading');
    }

    // ── Row 2: Observation Analyse ──
    if (canChangeObsAnalyse) {
        const obsACard  = document.getElementById('observationAnalyseCard');
        const obsACount = document.getElementById('observationAnalyseCount');
        const obsARes   = results[idx++];
        if (obsACard && obsACount) {
            if (obsARes.status === 'fulfilled') {
                const count = obsARes.value.count;
                obsACount.textContent = count;
                if (count === 0) {
                    obsACard.classList.replace('observation-analyse', 'success');
                    obsACard.querySelector('.card-icon').innerHTML = '&#10003;';
                    obsACard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.observation-analysis.none');
                }
            } else {
                obsACount.textContent = '?';
            }
            obsACard.classList.remove('loading');
        }
    }

    // ── Deploy: open requests ──
    if (canManageDeploy) {
        const deployCard       = document.getElementById('deployCard');
        const deployPending    = document.getElementById('deployPendingCount');
        const deployReadyCard  = document.getElementById('deployReadyCard');
        const deployReady      = document.getElementById('deployReadyCount');
        const deployRes        = results[idx++];
        if (deployRes && deployRes.status === 'fulfilled') {
            const { pending, deployed } = deployRes.value;
            deployPending.textContent = pending;
            deployReady.textContent = deployed;
            if (pending === 0) {
                deployCard?.classList.replace('warning', 'success');
                deployCard?.querySelector('.card-icon') && (deployCard.querySelector('.card-icon').innerHTML = '&#10003;');
                deployCard?.querySelector('.card-content p') && (deployCard.querySelector('.card-content p').textContent = TEI18n.t('js.dashboard.deploy-pending.none'));
            }
            if (deployed === 0) {
                deployReadyCard?.classList.replace('success', 'info');
            }
        } else {
            if (deployPending) deployPending.textContent = '?';
            if (deployReady) deployReady.textContent = '?';
        }
        deployCard?.classList.remove('loading');
        deployReadyCard?.classList.remove('loading');
    }
});

// The update card of a Docker install: the commands are text in a <pre>, so a copy keeps their line breaks.
TEActions.register({
    copyUpdateCommand(el) {
        const target = document.getElementById(el.dataset.copyTarget);
        if (!target || !navigator.clipboard) return;
        navigator.clipboard.writeText(target.textContent).then(
            () => teToast(TEI18n.t('js.dashboard.update.copied'), { level: 'ok' }),
            () => teToast(TEI18n.t('js.dashboard.update.copy-failed'), { level: 'error' }),
        );
    },
});
