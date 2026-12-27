// Offline support and the "new version" notice. No server is involved: the browser compares sw.js.
(() => {
    if (!('serviceWorker' in navigator)) return;
    let reloading = false;

    function notice(worker) {
        if (document.getElementById('update-notice')) return;
        const box = document.createElement('div');
        box.id = 'update-notice';
        box.setAttribute('role', 'alert');
        box.style.cssText = 'position:fixed;left:12px;right:12px;top:12px;max-width:28rem;margin:auto;z-index:1000;' +
            'display:flex;gap:8px;align-items:center;padding:12px;border-radius:12px;background:#14532d;color:#fff;' +
            'font:14px system-ui,sans-serif;box-shadow:0 4px 16px rgba(0,0,0,.35)';
        const text = document.createElement('span');
        text.textContent = 'A new version is available.';
        text.style.flex = '1';
        const button = (label, style, action) => {
            const element = document.createElement('button');
            element.textContent = label;
            element.style.cssText = 'border:0;border-radius:8px;padding:8px 12px;font:inherit;cursor:pointer;' + style;
            element.onclick = action;
            return element;
        };
        box.append(
            text,
            button('Later', 'background:transparent;color:#fff', () => box.remove()),
            button('Update', 'background:#fff;color:#14532d;font-weight:600', () => {
                reloading = true;
                worker.postMessage('update');
            }),
        );
        document.documentElement.appendChild(box);
    }

    navigator.serviceWorker.addEventListener('controllerchange', () => {
        if (reloading) location.reload();
    });

    navigator.serviceWorker.register('sw.js').then(registration => {
        // A version that finished downloading earlier.
        if (registration.waiting && navigator.serviceWorker.controller) notice(registration.waiting);
        const watch = worker => {
            if (!worker) return;
            worker.addEventListener('statechange', () => {
                // Without a controller this is the first visit, not an update.
                if (worker.state === 'installed' && navigator.serviceWorker.controller) notice(worker);
            });
        };
        // The download may have started before this script was listening.
        watch(registration.installing);
        registration.addEventListener('updatefound', () => watch(registration.installing));
        const check = () => registration.update().catch(() => {});
        document.addEventListener('visibilitychange', () => {
            if (document.visibilityState === 'visible') check();
        });
        setInterval(check, 30 * 60 * 1000);
    }).catch(() => {});
})();
