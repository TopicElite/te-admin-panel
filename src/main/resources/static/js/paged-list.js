/* Shared steps of the server-paged tables (user list, sanctions, shared and multiple IDs): request with
   abort of the previous one, loading, empty and error states, pager buttons. Each page keeps its own
   object with `page`, `totalPages`, `fetch()` and `render(rows)`. The pages share the element ids
   #loadingIndicator, #pagination, #noResults (with a <p>), #pageInfo, #prevPage and #nextPage.
   Include before the page script. */

const TEPagedList = {
    /**
     * Loads one page into `list`: aborts a running request, shows the loading state, stores the paging
     * numbers of the answer and hands its rows to `list.render(content, data)`. An aborted request is
     * silent, every other failure (also one in `render`) shows `errorText` in #noResults.
     */
    async load(list, { url, tableId, errorText, logLabel }) {
        if (list.abortController) list.abortController.abort();
        list.abortController = new AbortController();
        TEPagedList.showLoading(tableId);

        try {
            const response = await fetch(url, { signal: list.abortController.signal });
            if (!response.ok) throw new Error('HTTP ' + response.status);

            const data = await response.json();
            list.totalPages    = data.totalPages;
            list.totalElements = data.totalElements;
            list.page          = data.currentPage;
            list.render(data.content, data);
        } catch (error) {
            if (error.name === 'AbortError') return;
            console.error(logLabel, error);
            TEPagedList.showError(errorText);
        }
    },

    showLoading(tableId) {
        document.getElementById('loadingIndicator').style.display = 'flex';
        document.getElementById(tableId).style.display            = 'none';
        document.getElementById('pagination').style.display       = 'none';
        document.getElementById('noResults').style.display        = 'none';
    },

    hideLoading() {
        document.getElementById('loadingIndicator').style.display = 'none';
    },

    showError(text) {
        const noResults = document.getElementById('noResults');
        TEPagedList.hideLoading();
        noResults.style.display = 'block';
        noResults.querySelector('p').textContent = text;
    },

    showEmpty(tableId) {
        document.getElementById(tableId).style.display      = 'none';
        document.getElementById('pagination').style.display = 'none';
        document.getElementById('noResults').style.display  = 'block';
    },

    /** Shows the filled table and the pager; the pager stays hidden for a single page. */
    showPage(list, tableId, pageInfoText) {
        document.getElementById('pageInfo').textContent = pageInfoText;
        document.getElementById('prevPage').disabled    = list.page === 0;
        document.getElementById('nextPage').disabled    = list.page >= list.totalPages - 1;

        document.getElementById(tableId).style.display      = 'table';
        document.getElementById('noResults').style.display  = 'none';
        document.getElementById('pagination').style.display = list.totalPages > 1 ? 'flex' : 'none';
    },

    wirePager(list) {
        document.getElementById('prevPage')?.addEventListener('click', () => {
            if (list.page > 0) { list.page--; list.fetch(); }
        });
        document.getElementById('nextPage')?.addEventListener('click', () => {
            if (list.page < list.totalPages - 1) { list.page++; list.fetch(); }
        });
    },
};
