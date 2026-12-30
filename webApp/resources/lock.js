// An optional PIN screen and password-protected backup files. Everything stays in this browser.
// The PIN only guards the screen; it does not encrypt what the browser stores.
(function () {
    const KEY = 'fx.lock';
    const AWAY_MS = 60000; // long enough to pick a file without being locked out
    const TRIES = 'fx.lock.tries';
    const text = new TextEncoder();

    const toBase64 = bytes => {
        let binary = '';
        for (let i = 0; i < bytes.length; i += 32768) binary += String.fromCharCode(...bytes.subarray(i, i + 32768));
        return btoa(binary);
    };
    const fromBase64 = value => Uint8Array.from(atob(value), c => c.charCodeAt(0));

    async function stretch(secret, salt, use) {
        const base = await crypto.subtle.importKey('raw', text.encode(secret), 'PBKDF2', false, ['deriveBits', 'deriveKey']);
        const how = { name: 'PBKDF2', hash: 'SHA-256', salt, iterations: 600000 };
        if (use === 'hash') return toBase64(new Uint8Array(await crypto.subtle.deriveBits(how, base, 256)));
        return crypto.subtle.deriveKey(how, base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    }

    function saved() {
        try { return JSON.parse(localStorage.getItem(KEY)); } catch (e) { return null; }
    }
    const matches = async pin => {
        const lock = saved();
        return !lock || (await stretch(pin, fromBase64(lock.salt), 'hash')) === lock.hash;
    };

    function make(tag, props, parent) {
        const node = Object.assign(document.createElement(tag), props);
        if (parent) parent.appendChild(node);
        return node;
    }
    function secretField(parent, label, digits) {
        const input = make('input', { type: 'password', placeholder: label, autocomplete: 'off' }, parent);
        input.setAttribute('aria-label', label);
        if (digits) input.inputMode = 'numeric';
        return input;
    }

    // ---- The lock screen ----

    function lock() {
        if (!saved() || document.getElementById('fx-lock')) return;
        // A modal dialog keeps taps and keys away from everything behind it.
        const dialog = make('dialog', { id: 'fx-lock' }, document.documentElement);
        make('style', {
            textContent: '#fx-lock{position:fixed;inset:0;width:100%;height:100%;max-width:100%;max-height:100%;box-sizing:border-box;margin:0;padding:24px;border:0;background:#f4f6f8;color:#0f172a;font:16px/1.5 system-ui,sans-serif;text-align:center}' +
                '#fx-lock input,#fx-lock button{box-sizing:border-box;display:block;width:100%;max-width:18rem;margin:10px auto;padding:12px;border-radius:10px;font:inherit;text-align:center}' +
                '#fx-lock input{border:1px solid #94a3b8;background:#fff;color:#0f172a}#fx-lock button{border:0;background:#0f5c46;color:#fff}',
        }, dialog);
        make('h2', { textContent: 'FX Journal is locked' }, dialog);
        const form = make('form', {}, dialog);
        const input = secretField(form, 'PIN', true);
        const button = make('button', { textContent: 'Unlock', type: 'submit' }, form);
        const status = make('p', { textContent: '' }, dialog);
        status.setAttribute('role', 'status');
        make('p', { textContent: "Forgot the PIN? Clear this site's data in the browser, then restore a backup file." }, dialog).style.fontSize = '13px';
        let open = false;
        const tries = () => Number(localStorage.getItem(TRIES)) || 0;
        const hold = () => {
            button.disabled = true;
            status.textContent = 'Wrong PIN. Wait 30 seconds.';
            setTimeout(() => { button.disabled = false; }, 30000);
        };
        // Reloading the page does not give new quick tries.
        if (tries() >= 5) hold();
        form.onsubmit = async event => {
            event.preventDefault();
            button.disabled = true;
            if (await matches(input.value)) {
                localStorage.removeItem(TRIES);
                open = true;
                dialog.close();
                dialog.remove();
                return;
            }
            input.value = '';
            // Guessing gets slow after a few tries.
            localStorage.setItem(TRIES, String(tries() + 1));
            if (tries() >= 5) return hold();
            status.textContent = 'Wrong PIN.';
            button.disabled = false;
        };
        // Escape or the Back button must not get past it.
        dialog.addEventListener('cancel', event => event.preventDefault());
        dialog.addEventListener('close', () => { if (!open && dialog.isConnected) dialog.showModal(); });
        dialog.showModal();
    }

    // ---- Settings screens ----

    function screen(title) {
        if (document.getElementById('fx-transfer')) return null;
        const root = window.fxKit.overlay();
        const box = make('div', { className: 'box' }, root);
        make('h2', { textContent: title }, box);
        const body = make('div', {}, box);
        const status = make('p', { className: 'status' }, box);
        status.setAttribute('role', 'status');
        make('button', { textContent: 'Close', onclick: () => root.remove() }, box);
        document.documentElement.appendChild(root);
        return { root, body, say: message => { status.textContent = message; } };
    }

    function action(view, label, run) {
        const button = make('button', { textContent: label }, view.body);
        button.onclick = async () => {
            button.disabled = true;
            view.say('Working…');
            try { await run(); } catch (e) { view.say(e.message); }
            button.disabled = false;
        };
    }

    function settings() {
        const view = screen('App lock (PIN)');
        if (!view) return;
        const draw = () => {
            view.body.textContent = '';
            const on = !!saved();
            make('p', { textContent: 'Asks for a PIN when the app opens. It hides the screen only; it does not encrypt the stored data. If you forget the PIN, you must clear this site’s data, so keep a backup.' }, view.body);
            const current = on ? secretField(view.body, 'Current PIN', true) : null;
            const pin = secretField(view.body, 'New PIN (4 to 8 digits)', true);
            const again = secretField(view.body, 'Repeat new PIN', true);
            const check = async () => { if (current && !(await matches(current.value))) throw new Error('The current PIN is wrong.'); };
            action(view, on ? 'Change PIN' : 'Turn on', async () => {
                await check();
                if (!/^\d{4,8}$/.test(pin.value)) throw new Error('Use 4 to 8 digits.');
                if (pin.value !== again.value) throw new Error('The two PINs are different.');
                const salt = crypto.getRandomValues(new Uint8Array(16));
                localStorage.setItem(KEY, JSON.stringify({ salt: toBase64(salt), hash: await stretch(pin.value, salt, 'hash') }));
                draw();
                view.say('App lock is on.');
            });
            if (on) action(view, 'Turn off', async () => {
                await check();
                localStorage.removeItem(KEY);
                draw();
                view.say('App lock is off.');
            });
        };
        draw();
    }

    /** Downloads [backup] so that only the password can open it. */
    function save(backup, name) {
        const view = screen('Encrypted backup');
        if (!view) return;
        make('p', { textContent: 'Choose a password of at least 8 characters. Without it the file cannot be opened again, by anyone.' }, view.body);
        const password = secretField(view.body, 'Password');
        const again = secretField(view.body, 'Repeat password');
        action(view, 'Download', async () => {
            if (password.value.length < 8) throw new Error('Use at least 8 characters.');
            if (password.value !== again.value) throw new Error('The two passwords are different.');
            const salt = crypto.getRandomValues(new Uint8Array(16));
            const sealed = await window.fxKit.seal(await stretch(password.value, salt, 'key'), backup);
            const file = JSON.stringify({ fxEncrypted: 1, salt: toBase64(salt), data: toBase64(new Uint8Array(await sealed.arrayBuffer())) });
            const link = make('a', { href: URL.createObjectURL(new Blob([file], { type: 'application/json' })), download: name });
            link.click();
            setTimeout(() => URL.revokeObjectURL(link.href), 10000);
            view.say('Saved. Keep the password safe.');
        });
    }

    /** Gives [onText] a plain backup: at once, or after the right password. */
    function open(content, onText) {
        let file = null;
        try { file = JSON.parse(content); } catch (e) { /* the app reports it */ }
        if (!file || file.fxEncrypted !== 1) return onText(content);
        const view = screen('Encrypted backup');
        if (!view) return;
        const password = secretField(view.body, 'Password');
        action(view, 'Open', async () => {
            let plain;
            try {
                const key = await stretch(password.value, fromBase64(file.salt), 'key');
                plain = await window.fxKit.open(key, fromBase64(file.data));
            } catch (e) {
                throw new Error('Wrong password, or the file is damaged.');
            }
            view.root.remove();
            onText(plain);
        });
    }

    window.fxLock = { settings, save, open };

    let hiddenAt = 0;
    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'hidden') hiddenAt = Date.now();
        else if (hiddenAt && Date.now() - hiddenAt > AWAY_MS) lock();
    });
    lock();
})();
