// Live map (livemap/index.html): player positions as SSE stream on the GTA map, named places,
// filters, player list, zoom/pan and a click-to-copy coordinate tool. Needs: utils.js (escapeHtml).

// Pure geometry, exposed for src/test/js/livemap-geometry.test.js.
const TELivemapGeometry = (function () {
    'use strict';

    // Linear regression over 13 landmarks measured in game (CopyVector + click) across the whole map,
    // matching static/pictures/livemap/map.png. The residual error is ~4 m (2 image pixels), so a
    // linear mapping describes the map completely.
    const MAP_CONFIG = {
        worldMinX: -4140.5,
        worldMaxX: 4896.2,
        worldMinY: -5135.1,
        worldMaxY: 8400.4,
    };

    function worldToPercent(worldX, worldY) {
        const px = ((worldX - MAP_CONFIG.worldMinX) / (MAP_CONFIG.worldMaxX - MAP_CONFIG.worldMinX)) * 100;
        const py = ((MAP_CONFIG.worldMaxY - worldY) / (MAP_CONFIG.worldMaxY - MAP_CONFIG.worldMinY)) * 100;
        return { px, py };
    }

    function percentToWorld(pctX, pctY) {
        const worldX = MAP_CONFIG.worldMinX + (pctX / 100) * (MAP_CONFIG.worldMaxX - MAP_CONFIG.worldMinX);
        const worldY = MAP_CONFIG.worldMaxY - (pctY / 100) * (MAP_CONFIG.worldMaxY - MAP_CONFIG.worldMinY);
        return { worldX, worldY };
    }

    /**
     * Visible image area inside a box with object-fit: contain. With a different aspect ratio the image
     * is letterboxed while the box keeps its size; markers must follow the image, not the box.
     */
    function containRect(boxWidth, boxHeight, naturalWidth, naturalHeight) {
        if (!naturalWidth || !naturalHeight) return { width: boxWidth, height: boxHeight, offsetX: 0, offsetY: 0 };
        const imageRatio = naturalWidth / naturalHeight;
        let width, height;
        if (imageRatio > boxWidth / boxHeight) {
            width = boxWidth;
            height = width / imageRatio;
        } else {
            height = boxHeight;
            width = height * imageRatio;
        }
        return { width, height, offsetX: (boxWidth - width) / 2, offsetY: (boxHeight - height) / 2 };
    }

    function sortValue(p, column) {
        if (column === 'playtime') return p.livePlayTimeMinutes || 0;
        if (column === 'ping') return p.ping ?? -1;
        return (p.playerName || '').toLowerCase();
    }

    /** Comparator for the player list: column 'name', 'playtime' or 'ping', direction 'asc'/'desc'. */
    function comparePlayers(column, direction) {
        const sign = direction === 'asc' ? 1 : -1;
        return (a, b) => {
            const av = sortValue(a, column), bv = sortValue(b, column);
            if (av < bv) return -sign;
            if (av > bv) return sign;
            return 0;
        };
    }

    return { worldToPercent, percentToWorld, containRect, comparePlayers };
})();
if (typeof window !== 'undefined') window.TELivemapGeometry = TELivemapGeometry;

(function () {
    const { worldToPercent, percentToWorld, containRect, comparePlayers } = TELivemapGeometry;
    const MIN_SCALE = 1;
    const MAX_SCALE = 12;
    const WHEEL_ZOOM_FACTOR = 1.25;
    const PLAYER_ZOOM_SCALE = 6;
    const DRAG_THRESHOLD_PX = 3;

    // Colour comes from --marker-color, see .livemap-marker-icon.
    const VEHICLE_ICON_SVG = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
        <path d="M5 11l1.4-4.2A2 2 0 0 1 8.3 5.4h7.4a2 2 0 0 1 1.9 1.4L19 11"/>
        <path d="M3 11h18v4.5a1 1 0 0 1-1 1h-1.2a1 1 0 0 1-1-1V15H6.2v.5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V11z"/>
        <circle cx="7.5" cy="16" r="1.4"/>
        <circle cx="16.5" cy="16" r="1.4"/>
    </svg>`;

    const viewport = document.getElementById('livemapViewport');
    const content = document.getElementById('livemapContent');
    const markersLayer = document.getElementById('livemapMarkers');
    const locationMarkersLayer = document.getElementById('livemapLocationMarkers');
    const liveBadge = document.getElementById('livemapLiveBadge');
    const calibrationReadout = document.getElementById('livemapCalibrationReadout');
    const searchInput = document.getElementById('livemapSearchInput');
    const filterButtons = document.querySelectorAll('.livemap-filter-btn');
    const showLocationsCheckbox = document.getElementById('livemapShowLocations');
    const resetFiltersBtn = document.getElementById('livemapResetFilters');
    const activeFilterBadge = document.getElementById('livemapActiveFilterBadge');
    const playerCountBadge = document.getElementById('livemapPlayerCountBadge');
    const playerTable = document.getElementById('livemapPlayerTable');
    const playerTableBody = document.getElementById('livemapPlayerTableBody');
    const sidebarCollapseBtn = document.getElementById('livemapSidebarCollapse');
    const mapImage = document.getElementById('livemapMapImage');
    const placeholder = document.getElementById('livemapPlaceholder');

    function copyCoords(text) {
        navigator.clipboard?.writeText(text).catch(() => {});
    }

    function unknownName(name) {
        return name || TEI18n.t('js.fivem.livemap.unknown');
    }

    // --- Marker placement ---

    // Markers live OUTSIDE #livemapContent and are never scaled with CSS transform: the browser would
    // render them as an upscaled bitmap (blurry text, deformed circles). Instead their screen position
    // is recomputed in real pixels on every zoom/pan step while their CSS size stays constant.
    let scale = 1;
    let panX = 0;
    let panY = 0;

    const markerElements = new Map(); // key -> { el, pctX, pctY }
    const locationMarkerElements = new Map(); // name -> { el, pctX, pctY }

    function getImageDisplayRect() {
        const rect = viewport.getBoundingClientRect();
        if (!mapImage) return containRect(rect.width, rect.height, 0, 0);
        return containRect(rect.width, rect.height, mapImage.naturalWidth, mapImage.naturalHeight);
    }

    function positionMarker(entry) {
        const img = getImageDisplayRect();
        entry.el.style.left = (panX + (img.offsetX + (entry.pctX / 100) * img.width) * scale) + 'px';
        entry.el.style.top = (panY + (img.offsetY + (entry.pctY / 100) * img.height) * scale) + 'px';
    }

    function repositionAllMarkers() {
        markerElements.forEach((entry) => positionMarker(entry));
        locationMarkerElements.forEach((entry) => positionMarker(entry));
    }

    // Groups of the in-game menu colour the dot or vehicle icon, with a halo only for 6-digit hex
    // (8 digits already carry alpha). Players without a group stay white (CSS default).
    function applyMarkerColor(el, groupColor) {
        if (!groupColor) {
            el.style.removeProperty('--marker-color');
            el.style.removeProperty('--admin-ring');
            return;
        }
        el.style.setProperty('--marker-color', groupColor);
        if (/^#[0-9a-f]{6}$/i.test(groupColor)) {
            el.style.setProperty('--admin-ring', groupColor + '59');
        } else {
            el.style.removeProperty('--admin-ring');
        }
    }

    function markerKey(position) {
        return position.discordId || position.playerId;
    }

    // --- Map image (optional: without static/pictures/livemap/map.png the placeholder stays) ---

    function initMapImage() {
        if (!mapImage) return;
        // Only once the image is shown is the viewport size final, so markers are aligned again.
        const showMap = () => {
            mapImage.style.display = 'block';
            if (placeholder) placeholder.style.display = 'none';
            repositionAllMarkers();
        };
        const hideMap = () => {
            mapImage.style.display = 'none';
            repositionAllMarkers();
        };
        // A small or cached image may have finished loading before this script runs.
        if (mapImage.complete) {
            if (mapImage.naturalWidth > 0) showMap(); else hideMap();
        } else {
            mapImage.addEventListener('load', showMap);
            mapImage.addEventListener('error', hideMap);
        }
    }

    initMapImage();
    // Web fonts and the grid can still shift the layout after the image has loaded.
    window.addEventListener('load', () => repositionAllMarkers());

    // --- Named places: a static list, fetched once ---

    function renderLocations(locations) {
        locations.forEach((loc) => {
            const { px, py } = worldToPercent(loc.worldX, loc.worldY);
            const el = document.createElement('div');
            el.className = 'livemap-location-marker';
            el.innerHTML = '<span class="livemap-tooltip"></span>';
            el.querySelector('.livemap-tooltip').textContent = loc.name;
            locationMarkersLayer.appendChild(el);
            const entry = { el, pctX: px, pctY: py };
            locationMarkerElements.set(loc.name, entry);
            positionMarker(entry);
        });
    }

    fetch('/api/livemap/locations')
        .then((r) => r.json())
        .then((locations) => renderLocations(locations))
        .catch(() => {});

    if (showLocationsCheckbox && locationMarkersLayer) {
        showLocationsCheckbox.addEventListener('change', () => {
            locationMarkersLayer.style.display = showLocationsCheckbox.checked ? '' : 'none';
        });
    }

    // --- Filters, sorting, player list ---

    let latestPositions = [];
    const FILTER_FLAGS = ['recentlyConnected', 'inVehicle', 'onFoot', 'adminsOnly'];
    const filterState = { search: '', recentlyConnected: false, inVehicle: false, onFoot: false, adminsOnly: false };
    let sortColumn = 'name';
    let sortDirection = 'asc';

    function matchesSearch(position, term) {
        const nameMatch = (position.playerName || '').toLowerCase().includes(term);
        const idMatch = String(position.playerId ?? '').includes(term)
            || String(position.discordId ?? '').includes(term);
        return nameMatch || idMatch;
    }

    function matchesFilters(position) {
        if (filterState.search && !matchesSearch(position, filterState.search.toLowerCase())) return false;
        if (filterState.recentlyConnected && !position.recentlyConnected) return false;
        if (filterState.inVehicle && !position.inVehicle) return false;
        if (filterState.onFoot && position.inVehicle) return false;
        if (filterState.adminsOnly && !position.isAdmin) return false;
        return true;
    }

    function formatPlaytime(minutes) {
        const total = Math.max(0, Math.round(minutes || 0));
        const h = Math.floor(total / 60);
        const m = total % 60;
        return h > 0 ? TEI18n.t('js.fivem.livemap.hours-minutes', h, m) : TEI18n.t('js.fivem.livemap.minutes', m);
    }

    function playerRow(p) {
        return `
            <tr data-key="${escapeHtml(String(markerKey(p)))}">
                <td>${escapeHtml(unknownName(p.playerName))}</td>
                <td>${formatPlaytime(p.livePlayTimeMinutes)}</td>
                <td>${p.ping ?? '-'}</td>
            </tr>
        `;
    }

    function renderSidebar(visiblePositions, totalCount) {
        if (!playerTableBody) return;
        const sorted = [...visiblePositions].sort(comparePlayers(sortColumn, sortDirection));
        playerTableBody.innerHTML = sorted.map(playerRow).join('');
        if (playerCountBadge) playerCountBadge.textContent = `${visiblePositions.length}/${totalCount}`;
    }

    function updateFilterBadge() {
        const activeCount = FILTER_FLAGS.filter(flag => filterState[flag]).length + (filterState.search ? 1 : 0);
        if (activeFilterBadge) {
            activeFilterBadge.textContent = String(activeCount);
            activeFilterBadge.style.display = activeCount > 0 ? 'inline-flex' : 'none';
        }
    }

    function applyFilters() {
        const visible = latestPositions.filter(matchesFilters);
        const visibleKeys = new Set(visible.map(markerKey));
        markerElements.forEach((entry, key) => {
            entry.el.style.display = visibleKeys.has(key) ? '' : 'none';
        });
        renderSidebar(visible, latestPositions.length);
        updateFilterBadge();
    }

    function resetFilters() {
        filterState.search = '';
        FILTER_FLAGS.forEach(flag => { filterState[flag] = false; });
        if (searchInput) searchInput.value = '';
        filterButtons.forEach((btn) => btn.classList.remove('active'));
        applyFilters();
    }

    function sortBy(col) {
        if (sortColumn === col) {
            sortDirection = sortDirection === 'asc' ? 'desc' : 'asc';
        } else {
            sortColumn = col;
            sortDirection = 'asc';
        }
        applyFilters();
    }

    if (searchInput) {
        searchInput.addEventListener('input', () => {
            filterState.search = searchInput.value.trim();
            applyFilters();
        });
    }

    filterButtons.forEach((btn) => {
        btn.addEventListener('click', () => {
            const key = btn.dataset.filter;
            filterState[key] = !filterState[key];
            btn.classList.toggle('active', filterState[key]);
            applyFilters();
        });
    });

    if (resetFiltersBtn) resetFiltersBtn.addEventListener('click', resetFilters);

    if (playerTable) {
        playerTable.querySelectorAll('th[data-sort]').forEach((th) => {
            th.addEventListener('click', () => sortBy(th.dataset.sort));
        });
    }

    if (sidebarCollapseBtn && playerTable) {
        let collapsed = false;
        sidebarCollapseBtn.addEventListener('click', () => {
            collapsed = !collapsed;
            playerTable.style.display = collapsed ? 'none' : '';
            sidebarCollapseBtn.textContent = collapsed ? '›' : '‹';
        });
    }

    // --- Player markers ---

    function createMarker(key, px, py) {
        const el = document.createElement('div');
        el.className = 'livemap-marker';
        el.innerHTML = `<span class="livemap-marker-icon">${VEHICLE_ICON_SVG}</span><span class="livemap-tooltip"></span>`;
        markersLayer.appendChild(el);
        const entry = { el, pctX: px, pctY: py };
        markerElements.set(key, entry);
        return entry;
    }

    function updateMarker(key, position) {
        const { px, py } = worldToPercent(position.worldX, position.worldY);
        let entry = markerElements.get(key);
        if (!entry) {
            entry = createMarker(key, px, py);
        } else {
            entry.pctX = px;
            entry.pctY = py;
        }
        positionMarker(entry);
        entry.el.classList.toggle('in-vehicle', !!position.inVehicle);
        applyMarkerColor(entry.el, position.adminGroupColor);
        const coords = `(${Math.round(position.worldX)}, ${Math.round(position.worldY)})`;
        entry.el.querySelector('.livemap-tooltip').textContent = `${unknownName(position.playerName)} ${coords}`;
    }

    function removeMarkersExcept(seen) {
        markerElements.forEach((entry, key) => {
            if (!seen.has(key)) {
                entry.el.remove();
                markerElements.delete(key);
            }
        });
    }

    function renderPositions(positions) {
        latestPositions = positions;
        const seen = new Set();
        positions.forEach((position) => {
            const key = markerKey(position);
            if (!key) return;
            seen.add(key);
            updateMarker(key, position);
        });
        removeMarkersExcept(seen);
        applyFilters();
    }

    // --- Live stream (closed while the browser tab is hidden) ---

    let eventSource = null;

    function connectSse() {
        if (eventSource) eventSource.close();
        eventSource = new EventSource('/api/livemap/sse');
        eventSource.addEventListener('livemap-snapshot', (e) => renderPositions(JSON.parse(e.data)));
        eventSource.addEventListener('livemap-update', (e) => renderPositions(JSON.parse(e.data)));
        eventSource.onopen = () => { if (liveBadge) liveBadge.style.display = 'inline-flex'; };
        eventSource.onerror = () => { if (liveBadge) liveBadge.style.display = 'none'; };
    }

    connectSse();

    // --- Zoom (wheel), pan (drag), reset (double click); a click without drag copies coordinates ---

    if (calibrationReadout) {
        calibrationReadout.addEventListener('click', () => {
            if (calibrationReadout.dataset.coords) copyCoords(calibrationReadout.dataset.coords);
        });
    }

    if (viewport && content) initZoomAndPan();

    function initZoomAndPan() {
        function clampPan(rect) {
            const minX = rect.width * (1 - scale);
            const minY = rect.height * (1 - scale);
            panX = Math.min(0, Math.max(minX, panX));
            panY = Math.min(0, Math.max(minY, panY));
        }

        function applyTransform() {
            content.style.transform = `translate(${panX}px, ${panY}px) scale(${scale})`;
            repositionAllMarkers();
        }

        // Keys from the table are strings (data attribute), map keys may be a discordId (string) or a
        // playerId (number), hence the string comparison instead of Map.get().
        function findMarkerEntryByKeyString(keyStr) {
            for (const [key, entry] of markerElements) {
                if (String(key) === keyStr) return entry;
            }
            return null;
        }

        function zoomToMarkerEntry(entry) {
            const rect = viewport.getBoundingClientRect();
            const img = getImageDisplayRect();
            const targetX = img.offsetX + (entry.pctX / 100) * img.width;
            const targetY = img.offsetY + (entry.pctY / 100) * img.height;
            scale = Math.min(MAX_SCALE, Math.max(scale, PLAYER_ZOOM_SCALE));
            panX = rect.width / 2 - targetX * scale;
            panY = rect.height / 2 - targetY * scale;
            clampPan(rect);
            applyTransform();
        }

        // Keeps the point under the cursor fixed while zooming.
        function zoomAt(e) {
            e.preventDefault();
            const rect = viewport.getBoundingClientRect();
            const cx = e.clientX - rect.left;
            const cy = e.clientY - rect.top;
            const factor = e.deltaY < 0 ? WHEEL_ZOOM_FACTOR : 1 / WHEEL_ZOOM_FACTOR;
            const newScale = Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale * factor));
            const contentX = (cx - panX) / scale;
            const contentY = (cy - panY) / scale;
            panX = cx - contentX * newScale;
            panY = cy - contentY * newScale;
            scale = newScale;
            clampPan(rect);
            applyTransform();
        }

        function resetZoom() {
            scale = 1;
            panX = 0;
            panY = 0;
            applyTransform();
        }

        function showClickedCoordinates(e) {
            const rect = viewport.getBoundingClientRect();
            const img = getImageDisplayRect();
            const cx = e.clientX - rect.left;
            const cy = e.clientY - rect.top;
            const pctX = (((cx - panX) / scale) - img.offsetX) / img.width * 100;
            const pctY = (((cy - panY) / scale) - img.offsetY) / img.height * 100;
            const { worldX, worldY } = percentToWorld(pctX, pctY);
            const coordsText = `${worldX.toFixed(2)}, ${worldY.toFixed(2)}`;
            calibrationReadout.dataset.coords = coordsText;
            calibrationReadout.textContent = '📋 ' + TEI18n.t('js.fivem.livemap.copied', coordsText);
            calibrationReadout.style.display = 'block';
            copyCoords(coordsText);
        }

        if (playerTableBody) {
            playerTableBody.addEventListener('click', (e) => {
                const row = e.target.closest('tr[data-key]');
                if (!row) return;
                const entry = findMarkerEntryByKeyString(row.dataset.key);
                if (entry) zoomToMarkerEntry(entry);
            });
        }

        viewport.addEventListener('wheel', zoomAt, { passive: false });
        viewport.addEventListener('dblclick', resetZoom);

        let dragging = false;
        let dragMoved = false;
        let lastX = 0;
        let lastY = 0;

        viewport.addEventListener('mousedown', (e) => {
            dragging = true;
            dragMoved = false;
            lastX = e.clientX;
            lastY = e.clientY;
            viewport.classList.add('dragging');
        });

        window.addEventListener('mousemove', (e) => {
            if (!dragging) return;
            const dx = e.clientX - lastX;
            const dy = e.clientY - lastY;
            if (Math.abs(dx) > DRAG_THRESHOLD_PX || Math.abs(dy) > DRAG_THRESHOLD_PX) dragMoved = true;
            if (scale > 1) {
                panX += dx;
                panY += dy;
                clampPan(viewport.getBoundingClientRect());
                applyTransform();
            }
            lastX = e.clientX;
            lastY = e.clientY;
        });

        window.addEventListener('mouseup', (e) => {
            if (!dragging) return;
            dragging = false;
            viewport.classList.remove('dragging');
            if (!dragMoved && calibrationReadout) showClickedCoordinates(e);
        });

        window.addEventListener('resize', repositionAllMarkers);
    }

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
