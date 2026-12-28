// Phones take the drawing surface away from a page left idle, and the app cannot redraw on it.
// The screen then stays white, so the page is reloaded. Saved records are not affected.
(function () {
    const contexts = new Set();
    const original = HTMLCanvasElement.prototype.getContext;

    function reload() {
        if (document.visibilityState !== 'visible') return;
        try {
            const last = Number(sessionStorage.getItem('fx.recovered') || 0);
            if (Date.now() - last < 10000) return; // never loop
            sessionStorage.setItem('fx.recovered', String(Date.now()));
        } catch (e) {}
        location.reload();
    }

    function check() {
        for (const gl of contexts) {
            if (gl.canvas.isConnected && gl.isContextLost()) return reload();
        }
    }

    HTMLCanvasElement.prototype.getContext = function (type, ...rest) {
        const context = original.call(this, type, ...rest);
        if (context && String(type).includes('webgl') && !contexts.has(context)) {
            contexts.add(context);
            // Canvas events do not leave the app's shadow root, so listen on the canvas itself.
            this.addEventListener('webglcontextlost', () => setTimeout(check, 500));
        }
        return context;
    };

    document.addEventListener('visibilitychange', () => setTimeout(check, 500));
    window.addEventListener('pageshow', () => setTimeout(check, 500));
})();
