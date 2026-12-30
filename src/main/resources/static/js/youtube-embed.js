// Lite YouTube facade + çoklu bölüm seçici: sayfa yüklenirken hiçbir YouTube iframe'i
// veya script'i eklenmez. Ziyaretçi oynat düğmesine tıkladığında youtube-nocookie.com
// (gizlilik artırılmış mod) üzerinden iframe dinamik olarak oluşturulur. Sayfa dili ile
// videonun konuşma dili farklıysa (ör. /tr sayfasında İngilizce video) oynatıcı arayüzü
// sayfa dilinde ve altyazı açık (cc_load_policy=1) olarak başlatılır.
(function () {
    'use strict';

    var VIDEO_ID_PATTERN = /^[A-Za-z0-9_-]{11}$/;
    var LANG_PATTERN = /^[a-z]{2}$/;

    function buildEmbedSrc(videoId, pageLang, audioLang) {
        var src = 'https://www.youtube-nocookie.com/embed/' + encodeURIComponent(videoId) + '?autoplay=1&rel=0';
        if (LANG_PATTERN.test(pageLang) && LANG_PATTERN.test(audioLang) && pageLang !== audioLang) {
            src += '&hl=' + encodeURIComponent(pageLang)
                + '&cc_load_policy=1&cc_lang_pref=' + encodeURIComponent(pageLang);
        }
        return src;
    }

    function loadIframe(container, videoId, title, pageLang, audioLang) {
        if (!container || !VIDEO_ID_PATTERN.test(videoId)) {
            return;
        }
        var iframe = document.createElement('iframe');
        iframe.className = 'yt-facade-iframe';
        iframe.src = buildEmbedSrc(videoId, pageLang, audioLang);
        iframe.title = title || 'YouTube video';
        iframe.allow = 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share';
        iframe.allowFullscreen = true;
        iframe.referrerPolicy = 'strict-origin-when-cross-origin';

        container.setAttribute('data-yt-loaded', 'true');
        container.innerHTML = '';
        container.appendChild(iframe);
    }

    function resolvePageLang(el) {
        var section = el ? el.closest('.lesson-video') : null;
        return section ? (section.getAttribute('data-page-lang') || '').trim().toLowerCase() : '';
    }

    function activateFacade(trigger) {
        var container = trigger.closest('.yt-facade');
        if (!container || container.getAttribute('data-yt-loaded') === 'true') {
            return;
        }
        var videoId = (trigger.getAttribute('data-video-id') || '').trim();
        if (!VIDEO_ID_PATTERN.test(videoId)) {
            return;
        }
        var title = trigger.getAttribute('data-video-title') || 'YouTube video';
        var audioLang = (trigger.getAttribute('data-audio-lang') || 'en').trim().toLowerCase();
        loadIframe(container, videoId, title, resolvePageLang(trigger), audioLang);
    }

    function selectVideoPart(partBtn) {
        var section = partBtn.closest('.lesson-video');
        if (!section) {
            return;
        }
        var videoId = (partBtn.getAttribute('data-video-id') || '').trim();
        if (!VIDEO_ID_PATTERN.test(videoId)) {
            return;
        }
        var title = partBtn.getAttribute('data-video-title') || 'YouTube video';
        var playLabel = partBtn.getAttribute('data-play-label') || title;
        var audioLang = (partBtn.getAttribute('data-audio-lang') || 'en').trim().toLowerCase();

        var parts = section.querySelectorAll('.lesson-video-part');
        for (var i = 0; i < parts.length; i++) {
            var active = parts[i] === partBtn;
            parts[i].classList.toggle('active', active);
            parts[i].setAttribute('aria-selected', active ? 'true' : 'false');
        }

        var externalLink = section.querySelector('.lesson-video-external');
        if (externalLink) {
            externalLink.href = 'https://www.youtube.com/watch?v=' + encodeURIComponent(videoId);
        }

        var container = section.querySelector('.yt-facade');
        if (!container) {
            return;
        }

        if (container.getAttribute('data-yt-loaded') === 'true') {
            loadIframe(container, videoId, title, resolvePageLang(partBtn), audioLang);
            return;
        }

        var trigger = container.querySelector('.yt-facade-trigger');
        if (trigger) {
            trigger.setAttribute('data-video-id', videoId);
            trigger.setAttribute('data-video-title', title);
            trigger.setAttribute('data-audio-lang', audioLang);
            trigger.setAttribute('aria-label', playLabel);
        }
        var thumb = container.querySelector('.yt-facade-thumb');
        if (thumb) {
            thumb.src = 'https://i.ytimg.com/vi/' + encodeURIComponent(videoId) + '/hqdefault.jpg';
            thumb.alt = title;
        }
    }

    document.addEventListener('click', function (event) {
        var partBtn = event.target.closest('.lesson-video-part');
        if (partBtn) {
            selectVideoPart(partBtn);
            return;
        }
        var trigger = event.target.closest('.yt-facade-trigger');
        if (trigger) {
            activateFacade(trigger);
        }
    });

    document.addEventListener('keydown', function (event) {
        if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') {
            return;
        }
        var current = event.target.closest ? event.target.closest('.lesson-video-part') : null;
        if (!current) {
            return;
        }
        var tablist = current.closest('.lesson-video-parts');
        if (!tablist) {
            return;
        }
        var tabs = Array.prototype.slice.call(tablist.querySelectorAll('.lesson-video-part'));
        var idx = tabs.indexOf(current);
        if (idx === -1 || tabs.length < 2) {
            return;
        }
        event.preventDefault();
        var nextIdx = event.key === 'ArrowRight'
            ? (idx + 1) % tabs.length
            : (idx - 1 + tabs.length) % tabs.length;
        tabs[nextIdx].focus();
        selectVideoPart(tabs[nextIdx]);
    });
})();
