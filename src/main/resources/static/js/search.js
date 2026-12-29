/* Site içi hızlı ders arama modalı (fragments/layout.html :: footer).
 * Sayfa açılışında ağ isteği yapmaz; JSON dizini yalnızca modal ilk açıldığında bir kez
 * çekilir ve sekme boyunca bellekte tutulur. Türkçe/İngilizce aksan ve ı/İ katlamasıyla
 * başlık, kategori, kurs ve özet üzerinde anlık istemci taraflı arama yapar. */
(function () {
    'use strict';

    var MAX_RESULTS = 12;

    var modalEl = document.getElementById('searchModal');
    if (!modalEl) {
        return;
    }

    var inputEl = document.getElementById('searchModalInput');
    var statusEl = document.getElementById('searchModalStatus');
    var resultsEl = document.getElementById('searchModalResults');
    if (!inputEl || !statusEl || !resultsEl) {
        return;
    }

    var indexUrl = modalEl.getAttribute('data-search-index-url');
    var topicBaseUrl = modalEl.getAttribute('data-topic-base-url') || '/en/topics/';
    var emptyHint = modalEl.getAttribute('data-empty-hint') || '';
    var noResultsText = modalEl.getAttribute('data-no-results') || 'No results found.';
    var loadingText = modalEl.getAttribute('data-loading-text') || 'Loading...';
    var errorText = modalEl.getAttribute('data-error-text') || 'Could not load lessons.';

    if (/Mac|iPhone|iPad|iPod/i.test(navigator.platform || navigator.userAgent || '')) {
        var kbds = document.querySelectorAll('.navbar-search-kbd');
        for (var k = 0; k < kbds.length; k++) {
            kbds[k].textContent = '\u2318K';
        }
    }

    var cachedEntries = null;
    var indexPromise = null;
    var activeIndex = -1;

    function foldText(value) {
        if (!value) {
            return '';
        }
        return String(value)
            .replace(/\u0130/g, 'i')
            .replace(/I/g, 'i')
            .replace(/\u0131/g, 'i')
            .toLowerCase()
            .replace(/\u011f/g, 'g')
            .replace(/\u00fc/g, 'u')
            .replace(/\u015f/g, 's')
            .replace(/\u00f6/g, 'o')
            .replace(/\u00e7/g, 'c')
            .normalize('NFD')
            .replace(/[\u0300-\u036f]/g, '');
    }

    function prepareEntries(rawList) {
        if (!Array.isArray(rawList)) {
            return [];
        }
        var prepared = [];
        for (var i = 0; i < rawList.length; i++) {
            var item = rawList[i];
            if (!item || !item.slug || !item.title) {
                continue;
            }
            var foldedTitle = foldText(item.title);
            var foldedCategory = foldText(item.category);
            var foldedCourse = foldText(item.course);
            var foldedSummary = foldText(item.summary);
            prepared.push({
                slug: String(item.slug),
                title: String(item.title),
                summary: item.summary ? String(item.summary) : '',
                course: item.course ? String(item.course) : '',
                category: item.category ? String(item.category) : '',
                foldedTitle: foldedTitle,
                foldedCategory: foldedCategory,
                foldedCourse: foldedCourse,
                foldedSummary: foldedSummary,
                foldedAll: foldedTitle + ' ' + foldedCategory + ' ' + foldedCourse + ' ' + foldedSummary
            });
        }
        return prepared;
    }

    function loadIndex() {
        if (cachedEntries !== null) {
            return Promise.resolve(cachedEntries);
        }
        if (indexPromise !== null) {
            return indexPromise;
        }
        if (!indexUrl || typeof window.fetch !== 'function') {
            return Promise.reject(new Error('Fetch unavailable'));
        }
        setStatus(loadingText);
        indexPromise = window.fetch(indexUrl, {
            method: 'GET',
            headers: { 'Accept': 'application/json' },
            credentials: 'same-origin'
        }).then(function (resp) {
            if (!resp.ok) {
                throw new Error('HTTP ' + resp.status);
            }
            return resp.json();
        }).then(function (data) {
            cachedEntries = prepareEntries(data);
            indexPromise = null;
            return cachedEntries;
        }).catch(function (err) {
            indexPromise = null;
            throw err;
        });
        return indexPromise;
    }

    function scoreEntry(entry, foldedQuery, tokens) {
        for (var i = 0; i < tokens.length; i++) {
            if (entry.foldedAll.indexOf(tokens[i]) === -1) {
                return 0;
            }
        }
        var score = 1;
        if (entry.foldedTitle === foldedQuery) {
            score += 200;
        } else if (entry.foldedTitle.indexOf(foldedQuery) === 0) {
            score += 120;
        } else if (entry.foldedTitle.indexOf(foldedQuery) !== -1) {
            score += 80;
        }
        for (var t = 0; t < tokens.length; t++) {
            var tok = tokens[t];
            if (entry.foldedTitle.indexOf(tok) !== -1) {
                score += 40;
            }
            if (entry.foldedCategory.indexOf(tok) !== -1 || entry.foldedCourse.indexOf(tok) !== -1) {
                score += 15;
            }
            if (entry.foldedSummary.indexOf(tok) !== -1) {
                score += 8;
            }
        }
        return score;
    }

    function searchEntries(entries, rawQuery) {
        var trimmed = (rawQuery || '').trim();
        var foldedQuery = foldText(trimmed);
        if (!foldedQuery) {
            return [];
        }
        var tokens = foldedQuery.split(/\s+/).filter(Boolean);
        if (tokens.length === 0) {
            return [];
        }
        var matches = [];
        for (var i = 0; i < entries.length; i++) {
            var entry = entries[i];
            var score = scoreEntry(entry, foldedQuery, tokens);
            if (score > 0) {
                matches.push({ entry: entry, score: score, order: i });
            }
        }
        matches.sort(function (a, b) {
            if (b.score !== a.score) {
                return b.score - a.score;
            }
            return a.order - b.order;
        });
        var top = [];
        var limit = Math.min(matches.length, MAX_RESULTS);
        for (var m = 0; m < limit; m++) {
            top.push(matches[m].entry);
        }
        return top;
    }

    function setStatus(message) {
        resultsEl.hidden = true;
        resultsEl.innerHTML = '';
        activeIndex = -1;
        statusEl.textContent = message;
        statusEl.hidden = false;
    }

    function updateActiveItem(nextIndex) {
        var items = resultsEl.querySelectorAll('.search-result-item');
        if (items.length === 0) {
            activeIndex = -1;
            return;
        }
        if (nextIndex < 0) {
            nextIndex = items.length - 1;
        } else if (nextIndex >= items.length) {
            nextIndex = 0;
        }
        activeIndex = nextIndex;
        for (var i = 0; i < items.length; i++) {
            var isCurrent = i === activeIndex;
            items[i].classList.toggle('active', isCurrent);
            items[i].setAttribute('aria-selected', isCurrent ? 'true' : 'false');
            if (isCurrent && typeof items[i].scrollIntoView === 'function') {
                items[i].scrollIntoView({ block: 'nearest' });
            }
        }
    }

    function renderResults(items) {
        resultsEl.innerHTML = '';
        statusEl.hidden = true;
        resultsEl.hidden = false;

        for (var i = 0; i < items.length; i++) {
            var item = items[i];
            var link = document.createElement('a');
            link.className = 'list-group-item list-group-item-action search-result-item py-2 px-3';
            link.setAttribute('role', 'option');
            link.setAttribute('aria-selected', 'false');
            link.href = topicBaseUrl + encodeURIComponent(item.slug);

            var meta = document.createElement('div');
            meta.className = 'search-result-meta small text-muted';
            meta.textContent = item.course && item.category
                ? item.course + ' \u203a ' + item.category
                : (item.course || item.category || '');

            var title = document.createElement('div');
            title.className = 'search-result-title fw-semibold';
            title.textContent = item.title;

            link.appendChild(meta);
            link.appendChild(title);

            if (item.summary) {
                var summary = document.createElement('div');
                summary.className = 'search-result-summary small text-muted text-truncate';
                summary.textContent = item.summary;
                link.appendChild(summary);
            }

            resultsEl.appendChild(link);
        }
        updateActiveItem(0);
    }

    function runQuery() {
        var query = (inputEl.value || '').trim();
        if (!query) {
            setStatus(emptyHint);
            return;
        }
        loadIndex().then(function (entries) {
            if ((inputEl.value || '').trim() !== query) {
                return;
            }
            var found = searchEntries(entries, query);
            if (found.length === 0) {
                setStatus(noResultsText);
            } else {
                renderResults(found);
            }
        }).catch(function () {
            setStatus(errorText);
        });
    }

    function openSearchModal() {
        if (!window.bootstrap || !window.bootstrap.Modal) {
            return;
        }
        var sidebarEl = document.getElementById('sidebarOffcanvas');
        if (sidebarEl && window.bootstrap.Offcanvas) {
            var offcanvas = window.bootstrap.Offcanvas.getInstance(sidebarEl);
            if (offcanvas) {
                offcanvas.hide();
            }
        }
        var modal = window.bootstrap.Modal.getOrCreateInstance(modalEl);
        modal.show();
    }

    document.addEventListener('click', function (e) {
        var trigger = e.target && e.target.closest ? e.target.closest('[data-search-open]') : null;
        if (!trigger) {
            return;
        }
        e.preventDefault();
        openSearchModal();
    });

    document.addEventListener('keydown', function (e) {
        if ((e.ctrlKey || e.metaKey) && !e.altKey && !e.shiftKey && (e.key === 'k' || e.key === 'K')) {
            e.preventDefault();
            if (modalEl.classList.contains('show') && window.bootstrap && window.bootstrap.Modal) {
                window.bootstrap.Modal.getOrCreateInstance(modalEl).hide();
            } else {
                openSearchModal();
            }
        }
    });

    modalEl.addEventListener('shown.bs.modal', function () {
        inputEl.focus();
        inputEl.select();
        loadIndex().then(function () {
            runQuery();
        }).catch(function () {
            setStatus(errorText);
        });
    });

    inputEl.addEventListener('input', runQuery);

    inputEl.addEventListener('keydown', function (e) {
        var items = resultsEl.querySelectorAll('.search-result-item');
        if (items.length === 0) {
            return;
        }
        if (e.key === 'ArrowDown') {
            e.preventDefault();
            updateActiveItem(activeIndex + 1);
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            updateActiveItem(activeIndex - 1);
        } else if (e.key === 'Enter' && activeIndex >= 0 && items[activeIndex]) {
            e.preventDefault();
            window.location.assign(items[activeIndex].href);
        }
    });
})();
