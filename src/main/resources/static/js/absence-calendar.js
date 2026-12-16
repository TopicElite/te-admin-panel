/* =============================================
   TE Admin Panel - Abwesenheits-Kalender
   Seite: profile/absence.html
   Voraussetzungen: FullCalendar (vendor), utils.js (tePost), modal.js (openModal/closeModal)
   ============================================= */

const AbsenceCal = (function () {
    let calendar = null;
    let currentUserId = null;
    let editId = null; // null = Neuanlage, sonst id des bearbeiteten Eintrags

    // datetime-local liefert "YYYY-MM-DDTHH:mm" (16 Zeichen) → Sekunden ergänzen.
    // date liefert "YYYY-MM-DD" (10 Zeichen) → auf Tagesanfang setzen (Backend normalisiert ganztägig).
    function toIso(value) {
        if (!value) return '';
        if (value.length === 10) return value + 'T00:00:00';
        if (value.length === 16) return value + ':00';
        return value;
    }

    // ISO-DateTime → Wert fürs Eingabefeld (mit/ohne Uhrzeit je nach Ganztägig).
    function toInputValue(iso, allDay) {
        return allDay ? iso.substring(0, 10) : iso.substring(0, 16);
    }

    function showError(msg) {
        const el = document.getElementById('absError');
        el.textContent = msg;
        el.style.display = msg ? '' : 'none';
    }

    function onAllDayToggle() {
        const allDay = document.getElementById('absAllDay').checked;
        const start = document.getElementById('absStart');
        const end = document.getElementById('absEnd');
        // Datumsteil erhalten, Feldtyp umschalten.
        const keep = (inp) => (inp.value ? inp.value.substring(0, 10) : '');
        const sKeep = keep(start), eKeep = keep(end);
        start.type = allDay ? 'date' : 'datetime-local';
        end.type = allDay ? 'date' : 'datetime-local';
        if (allDay) {
            if (sKeep) start.value = sKeep;
            if (eKeep) end.value = eKeep;
        } else {
            if (sKeep) start.value = sKeep + 'T00:00';
            if (eKeep) end.value = eKeep + 'T00:00';
        }
    }

    function openCreate(prefillDate) {
        editId = null;
        showError('');
        document.getElementById('absModalTitle').textContent = TEI18n.t('js.absence.create-title');
        document.getElementById('absDeleteBtn').style.display = 'none';
        document.getElementById('absAllDay').checked = false;
        onAllDayToggle();
        // Today in the system time zone (sv-SE formats as YYYY-MM-DD)
        const base = prefillDate || new Intl.DateTimeFormat('sv-SE', { timeZone: TEI18n.timeZone }).format(new Date());
        document.getElementById('absStart').value = base + 'T09:00';
        document.getElementById('absEnd').value = base + 'T18:00';
        document.getElementById('absReason').value = '';
        openModal('absModal');
    }

    function openEdit(event) {
        editId = event.id;
        showError('');
        document.getElementById('absModalTitle').textContent = TEI18n.t('js.absence.edit-title');
        document.getElementById('absDeleteBtn').style.display = '';
        const allDay = event.extendedProps.allDay;
        document.getElementById('absAllDay').checked = allDay;
        onAllDayToggle();
        const startIso = event.start ? isoLocal(event.start) : '';
        const endIso = event.end ? isoLocal(event.end) : startIso;
        document.getElementById('absStart').value = toInputValue(startIso, allDay);
        document.getElementById('absEnd').value = toInputValue(endIso, allDay);
        document.getElementById('absReason').value = event.extendedProps.reason || '';
        openModal('absModal');
    }

    // Date-Objekt → lokaler ISO-String ohne Zeitzone ("YYYY-MM-DDTHH:mm:ss").
    function isoLocal(d) {
        const p = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
    }

    function openView(event) {
        document.getElementById('absViewTitle').textContent = event.title;
        const allDay = event.extendedProps.allDay;
        const fmt = new Intl.DateTimeFormat(TEI18n.lang, allDay
            ? { weekday: 'short', day: '2-digit', month: '2-digit', year: 'numeric' }
            : { weekday: 'short', day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
        const startTxt = event.start ? fmt.format(event.start) : '';
        const endTxt = event.end ? fmt.format(event.end) : '';
        document.getElementById('absViewRange').textContent = startTxt + ' – ' + endTxt;
        const reason = event.extendedProps.reason;
        document.getElementById('absViewReason').textContent = reason ? reason : TEI18n.t('js.absence.no-reason');
        openModal('absViewModal');
    }

    function save() {
        const allDay = document.getElementById('absAllDay').checked;
        const start = toIso(document.getElementById('absStart').value);
        const end = toIso(document.getElementById('absEnd').value);
        const reason = document.getElementById('absReason').value;
        if (!start || !end) { showError(TEI18n.t('js.absence.start-end-required')); return; }

        const body = { start, end, allDay, reason };
        const url = editId ? '/profile/absence/update' : '/profile/absence/create';
        if (editId) body.id = editId;

        // Der Knopf sperrt sich fuer die Dauer des Requests. Ohne das legt ein
        // Doppelklick ZWEI Eintraege an — und weil `create` eine neue id vergibt,
        // ist der zweite danach nur von Hand wieder loszuwerden.
        const btn = document.getElementById('absSaveBtn');
        if (btn) { btn.disabled = true; }

        tePost(url, body)
            .then(r => r.json())
            .then(res => {
                if (res.success) {
                    closeModal('absModal');
                    calendar.refetchEvents();
                } else {
                    showError(res.error || TEI18n.t('js.absence.save-failed'));
                }
            })
            .catch(() => showError(TEI18n.t('js.absence.save-failed')))
            .finally(() => { if (btn) { btn.disabled = false; } });
    }

    // Stufe 1: keine Rueckfrage. Ein Abwesenheitseintrag ist in Sekunden neu getippt, und der
    // Toast bietet das Wiederherstellen an — eine Rueckfrage vor jedem Loeschen waere hier nur
    // eine Klickbremse, die man sich abgewoehnt und dann auch beim Ernstfall wegklickt.
    function remove() {
        if (!editId) return;
        tePost('/profile/absence/delete', { id: editId })
            .then(r => r.json())
            .then(res => {
                if (!res.success) {
                    showError(res.error || TEI18n.t('js.absence.delete-failed'));
                    return;
                }
                closeModal('absModal');
                calendar.refetchEvents();
                teToast(TEI18n.t('js.absence.deleted'), res.deleted ? { undo: () => restore(res.deleted) } : undefined);
            })
            .catch(() => showError(TEI18n.t('js.absence.delete-failed')));
    }

    // Der Eintrag ist wirklich weg (kein Soft-Delete), das Wiederherstellen legt ihn deshalb
    // mit denselben Werten neu an — die id aendert sich dabei.
    function restore(deleted) {
        tePost('/profile/absence/create', deleted)
            .then(r => r.json())
            .then(res => {
                if (!res.success) {
                    teToast(res.error || TEI18n.t('js.absence.restore-failed'), { level: 'error' });
                    return;
                }
                calendar.refetchEvents();
                teToast(TEI18n.t('js.absence.restored'), { level: 'ok' });
            })
            .catch(() => teToast(TEI18n.t('js.absence.restore-failed'), { level: 'error' }));
    }

    function init() {
        const cfg = document.getElementById('pageConfig');
        currentUserId = cfg.dataset.currentUserId;
        const el = document.getElementById('absence-calendar');

        calendar = new FullCalendar.Calendar(el, {
            initialView: 'dayGridMonth',
            // German comes from vendor/fullcalendar/de.global.min.js, English is built in
            locale: TEI18n.lang === 'de' ? 'de' : 'en',
            firstDay: 1,
            height: 'auto',
            headerToolbar: {
                left: 'prev,next today',
                center: 'title',
                right: 'dayGridMonth,timeGridWeek,listMonth',
            },
            buttonText: {
                today: TEI18n.t('js.absence.calendar.today'),
                month: TEI18n.t('js.absence.calendar.month'),
                week: TEI18n.t('js.absence.calendar.week'),
                list: TEI18n.t('js.absence.calendar.list'),
            },
            nowIndicator: true,
            eventTimeFormat: { hour: '2-digit', minute: '2-digit' },
            events: '/profile/absence/events',
            eventClassNames: (arg) => (arg.event.extendedProps.own ? 'absence-own' : 'absence-other'),
            dateClick: (info) => openCreate(info.dateStr.substring(0, 10)),
            eventClick: (info) => {
                info.jsEvent.preventDefault();
                if (info.event.extendedProps.own) openEdit(info.event);
                else openView(info.event);
            },
        });
        calendar.render();
    }

    document.addEventListener('DOMContentLoaded', init);

    // Knöpfe und Ganztägig-Haken tragen data-action-* (CSP: keine Inline-Handler). Bewusst ohne
    // Argumente weitergereicht: openCreate() würde das Element sonst als Datum vorbelegen.
    TEActions.register({
        absenceOpenCreate() { openCreate(); },
        absenceAllDayToggle() { onAllDayToggle(); },
        absenceSave() { save(); },
        absenceRemove() { remove(); },
    });

    return { openCreate, openEdit, onAllDayToggle, save, remove };
})();
