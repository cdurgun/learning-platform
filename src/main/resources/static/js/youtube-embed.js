// Lite YouTube facade: sayfa yüklenirken hiçbir YouTube iframe'i veya script'i
// eklenmez. Ziyaretçi oynat düğmesine tıkladığında youtube-nocookie.com (gizlilik
// artırılmış mod) üzerinden iframe dinamik olarak oluşturulur.
(function () {
    'use strict';

    var VIDEO_ID_PATTERN = /^[A-Za-z0-9_-]{11}$/;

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

        var iframe = document.createElement('iframe');
        iframe.className = 'yt-facade-iframe';
        iframe.src = 'https://www.youtube-nocookie.com/embed/' + encodeURIComponent(videoId) + '?autoplay=1&rel=0';
        iframe.title = title;
        iframe.allow = 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share';
        iframe.allowFullscreen = true;
        iframe.referrerPolicy = 'strict-origin-when-cross-origin';

        container.setAttribute('data-yt-loaded', 'true');
        container.innerHTML = '';
        container.appendChild(iframe);
    }

    document.addEventListener('click', function (event) {
        var trigger = event.target.closest('.yt-facade-trigger');
        if (!trigger) {
            return;
        }
        activateFacade(trigger);
    });
})();
