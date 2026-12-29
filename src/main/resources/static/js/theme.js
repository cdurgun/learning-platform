/* Aydınlık / Karanlık tema anahtarı (Bootstrap 5.3 data-bs-theme).
 * Varsayılan tema her zaman aydınlıktır (kullanıcı kararı); yalnızca ziyaretçi açıkça
 * karanlık temayı seçtiğinde localStorage ('lfx_theme' = 'dark') ile hatırlanır ve
 * <head> içindeki themeInit parçası sayfa boyanmadan önce uygular (FOUC olmaz).
 * Yalnızca kullanıcının kendi görsel tercihini tuttuğu için çerez onayı gerektirmez. */
(function () {
    'use strict';

    var STORAGE_KEY = 'lfx_theme';

    function currentTheme() {
        return document.documentElement.getAttribute('data-bs-theme') === 'dark' ? 'dark' : 'light';
    }

    function saveTheme(theme) {
        try {
            if (theme === 'dark') {
                window.localStorage.setItem(STORAGE_KEY, 'dark');
            } else {
                window.localStorage.removeItem(STORAGE_KEY);
            }
        } catch (e) {
            // Özel gezinme / depolama kapalıysa yalnızca mevcut sayfa için uygula.
        }
    }

    function syncButtons(theme) {
        var isDark = theme === 'dark';
        var buttons = document.querySelectorAll('[data-theme-toggle]');
        for (var i = 0; i < buttons.length; i++) {
            var btn = buttons[i];
            btn.setAttribute('aria-pressed', isDark ? 'true' : 'false');

            var nextActionLabel = isDark
                ? btn.getAttribute('data-label-light')
                : btn.getAttribute('data-label-dark');
            if (nextActionLabel) {
                btn.setAttribute('aria-label', nextActionLabel);
                btn.setAttribute('title', nextActionLabel);
            }

            var textSpan = btn.querySelector('[data-theme-text]');
            if (textSpan) {
                var shortText = isDark
                    ? btn.getAttribute('data-short-light')
                    : btn.getAttribute('data-short-dark');
                if (shortText) {
                    textSpan.textContent = shortText;
                }
            }
        }
    }

    function applyTheme(theme, persist) {
        if (theme === 'dark') {
            document.documentElement.setAttribute('data-bs-theme', 'dark');
        } else {
            document.documentElement.removeAttribute('data-bs-theme');
        }
        if (persist) {
            saveTheme(theme);
        }
        syncButtons(theme);
    }

    syncButtons(currentTheme());

    document.addEventListener('click', function (e) {
        var btn = e.target && e.target.closest ? e.target.closest('[data-theme-toggle]') : null;
        if (!btn) {
            return;
        }
        e.preventDefault();
        var next = currentTheme() === 'dark' ? 'light' : 'dark';
        applyTheme(next, true);
    });
})();
