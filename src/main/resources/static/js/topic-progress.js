(function () {
    'use strict';

    var forms = document.querySelectorAll('[data-topic-progress-form]');
    if (!forms.length) {
        return;
    }

    var inFlight = false;

    function setButtonsDisabled(disabled) {
        var buttons = document.querySelectorAll('[data-topic-progress-form] [data-progress-btn]');
        for (var i = 0; i < buttons.length; i++) {
            buttons[i].disabled = disabled;
        }
    }

    function showError(message) {
        var errorEl = document.querySelector('[data-progress-error]');
        if (!errorEl) {
            return;
        }
        if (message) {
            errorEl.textContent = message;
            errorEl.hidden = false;
        } else {
            errorEl.textContent = '';
            errorEl.hidden = true;
        }
    }

    function applyCompletedState(topicSlug, completed) {
        for (var i = 0; i < forms.length; i++) {
            var form = forms[i];
            var input = form.querySelector('[data-progress-input]');
            var btn = form.querySelector('[data-progress-btn]');
            var icon = form.querySelector('.topic-progress-icon');
            var label = form.querySelector('[data-progress-label]');

            if (input) {
                input.value = completed ? 'false' : 'true';
            }
            if (btn) {
                btn.classList.toggle('btn-success', completed);
                btn.classList.toggle('is-completed', completed);
                btn.classList.toggle('btn-outline-success', !completed);
                btn.setAttribute('aria-pressed', completed ? 'true' : 'false');
                btn.setAttribute('title', completed
                    ? (form.getAttribute('data-title-unmark') || '')
                    : (form.getAttribute('data-label-complete') || ''));
            }
            if (icon) {
                icon.textContent = completed ? '\u2713' : '\u25CB';
            }
            if (label) {
                label.textContent = completed
                    ? (form.getAttribute('data-label-completed') || '')
                    : (form.getAttribute('data-label-complete') || '');
            }
        }

        var box = document.querySelector('[data-topic-progress-box]');
        if (box) {
            box.classList.toggle('is-completed', completed);
            var promptEl = box.querySelector('[data-progress-prompt]');
            var refForm = forms[0];
            if (promptEl && refForm) {
                promptEl.textContent = completed
                    ? (refForm.getAttribute('data-prompt-completed') || '')
                    : (refForm.getAttribute('data-prompt-incomplete') || '');
            }
        }

        if (topicSlug) {
            var sidebarLinks = document.querySelectorAll('[data-sidebar-topic]');
            for (var j = 0; j < sidebarLinks.length; j++) {
                if (sidebarLinks[j].getAttribute('data-sidebar-topic') === topicSlug) {
                    var check = sidebarLinks[j].querySelector('[data-sidebar-check]');
                    if (check) {
                        check.hidden = !completed;
                    }
                }
            }
        }
    }

    function handleSubmit(event) {
        event.preventDefault();
        if (inFlight) {
            return;
        }

        var form = event.currentTarget;
        var body = new URLSearchParams(new FormData(form)).toString();
        inFlight = true;
        setButtonsDisabled(true);
        showError('');

        fetch(form.action, {
            method: 'POST',
            credentials: 'same-origin',
            headers: {
                'Accept': 'application/json',
                'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8'
            },
            body: body
        }).then(function (response) {
            if (response.status === 401) {
                window.location.href = form.getAttribute('data-login-url') || '/en/login';
                return null;
            }
            if (!response.ok) {
                throw new Error('HTTP ' + response.status);
            }
            return response.json();
        }).then(function (data) {
            if (data && typeof data.completed === 'boolean') {
                applyCompletedState(data.topicSlug || form.getAttribute('data-topic-slug'), data.completed);
            }
        }).catch(function () {
            showError(form.getAttribute('data-error-text') || 'Could not update progress.');
        }).finally(function () {
            inFlight = false;
            setButtonsDisabled(false);
        });
    }

    for (var i = 0; i < forms.length; i++) {
        forms[i].addEventListener('submit', handleSubmit);
    }
})();
