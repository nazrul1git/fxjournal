// Direct transfer between two browsers with one short code (WebRTC).
// A free public PeerJS server only introduces the two browsers to each other; the introduction is
// encrypted with a key made from the code. The data goes from browser to browser and is not stored.
(function () {
    const LETTERS = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // none that look alike
    const LENGTH = 16;
    const MAX_LENGTH = 50 * 1024 * 1024;
    // STUN finds the way between networks; the PeerJS TURN relay is used when there is no direct way.
    const SERVERS = [
        { urls: 'stun:stun.l.google.com:19302' },
        { urls: ['turn:eu-0.turn.peerjs.com:3478', 'turn:us-0.turn.peerjs.com:3478'], username: 'peerjs', credential: 'peerjsp' },
    ];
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
    async function derive(code) {
        const base = await crypto.subtle.importKey('raw', text.encode(code), 'PBKDF2', false, ['deriveBits']);
        const bits = new Uint8Array(await crypto.subtle.deriveBits(
            { name: 'PBKDF2', hash: 'SHA-256', salt: text.encode('fxjournal-transfer-3'), iterations: 1000 } /* the code is long and random, so no slow stretching is needed */, base, 512));
        const name = 'fxj' + Array.from(bits.slice(0, 20), b => b.toString(16).padStart(2, '0')).join('');
        const key = await crypto.subtle.importKey('raw', bits.slice(32), 'AES-GCM', false, ['encrypt', 'decrypt']);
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
        return { iv: iv.buffer, data };
    }

    async function open(key, box) {
        const packed = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(box.iv) }, key, box.data);
        return new TextDecoder().decode(await pipe(new Uint8Array(packed), new DecompressionStream('gzip')));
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
    if (location.hash) history.replaceState(null, '', location.pathname + location.search);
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

    window.fxTransfer = function (backupText, onReceived) {
        if (document.getElementById('fx-transfer')) return;
        const root = element('div', { id: 'fx-transfer' });
        // Keeps typing and taps here away from the app underneath.
        for (const type of ['keydown', 'keyup', 'keypress', 'paste', 'copy', 'pointerdown', 'pointerup']) {
            root.addEventListener(type, e => e.stopPropagation());
        }
        element('style', { textContent: STYLE }, root);
        const box = element('div', { className: 'box' }, root);
        element('h2', { textContent: 'Direct transfer' }, box);
        const body = element('div', {}, box);
        const status = element('p', { className: 'status' }, box);
        status.setAttribute('role', 'status');
        let peer = null;
        const stop = () => {
            if (peer) peer.destroy();
            peer = null;
        };
        element('button', { textContent: 'Close', onclick: () => { stop(); root.remove(); } }, box);
        document.documentElement.appendChild(root);

        const say = message => { status.textContent = message; };
        const NO_WAY = 'Could not connect the two devices. Try again, use the same Wi-Fi, or use a backup file.';

        /** A connection to the introducing server, under [name] if one is given. */
        function join(name, onError) {
            const options = { config: { iceServers: SERVERS, iceTransportPolicy: window.fxTransferPolicy || 'all' } };
            const made = name ? new Peer(name, options) : new Peer('fxr' + random(24), options);
            peer = made;
            return new Promise((resolve, reject) => {
                const limit = setTimeout(() => reject(new Error('Could not reach the connection service. Check your internet and try again.')), 15000);
                made.on('open', () => { made.wasOpen = true; clearTimeout(limit); resolve(made); });
                // A phone drops the line when the page goes to the background; it is taken up again.
                made.on('disconnected', () => setTimeout(() => {
                    if (!made.destroyed && made.disconnected) made.reconnect();
                }, 1000));
                made.on('error', error => {
                    // Lines lost this way come back by themselves.
                    if (made.wasOpen && ['network', 'disconnected', 'socket-error', 'socket-closed', 'server-error'].includes(error.type)) return;
                    clearTimeout(limit);
                    const message = new Error(error.type === 'peer-unavailable'
                        ? 'No device is waiting with this code. Check it and keep the other page open.'
                        : NO_WAY);
                    reject(message);
                    if (onError) onError(message);
                });
            });
        }

        /** Shows a code and waits for the other device to use it. */
        async function send() {
            const code = random(LENGTH);
            say('Making your code…');
            const { name, key } = await derive(code);
            const made = await join(name, error => say(error.message));
            made.on('connection', connection => {
                say('Connecting…');
                connection.on('data', reply => {
                    if (reply === 'received') say('Sent. Check the other device to finish.');
                });
                connection.on('open', async () => {
                    say('Sending…');
                    connection.send(await seal(key, backupText));
                });
            });
            body.textContent = '';
            element('p', { textContent: "Scan with the other device's camera, and keep this page open." }, body);
            body.appendChild(qrImage(location.origin + location.pathname + '#receive=' + shown(code)));
            element('p', { textContent: 'Or type this code there:' }, body);
            element('div', { className: 'code', textContent: shown(code) }, body);
            element('button', {
                textContent: 'Copy code',
                onclick: () => navigator.clipboard.writeText(shown(code)).then(() => say('Copied.'), () => say('Select the code and copy it.')),
            }, body);
            say('Waiting for the other device…');
        }

        async function receive(typed) {
            const code = typed.toUpperCase().replace(/[^A-Z0-9]/g, '');
            if (code.length !== LENGTH) throw new Error('The code has ' + LENGTH + ' letters and numbers.');
            say('Connecting…');
            const { name, key } = await derive(code);
            stop();
            let fail;
            const failed = new Promise((_, reject) => { fail = reject; });
            const made = await join(null, error => fail(error));
            const connection = made.connect(name, { reliable: true });
            const arrived = new Promise(resolve => connection.on('data', resolve));
            const limit = setTimeout(() => fail(new Error(NO_WAY)), 45000);
            const box = await Promise.race([arrived, failed]);
            clearTimeout(limit);
            const data = await open(key, box);
            if (data.length > MAX_LENGTH) throw new Error('The data is too large.');
            if (!root.isConnected) return; // closed while waiting
            connection.send('received');
            root.remove();
            setTimeout(() => made.destroy(), 1500);
            onReceived(data);
        }

        element('p', { textContent: 'Copy your journal to another device. Keep this screen open on both. Nothing is stored online.' }, body);
        const sendButton = element('button', { textContent: 'Send: get a code' }, body);
        element('p', { textContent: 'Or receive: type the code from the other device.' }, body);
        const input = element('input', { placeholder: 'XXXX-XXXX-XXXX-XXXX', maxLength: 24, autocomplete: 'off', spellcheck: false }, body);
        input.setAttribute('aria-label', 'Code');
        const receiveButton = element('button', { textContent: 'Receive' }, body);

        sendButton.onclick = () => {
            sendButton.disabled = receiveButton.disabled = true;
            send().catch(error => {
                stop();
                sendButton.disabled = receiveButton.disabled = false;
                say(error.message);
            });
        };
        receiveButton.onclick = () => {
            receiveButton.disabled = sendButton.disabled = true;
            receive(input.value).catch(error => {
                stop();
                receiveButton.disabled = false;
                sendButton.disabled = !backupText;
                say(error.message);
            });
        };

        if (!window.RTCPeerConnection || !window.Peer || !window.crypto || !crypto.subtle || !window.CompressionStream) {
            sendButton.disabled = receiveButton.disabled = true;
            say('This browser does not support direct transfer. Use a backup file.');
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
