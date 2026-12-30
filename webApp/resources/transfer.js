// Transfer between two devices with a code or a QR code, on any network.
// The data is compressed and encrypted here with a key made from the code, waits at most 15 minutes
// on this project's own Cloudflare relay (relay/worker.js), and is removed once received.
(function () {
    const RELAY = '__RELAY__'; // filled in when the site is built
    const LETTERS = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // none that look alike
    const LENGTH = 16;
    const MAX_BYTES = 1900000;
    const text = new TextEncoder();

    function random(length) {
        let value = '';
        const byte = new Uint8Array(1);
        while (value.length < length) {
            crypto.getRandomValues(byte);
            // Values above the last full round are dropped, so every letter is equally likely.
            if (byte[0] < 256 - (256 % LETTERS.length)) value += LETTERS[byte[0] % LETTERS.length];
        }
        return value;
    }

    const shown = code => code.match(/.{4}/g).join('-');

    /** The code gives both the name to call and the key; neither reveals the code. */
    async function derive(code, purpose = 'fxjournal-transfer-4') {
        const base = await crypto.subtle.importKey('raw', text.encode(code), 'PBKDF2', false, ['deriveBits']);
        const bits = new Uint8Array(await crypto.subtle.deriveBits(
            { name: 'PBKDF2', hash: 'SHA-256', salt: text.encode(purpose), iterations: 1000 } /* the code is long and random, so no slow stretching is needed */, base, 512));
        const name = Array.from(bits.slice(0, 32), b => b.toString(16).padStart(2, '0')).join('');
        const key = await crypto.subtle.importKey('raw', bits.slice(32, 64), 'AES-GCM', false, ['encrypt', 'decrypt']);
        return { name, key };
    }

    async function pipe(bytes, stream) {
        return new Uint8Array(await new Response(new Blob([bytes]).stream().pipeThrough(stream)).arrayBuffer());
    }

    /** Compressed and encrypted, so only a device with the code can read it. */
    async function seal(key, value) {
        const iv = crypto.getRandomValues(new Uint8Array(12));
        const packed = await pipe(text.encode(value), new CompressionStream('gzip'));
        const data = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, packed);
        return new Blob([iv, data]);
    }

    async function open(key, bytes) {
        const packed = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bytes.slice(0, 12) }, key, bytes.slice(12));
        return new TextDecoder().decode(await pipe(new Uint8Array(packed), new DecompressionStream('gzip')));
    }

    async function request(name, options) {
        let response;
        try {
            response = await fetch(RELAY + '/t/' + name, Object.assign({ cache: 'no-store', referrerPolicy: 'origin' }, options));
        } catch (e) {
            throw new Error('Could not reach the transfer service. Check your internet and try again.');
        }
        if (response.status === 404) throw new Error('Nothing found. Check the code. A code works once and lasts 15 minutes.');
        if (response.status === 429) throw new Error('Too many tries. Wait a minute and try again.');
        if (response.status === 413) throw new Error('The journal is too large to transfer. Use a backup file.');
        if (!response.ok) throw new Error('The transfer service is not available now. Try later or use a backup file.');
        return response;
    }

    function element(tag, props, parent) {
        const node = Object.assign(document.createElement(tag), props);
        if (parent) parent.appendChild(node);
        return node;
    }

    const STYLE =
        '#fx-transfer{position:fixed;inset:0;z-index:9;overflow:auto;background:#f4f6f8;color:#0f172a;font:16px/1.5 system-ui,sans-serif}' +
        '#fx-transfer .box{max-width:34rem;margin:0 auto;padding:16px}' +
        '#fx-transfer button{display:inline-block;margin:4px 8px 4px 0;padding:10px 16px;border:0;border-radius:10px;background:#0f5c46;color:#fff;font:inherit}' +
        '#fx-transfer button:disabled{opacity:.5}' +
        '#fx-transfer input,#fx-transfer .code{box-sizing:border-box;display:block;width:100%;margin:8px 0;padding:12px;border:1px solid #94a3b8;border-radius:10px;background:#fff;color:#0f172a;font:700 19px/1.4 monospace;text-align:center;text-transform:uppercase;user-select:all}' +
        '#fx-transfer .status{font-weight:700;min-height:1.5em}';

    // A scanned QR code opens the app with the transfer code after "#", which never reaches a server.
    // It is kept for this tab until used, so a reload while the app starts does not lose it.
    const LINK = /^#receive=([A-Za-z0-9-]+)$/;
    const KEPT = 'fx.scanned';
    let scanned = (location.hash.match(LINK) || [])[1] || '';
    try {
        if (scanned) sessionStorage.setItem(KEPT, scanned);
        else scanned = sessionStorage.getItem(KEPT) || '';
    } catch (e) { /* storage is blocked; the address alone is used */ }
    // Only its own link is cleared away; a sync link is read by sync.js.
    if (LINK.test(location.hash)) history.replaceState(null, '', location.pathname + location.search);
    // A scan into a tab that already shows the app only changes the address, so the page starts again.
    addEventListener('hashchange', () => { if (LINK.test(location.hash)) location.reload(); });
    window.fxScanned = () => scanned !== '';

    function qrImage(link) {
        const qr = qrcode(0, 'M');
        qr.addData(link);
        qr.make();
        const image = element('img', { src: qr.createDataURL(6, 24), alt: 'QR code for the other device' });
        image.style.cssText = 'display:block;width:100%;max-width:260px;margin:8px auto;image-rendering:pixelated;background:#fff';
        image.dataset.link = link;
        return image;
    }

    /** A full screen over the app. Typing and taps here stay away from the app underneath. */
    function overlay() {
        const root = element('div', { id: 'fx-transfer' });
        for (const type of ['keydown', 'keyup', 'keypress', 'paste', 'copy', 'pointerdown', 'pointerup']) {
            root.addEventListener(type, e => e.stopPropagation());
        }
        element('style', { textContent: STYLE }, root);
        return root;
    }

    // Shared with sync.js.
    window.fxKit = {
        derive, seal, open, random, shown, element, overlay, qr: qrImage,
        async call(path, options) {
            try {
                return await fetch(RELAY + path, Object.assign({ cache: 'no-store' }, options));
            } catch (e) {
                throw new Error('No connection to the sync service.');
            }
        },
    };

    window.fxTransfer = function (backupText, onReceived) {
        if (document.getElementById('fx-transfer')) return;
        const root = overlay();
        const box = element('div', { className: 'box' }, root);
        element('h2', { textContent: 'Transfer to another device' }, box);
        const body = element('div', {}, box);
        const status = element('p', { className: 'status' }, box);
        status.setAttribute('role', 'status');
        element('button', { textContent: 'Close', onclick: () => root.remove() }, box);
        document.documentElement.appendChild(root);

        const say = message => { status.textContent = message; };
        /** Uploads the encrypted data and shows the code for it. */
        async function send() {
            const code = random(LENGTH);
            say('Encrypting and sending…');
            const { name, key } = await derive(code);
            const sealed = await seal(key, backupText);
            if (sealed.size > MAX_BYTES) throw new Error('The journal is too large to transfer. Use a backup file.');
            await request(name, { method: 'PUT', body: sealed });
            body.textContent = '';
            element('p', { textContent: "Scan with the other device's camera." }, body);
            body.appendChild(qrImage(location.origin + location.pathname + '#receive=' + shown(code)));
            element('p', { textContent: 'Or type this code there:' }, body);
            element('div', { className: 'code', textContent: shown(code) }, body);
            element('button', {
                textContent: 'Copy code',
                onclick: () => navigator.clipboard.writeText(shown(code)).then(() => say('Copied.'), () => say('Select the code and copy it.')),
            }, body);
            say('Ready. It works once, within 15 minutes.');
            watch(name);
        }

        /** The upload disappears when the other device has received it. */
        async function watch(name) {
            const until = Date.now() + 14 * 60 * 1000;
            while (root.isConnected) {
                await new Promise(resolve => setTimeout(resolve, 5000));
                if (Date.now() > until) return say('Transfer failed: the code has expired. Send again.');
                let response;
                try {
                    response = await fetch(RELAY + '/t/' + name, { method: 'HEAD', cache: 'no-store' });
                } catch (e) {
                    continue; // offline for a moment
                }
                if (response.status === 404) return say('Transfer successful: the other device received the data.');
            }
        }

        async function receive(typed) {
            const code = typed.toUpperCase().replace(/[^A-Z0-9]/g, '');
            if (code.length !== LENGTH) throw new Error('The code has ' + LENGTH + ' letters and numbers.');
            say('Receiving…');
            const { name, key } = await derive(code);
            const bytes = new Uint8Array(await (await request(name)).arrayBuffer());
            let data;
            try {
                data = await open(key, bytes);
            } catch (e) {
                throw new Error('The data is damaged. Send it again.');
            }
            if (!root.isConnected) return; // closed while waiting
            root.remove();
            if (window.fxSync) window.fxSync.received(data, onReceived);
            else onReceived(data);
            // Used once. If this fails, it still expires by itself.
            request(name, { method: 'DELETE' }).catch(() => {});
        }

        element('p', { textContent: 'Copy your journal to another device on any network. It is encrypted with the code, so share the code only with yourself.' }, body);
        const sendButton = element('button', { textContent: 'Send: Get a Code with QR' }, body);
        element('p', { textContent: 'Or receive: type the code from the other device.' }, body);
        const input = element('input', { placeholder: 'XXXX-XXXX-XXXX-XXXX', maxLength: 32, autocomplete: 'off', spellcheck: false }, body);
        input.setAttribute('aria-label', 'Code');
        // The dashes appear by themselves; the cursor stays after the same letter.
        input.addEventListener('input', () => {
            const letters = value => value.toUpperCase().replace(/[^A-Z0-9]/g, '');
            const before = letters(input.value.slice(0, input.selectionStart)).length;
            const value = (letters(input.value).slice(0, LENGTH).match(/.{1,4}/g) || []).join('-');
            if (value === input.value) return;
            input.value = value;
            const at = before && before + Math.floor((before - 1) / 4);
            input.setSelectionRange(at, at);
        });
        const receiveButton = element('button', { textContent: 'Receive' }, body);

        sendButton.onclick = () => {
            sendButton.disabled = receiveButton.disabled = true;
            send().catch(error => {
                sendButton.disabled = receiveButton.disabled = false;
                say('Transfer failed: ' + error.message);
            });
        };
        receiveButton.onclick = () => {
            receiveButton.disabled = sendButton.disabled = true;
            receive(input.value).catch(error => {
                receiveButton.disabled = false;
                sendButton.disabled = !backupText;
                say('Transfer failed: ' + error.message);
            });
        };

        if (!window.crypto || !crypto.subtle || !window.CompressionStream) {
            sendButton.disabled = receiveButton.disabled = true;
            say('This browser does not support transfer. Use a backup file.');
        } else if (!backupText) {
            sendButton.disabled = true;
            say('This browser has no records to send.');
        }
        if (scanned && !receiveButton.disabled) {
            input.value = scanned;
            scanned = '';
            try { sessionStorage.removeItem(KEPT); } catch (e) {}
            receiveButton.click();
        }
    };
})();
