// A loading animation while the app downloads and starts; removed once the app has drawn.
(function () {
    const splash = document.createElement('div');
    splash.id = 'splash';
    splash.setAttribute('role', 'status');
    splash.innerHTML =
        '<div class="mark">FX</div><div class="name">FX Journal</div>' +
        '<div class="bars"><i></i><i></i><i></i><i></i><i></i></div>' +
        '<div class="note">Loading…</div>';
    // Outside <body>, because the app takes the body over while it starts.
    document.documentElement.appendChild(splash);

    function canvasIn(root) {
        if (!root) return null;
        const direct = root.querySelector('canvas');
        if (direct) return direct;
        for (const element of root.querySelectorAll('*')) {
            const inner = element.shadowRoot && canvasIn(element.shadowRoot);
            if (inner) return inner;
        }
        return null;
    }

    const started = Date.now();
    const timer = setInterval(() => {
        const body = document.body;
        const canvas = body && (canvasIn(body.shadowRoot) || canvasIn(body));
        if (canvas && canvas.width > 0) {
            clearInterval(timer);
            // Give the first frame time to appear.
            setTimeout(() => splash.remove(), 600);
        } else if (Date.now() - started > 30000) {
            splash.querySelector('.note').textContent =
                'Still loading. Check your internet connection, then reload the page.';
        }
    }, 150);
})();
