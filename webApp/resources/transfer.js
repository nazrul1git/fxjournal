// Transfer between two browsers with a short random code, on any network.
// The data is compressed and encrypted here with a key made from the code, then waits for a few
// hours on the public ntfy.sh service until the other browser fetches it. The code is never sent.
(function () {
    const SERVICE = 'https://ntfy.sh/';
    const LETTERS = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // none that look alike
    const LENGTH = 10;
    const MAX_BYTES = 2 * 1024 * 1024;

    function newCode() {
        let code = '';
        const byte = new Uint8Array(1);
        while (code.length < LENGTH) {
            crypto.getRandomValues(byte);
            // Values above the last full round are dropped, so every letter is equally likely.
            if (byte[0] < 256 - (256 % LETTERS.length)) code += LETTERS[byte[0] % LETTERS.length];
        }
        return code;
    }

    const shown = code => code.slice(0, 5) + '-' + code.slice(5);

    /** The code gives both the place to look and the key; neither reveals the code. */
    async function derive(code) {
        const text = new TextEncoder();
        const base = await crypto.subtle.importKey('raw', text.encode(code), 'PBKDF2', false, ['deriveBits']);
        const bits = new Uint8Array(await crypto.subtle.deriveBits(
            { name: 'PBKDF2', hash: 'SHA-256', salt: text.encode('fxjournal-transfer-1'), iterations: 600000 }, base, 512));
        const topic = 'fxj-' + Array.from(bits.slice(0, 24), b => b.toString(16).padStart(2, '0')).join('');
        const key = await crypto.subtle.importKey('raw', bits.slice(32), 'AES-GCM', false, ['encrypt', 'decrypt']);
        return { topic, key };
    }

    async function pipe(bytes, stream) {
        return new Uint8Array(await new Response(new Blob([bytes]).stream().pipeThrough(stream)).arrayBuffer());
    }

    async function request(url, options) {
        let response;
        try {
            response = await fetch(url, Object.assign({ cache: 'no-store', referrerPolicy: 'no-referrer' }, options));
        } catch (e) {
            throw new Error('Could not reach the transfer service. Check your internet and try again.');
        }
        if (response.status === 429) throw new Error('The transfer service is busy (limit reached). Try later or use a backup file.');
        if (response.status === 413) throw new Error('The journal is too large for code transfer. Use a backup file.');
        if (!response.ok) throw new Error('The transfer service refused the request (' + response.status + '). Use a backup file.');
        return response;
    }

    async function send(text) {
        const code = newCode();
        const { topic, key } = await derive(code);
        const packed = await pipe(new TextEncoder().encode(text), new CompressionStream('gzip'));
        const iv = crypto.getRandomValues(new Uint8Array(12));
        const sealed = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, packed));
        const body = new Blob([iv, sealed]);
        if (body.size > MAX_BYTES) throw new Error('The journal is too large for code transfer. Use a backup file.');
        await request(SERVICE + topic + '?filename=fxj.bin', { method: 'PUT', body });
        return code;
    }

    async function receive(typed) {
        const code = typed.toUpperCase().replace(/[^A-Z0-9]/g, '');
        if (code.length !== LENGTH) throw new Error('The code has ' + LENGTH + ' letters and numbers.');
        const { topic, key } = await derive(code);
        const list = await (await request(SERVICE + topic + '/json?poll=1')).text();
        const found = list.split('\n').filter(Boolean).map(line => JSON.parse(line))
            .filter(m => m.attachment && m.attachment.url.startsWith(SERVICE)).pop();
        if (!found) throw new Error('Nothing found. Check the code. A code lasts about 3 hours.');
        const bytes = new Uint8Array(await (await request(found.attachment.url)).arrayBuffer());
        try {
            const packed = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bytes.slice(0, 12) }, key, bytes.slice(12));
            return new TextDecoder().decode(await pipe(new Uint8Array(packed), new DecompressionStream('gzip')));
        } catch (e) {
            throw new Error('The data is damaged. Send it again with a new code.');
        }
    }

    function element(tag, props, parent) {
        const node = Object.assign(document.createElement(tag), props);
        if (parent) parent.appendChild(node);
        return node;
    }

    const STYLE =
        '#fx-transfer{position:fixed;inset:0;z-index:9;overflow:auto;background:#f4f6f8;color:#0f172a;font:16px/1.5 system-ui,sans-serif}' +
        '#fx-transfer .box{max-width:34rem;margin:0 auto;padding:16px}' +
        '#fx-transfer button{display:inline-block;margin:4px 8px 4px 0;padding:12px 18px;border:0;border-radius:10px;background:#0f5c46;color:#fff;font:inherit}' +
        '#fx-transfer button:disabled{opacity:.5}' +
        '#fx-transfer input,#fx-transfer .code{box-sizing:border-box;display:block;width:100%;margin:8px 0;padding:12px;border:1px solid #94a3b8;border-radius:10px;background:#fff;color:#0f172a;font:700 26px/1.4 monospace;text-align:center;letter-spacing:2px;text-transform:uppercase;user-select:all}' +
        '#fx-transfer .status{font-weight:700;min-height:1.5em}';

    window.fxTransfer = function (backupText, onReceived) {
        if (document.getElementById('fx-transfer')) return;
        const root = element('div', { id: 'fx-transfer' });
        // Keeps typing and taps here away from the app underneath.
        for (const type of ['keydown', 'keyup', 'keypress', 'paste', 'copy', 'pointerdown', 'pointerup']) {
            root.addEventListener(type, e => e.stopPropagation());
        }
        element('style', { textContent: STYLE }, root);
        const box = element('div', { className: 'box' }, root);
        element('h2', { textContent: 'Transfer with code' }, box);
        const body = element('div', {}, box);
        const status = element('p', { className: 'status' }, box);
        status.setAttribute('role', 'status');
        element('button', { textContent: 'Close', onclick: () => root.remove() }, box);
        document.documentElement.appendChild(root);

        const say = text => { status.textContent = text; };

        element('p', { textContent: 'Send your journal from one device to another. Any network works. Your data is encrypted with the code, so share the code only with yourself.' }, body);
        const sendButton = element('button', { textContent: 'Send: get a code' }, body);
        element('p', { textContent: 'Or receive: type the code from the other device.' }, body);
        const input = element('input', { placeholder: 'XXXXX-XXXXX', maxLength: 14, autocomplete: 'off', spellcheck: false }, body);
        input.setAttribute('aria-label', 'Code');
        const receiveButton = element('button', { textContent: 'Receive' }, body);

        sendButton.onclick = async () => {
            sendButton.disabled = true;
            say('Encrypting and sending…');
            try {
                const code = await send(backupText);
                body.textContent = '';
                element('p', { textContent: 'Type this code on the other device (Settings → Backup → Transfer with code). It lasts about 3 hours.' }, body);
                element('div', { className: 'code', textContent: shown(code) }, body);
                element('button', {
                    textContent: 'Copy code',
                    onclick: () => navigator.clipboard.writeText(shown(code)).then(() => say('Copied.'), () => say('Select the code and copy it.')),
                }, body);
                say('Ready.');
            } catch (error) {
                sendButton.disabled = false;
                say(error.message);
            }
        };

        receiveButton.onclick = async () => {
            receiveButton.disabled = true;
            say('Looking for your data…');
            try {
                const text = await receive(input.value);
                if (!root.isConnected) return; // closed while waiting
                root.remove();
                onReceived(text);
            } catch (error) {
                receiveButton.disabled = false;
                say(error.message);
            }
        };

        if (!window.crypto || !crypto.subtle || !window.CompressionStream) {
            sendButton.disabled = receiveButton.disabled = true;
            say('This browser does not support code transfer. Use a backup file.');
        } else if (!backupText) {
            sendButton.disabled = true;
            say('This browser has no records to send.');
        }
    };
})();
