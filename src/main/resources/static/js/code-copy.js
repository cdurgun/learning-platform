/* Ders içi kod bloklarına (.markdown-content pre > code) "Kopyala" butonu ekler.
 * Beklenen Çıktı panelleri (<pre><samp>) ve quiz soru kodları (.quiz-question pre)
 * seçici dışında kalır; <pre> sarmalanmadığı için pre:has(+ .code-output) kuralı korunur. */
(function () {
    'use strict';

    var RESET_DELAY_MS = 2000;

    var containers = document.querySelectorAll('.markdown-content');
    if (!containers.length) {
        return;
    }

    function fallbackCopy(text) {
        var area = document.createElement('textarea');
        area.value = text;
        area.setAttribute('readonly', '');
        area.style.position = 'fixed';
        area.style.top = '-9999px';
        area.style.opacity = '0';
        document.body.appendChild(area);
        area.select();
        var ok = false;
        try {
            ok = document.execCommand('copy');
        } catch (e) {
            ok = false;
        }
        document.body.removeChild(area);
        return ok ? Promise.resolve() : Promise.reject(new Error('Copy failed'));
    }

    function copyText(text) {
        if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
            return navigator.clipboard.writeText(text).catch(function () {
                return fallbackCopy(text);
            });
        }
        return fallbackCopy(text);
    }

    function attachButton(preEl, codeEl, copyLabel, copiedLabel) {
        if (preEl.querySelector('.code-copy-btn')) {
            return;
        }
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'code-copy-btn';
        btn.textContent = copyLabel;
        btn.setAttribute('aria-label', copyLabel);

        var timerId = null;
        btn.addEventListener('click', function () {
            var raw = codeEl.textContent || '';
            copyText(raw).then(function () {
                if (timerId !== null) {
                    window.clearTimeout(timerId);
                }
                btn.textContent = '\u2713 ' + copiedLabel;
                btn.setAttribute('aria-label', copiedLabel);
                btn.classList.add('is-copied');
                timerId = window.setTimeout(function () {
                    btn.textContent = copyLabel;
                    btn.setAttribute('aria-label', copyLabel);
                    btn.classList.remove('is-copied');
                    timerId = null;
                }, RESET_DELAY_MS);
            }).catch(function () {
                // Pano erişimi reddedildiyse sessiz kal.
            });
        });

        preEl.appendChild(btn);
    }

    for (var c = 0; c < containers.length; c++) {
        var container = containers[c];
        var copyLabel = container.getAttribute('data-copy-label') || 'Copy';
        var copiedLabel = container.getAttribute('data-copied-label') || 'Copied';
        var codeBlocks = container.querySelectorAll('pre > code');
        for (var i = 0; i < codeBlocks.length; i++) {
            var codeEl = codeBlocks[i];
            var preEl = codeEl.parentElement;
            if (preEl && preEl.tagName === 'PRE') {
                attachButton(preEl, codeEl, copyLabel, copiedLabel);
            }
        }
    }
})();
