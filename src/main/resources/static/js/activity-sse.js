/* =============================================
   FiveM Player Activity — SSE Live-Stream
   ============================================= */

(function () {
    const typeConfig = {
        FIVEM_EVENT_JOIN:  { cssClass: 'fivem-event-join',  icon: '&#127918;', title: TEI18n.t('js.user.activity.event.player-online')  },
        FIVEM_EVENT_LEAVE: { cssClass: 'fivem-event-leave', icon: '&#127918;', title: TEI18n.t('js.user.activity.event.player-offline') },
        FIVEM_CHAR_JOIN:   { cssClass: 'fivem-char-join',   icon: '&#128100;', title: TEI18n.t('js.user.activity.event.char-online')    },
        FIVEM_CHAR_LEAVE:  { cssClass: 'fivem-char-leave',  icon: '&#128100;', title: TEI18n.t('js.user.activity.event.char-offline')   },
    };

    function buildItem(data) {
        const cfg        = typeConfig[data.type] || { cssClass: '', icon: '?', title: data.type };
        const avatarChar = data.affectedUserName ? escapeHtml(data.affectedUserName[0].toUpperCase()) : 'U';
        const nameHtml   = data.affectedUserDiscordId
            ? `<a href="/user/${escapeHtml(data.affectedUserDiscordId)}/view">${escapeHtml(data.affectedUserName || TEI18n.t('js.user.unknown'))}</a>`
            : `<span>${escapeHtml(data.affectedUserName || TEI18n.t('js.user.unknown'))}</span>`;
        const fivemHtml  = data.playerName
            ? `<span style="color:#a0a0a0;margin-left:8px;font-size:0.85rem;">${escapeHtml(data.playerId ? TEI18n.t('js.user.activity.fivem-name-id', data.playerName, data.playerId) : TEI18n.t('js.user.activity.fivem-name', data.playerName))}</span>`
            : '';
        const messageHtml = data.message
            ? `<div class="timeline-card-body">${escapeHtml(data.message)}</div>`
            : '';

        const item = document.createElement('div');
        item.className = 'timeline-item sse-new';
        item.innerHTML = `
            <div class="timeline-icon ${cfg.cssClass}">${cfg.icon}</div>
            <div class="timeline-card ${cfg.cssClass}">
                <div class="timeline-card-header">
                    <span class="timeline-card-title ${cfg.cssClass}">${escapeHtml(cfg.title)}</span>
                    <span class="timeline-card-time">${escapeHtml(TEI18n.date(data.timeStamp, true))}</span>
                </div>
                ${messageHtml}
                <div class="timeline-card-footer">
                    <span>${escapeHtml(TEI18n.t('js.user.activity.player'))}</span>
                    <div class="from-user">
                        <div class="from-avatar"><span>${avatarChar}</span></div>
                        ${nameHtml}
                        ${fivemHtml}
                    </div>
                </div>
            </div>`;
        return item;
    }

    function getOrCreateTimeline() {
        const list = document.getElementById('tab-all');
        list.querySelector('.activity-empty')?.remove();
        let timeline = list.querySelector('.timeline');
        if (!timeline) {
            timeline = document.createElement('div');
            timeline.className = 'timeline';
            list.appendChild(timeline);
        }
        return timeline;
    }

    let eventSource = null;
    const liveBadge = document.getElementById('activityLiveBadge');

    function connectSse() {
        if (eventSource) eventSource.close();
        eventSource = new EventSource('/activity/fivem/player/sse');

        eventSource.addEventListener('activity', (e) => {
            const data     = JSON.parse(e.data);
            const timeline = getOrCreateTimeline();
            timeline.prepend(buildItem(data));

            const counter = document.getElementById('activityCount');
            if (counter) counter.textContent = parseInt(counter.textContent || '0') + 1;
        });

        eventSource.onopen  = () => { if (liveBadge) liveBadge.style.display = 'inline-flex'; };
        eventSource.onerror = () => { if (liveBadge) liveBadge.style.display = 'none'; };
    }

    connectSse();

    document.addEventListener('visibilitychange', () => {
        if (document.hidden) {
            eventSource?.close();
            eventSource = null;
            if (liveBadge) liveBadge.style.display = 'none';
        } else {
            connectSse();
        }
    });
})();
