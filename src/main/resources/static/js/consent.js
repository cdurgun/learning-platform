// Çerez onayı. Banner (fragments/layout.html :: footer) yalnızca özellik açıkken sayfada
// bulunur; yoksa bu dosya hiç yüklenmez. Tercih sunucuya gönderilmez, tarayıcıda
// localStorage'da tutulur: { version, choice: 'accepted' | 'rejected', date }.
(function () {
    'use strict';

    var STORAGE_KEY = 'lfx-consent';
    // Onayın kapsamı değişirse (örn. yeni bir çerez kategorisi) artırılır: eski kayıt
    // geçersiz sayılır ve tercih yeniden sorulur.
    var CONSENT_VERSION = 1;
    var GA4_ID_PATTERN = /^G-[A-Za-z0-9]+$/;

    var banner = document.getElementById('cookie-consent');
    if (!banner) {
        return;
    }

    var ga4Id = (banner.getAttribute('data-ga4-id') || '').trim();
    var hasValidGa4 = GA4_ID_PATTERN.test(ga4Id);
    var analyticsLoaded = false;

    var settings = banner.querySelector('[data-consent-settings]');
    var analyticsToggle = banner.querySelector('[data-consent-analytics]');
    var settingsButton = banner.querySelector('[data-consent-action="settings"]');
    var saveButton = banner.querySelector('[data-consent-action="save"]');

    function readConsent() {
        try {
            var state = JSON.parse(window.localStorage.getItem(STORAGE_KEY));
            if (state && state.version === CONSENT_VERSION
                    && (state.choice === 'accepted' || state.choice === 'rejected')) {
                return state;
            }
        } catch (e) {
            // localStorage kapalı ya da kayıt bozuk: tercih yok sayılır.
        }
        return null;
    }

    function storeConsent(choice) {
        var state = {version: CONSENT_VERSION, choice: choice, date: new Date().toISOString()};
        try {
            window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
        } catch (e) {
            // Saklanamazsa tercih yalnızca bu sayfa için geçerli olur.
        }
        return state;
    }

    function ensureGtag() {
        window.dataLayer = window.dataLayer || [];
        if (typeof window.gtag !== 'function') {
            window.gtag = function () {
                window.dataLayer.push(arguments);
            };
        }
    }

    // Strict Consent Mode v2: ziyaretçi açıkça "Kabul Et" demedikçe gtag.js hiç yüklenmez,
    // Google'a istek gitmez ve analitik çerezi oluşturulmaz. Reklam depolaması her zaman
    // kapalı tutulur (AdSense ayrı ve sertifikalı bir CMP ile yönetilecektir).
    function enableAnalytics() {
        if (!hasValidGa4) {
            return;
        }
        window['ga-disable-' + ga4Id] = false;
        ensureGtag();

        if (!analyticsLoaded) {
            window.gtag('consent', 'default', {
                analytics_storage: 'granted',
                ad_storage: 'denied',
                ad_user_data: 'denied',
                ad_personalization: 'denied'
            });
            window.gtag('js', new Date());
            window.gtag('config', ga4Id);

            var script = document.createElement('script');
            script.async = true;
            script.src = 'https://www.googletagmanager.com/gtag/js?id=' + encodeURIComponent(ga4Id);
            document.head.appendChild(script);
            analyticsLoaded = true;
        } else {
            window.gtag('consent', 'update', {
                analytics_storage: 'granted'
            });
            window.gtag('config', ga4Id);
        }
    }

    function disableAnalytics() {
        if (!hasValidGa4) {
            return;
        }
        window['ga-disable-' + ga4Id] = true;
        if (analyticsLoaded && typeof window.gtag === 'function') {
            window.gtag('consent', 'update', {
                analytics_storage: 'denied'
            });
        }
    }

    function applyConsent(state) {
        if (!state) {
            return;
        }
        if (state.choice === 'accepted') {
            enableAnalytics();
        } else if (state.choice === 'rejected') {
            disableAnalytics();
        }
    }

    // Banner sabit konumlu (position: fixed) olduğu için sayfanın sonundaki footer'ın üstüne
    // biner. Açıkken body'nin altına banner'ın o an kapladığı kadar boşluk bırakılır, böylece
    // footer banner'ın üstüne kaydırılabilir; kapanınca boşluk kalkar. Yükseklik ölçülür,
    // sabit yazılmaz: ayarlar paneli, dil ve ekran genişliği banner'ın boyunu değiştirir.
    function reserveSpace() {
        document.body.style.paddingBottom = banner.hidden
            ? ''
            : Math.ceil(document.documentElement.clientHeight - banner.getBoundingClientRect().top) + 'px';
    }

    function showSettings(visible) {
        settings.hidden = !visible;
        saveButton.hidden = !visible;
        settingsButton.hidden = visible;
        reserveSpace();
    }

    function openBanner(withSettings) {
        var state = readConsent();
        analyticsToggle.checked = !!state && state.choice === 'accepted';
        showSettings(withSettings);
        banner.hidden = false;
        reserveSpace();
    }

    function choose(choice) {
        banner.hidden = true;
        reserveSpace();
        applyConsent(storeConsent(choice));
    }

    document.addEventListener('click', function (event) {
        if (event.target.closest('[data-consent-open]')) {
            openBanner(true);
            banner.focus();
            return;
        }
        var button = event.target.closest('[data-consent-action]');
        if (!button || !banner.contains(button)) {
            return;
        }
        var action = button.getAttribute('data-consent-action');
        if (action === 'settings') {
            showSettings(true);
        } else if (action === 'accept') {
            choose('accepted');
        } else if (action === 'reject') {
            choose('rejected');
        } else if (action === 'save') {
            choose(analyticsToggle.checked ? 'accepted' : 'rejected');
        }
    });

    window.addEventListener('resize', reserveSpace);

    var stored = readConsent();
    if (stored) {
        applyConsent(stored);
    } else {
        openBanner(false);
    }
})();
