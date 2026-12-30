// Direct transfer between two browsers with one short code (WebRTC).
// A free public PeerJS server only introduces the two browsers to each other; the introduction is
// encrypted with a key made from the code. The data goes from browser to browser and is not stored.
(function () {
    const BROKER = 'wss://0.peerjs.com/peerjs?key=peerjs';
    const LETTERS = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // none that look alike
    const LENGTH = 16;
    const CHUNK = 8000;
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
            { name: 'PBKDF2', hash: 'SHA-256', salt: text.encode('fxjournal-transfer-2'), iterations: 200000 }, base, 512));
        const name = 'fxj' + Array.from(bits.slice(0, 20), b => b.toString(16).padStart(2, '0')).join('');
        const key = await crypto.subtle.importKey('raw', bits.slice(32), 'AES-GCM', false, ['encrypt', 'decrypt']);
        return { name, key };
    }

    async function seal(key, description) {
        const iv = crypto.getRandomValues(new Uint8Array(12));
        const data = text.encode(JSON.stringify({ type: description.type, sdp: description.sdp }));
        const sealed = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, data));
        return { iv: Array.from(iv), data: Array.from(sealed) };
    }

    async function open(key, box) {
        const data = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(box.iv) }, key, new Uint8Array(box.data));
        return JSON.parse(new TextDecoder().decode(data));
    }

    /** A line to the introducing server under [name]. */
    function broker(name, onMessage, onLost) {
        return new Promise((resolve, reject) => {
            const socket = new WebSocket(BROKER + '&id=' + name + '&token=' + random(12) + '&version=1.5.4');
            let beat = null;
            let ready = false;
            const limit = setTimeout(() => socket.close(), 15000);
            const line = {
                send: (type, dst, payload) => socket.send(JSON.stringify({ type, dst, payload })),
                close: () => { line.closed = true; clearInterval(beat); socket.close(); },
                closed: false,
            };
            socket.onmessage = e => {
                const message = JSON.parse(e.data);
                if (message.type === 'OPEN') {
                    ready = true;
                    clearTimeout(limit);
                    beat = setInterval(() => socket.send('{"type":"HEARTBEAT"}'), 5000);
                    resolve(line);
                } else {
                    onMessage(message, line);
                }
            };
            socket.onclose = () => {
                clearInterval(beat);
                if (!ready) reject(new Error('Could not reach the connection service. Check your internet and try again.'));
                else if (!line.closed) onLost();
            };
        });
    }

    /** Waits until the browser has collected its addresses, so one message holds everything. */
    function gathered(peer) {
        return new Promise(resolve => {
            if (peer.iceGatheringState === 'complete') return resolve();
            peer.addEventListener('icegatheringstatechange', () => {
                if (peer.iceGatheringState === 'complete') resolve();
            });
            setTimeout(resolve, 4000);
        });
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
        let line = null;
        const stop = () => {
            if (line) line.close();
            if (peer) peer.close();
            line = peer = null;
        };
        element('button', { textContent: 'Close', onclick: () => { stop(); root.remove(); } }, box);
        document.documentElement.appendChild(root);

        const say = message => { status.textContent = message; };
        const NO_WAY = 'Could not connect the two devices. Try again, use the same Wi-Fi, or use a backup file.';

        function connect() {
            const made = new RTCPeerConnection({ iceServers: SERVERS, iceTransportPolicy: window.fxTransferPolicy || 'all' });
            made.addEventListener('connectionstatechange', () => {
                if (made === peer && made.connectionState === 'failed') say(NO_WAY);
            });
            peer = made;
            return made;
        }

        /** Shows a code and waits for the other device to use it. */
        async function send() {
            const code = random(LENGTH);
            say('Making your code…');
            const { name, key } = await derive(code);
            let used = false;
            line = await broker(name, async message => {
                if (message.type !== 'OFFER' || used) return;
                let offer;
                try {
                    offer = await open(key, message.payload);
                } catch (e) {
                    return; // not made with this code
                }
                used = true;
                say('Connecting…');
                connect().ondatachannel = e => {
                    const channel = e.channel;
                    channel.onopen = async () => {
                        say('Connected. Sending…');
                        channel.send(JSON.stringify({ length: backupText.length }));
                        for (let at = 0; at < backupText.length; at += CHUNK) {
                            while (channel.bufferedAmount > 1000000) await new Promise(r => setTimeout(r, 50));
                            channel.send(backupText.slice(at, at + CHUNK));
                        }
                    };
                    channel.onmessage = reply => {
                        if (reply.data === 'received') {
                            say('Sent. Check the other device to finish.');
                            line.close();
                        }
                    };
                };
                await peer.setRemoteDescription(offer);
                await peer.setLocalDescription(await peer.createAnswer());
                await gathered(peer);
                line.send('ANSWER', message.src, await seal(key, peer.localDescription));
            }, () => say('The connection was lost. Close and try again.'));
            body.textContent = '';
            element('p', { textContent: 'Type this code on the other device, and keep this page open.' }, body);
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
            const made = connect();
            const channel = made.createDataChannel('fx');
            const arrived = new Promise((resolve, reject) => {
                let length = null;
                let got = 0;
                const parts = [];
                const limit = setTimeout(() => reject(new Error('No answer. Check the code and keep the other page open.')), 30000);
                channel.onmessage = message => {
                    if (length === null) {
                        clearTimeout(limit);
                        length = JSON.parse(message.data).length;
                        if (!(length > 0 && length <= MAX_LENGTH)) reject(new Error('The data is too large.'));
                        return;
                    }
                    parts.push(message.data);
                    got += message.data.length;
                    say('Receiving… ' + Math.floor(got * 100 / length) + '%');
                    if (got >= length) resolve(parts.join(''));
                };
                made.addEventListener('connectionstatechange', () => {
                    if (made.connectionState === 'failed') reject(new Error(NO_WAY));
                });
                broker('fxr' + random(24), async answer => {
                    if (answer.type === 'ANSWER') await made.setRemoteDescription(await open(key, answer.payload));
                    if (answer.type === 'EXPIRE') reject(new Error('No device is waiting with this code.'));
                }, () => {}).then(async opened => {
                    line = opened;
                    await made.setLocalDescription(await made.createOffer());
                    await gathered(made);
                    opened.send('OFFER', name, await seal(key, made.localDescription));
                }).catch(reject);
            });
            const data = await arrived;
            if (!root.isConnected) return; // closed while waiting
            channel.send('received');
            root.remove();
            const done = peer;
            line.close();
            setTimeout(() => done.close(), 1000);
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

        if (!window.RTCPeerConnection || !window.crypto || !crypto.subtle) {
            sendButton.disabled = receiveButton.disabled = true;
            say('This browser does not support direct transfer. Use a backup file.');
        } else if (!backupText) {
            sendButton.disabled = true;
            say('This browser has no records to send.');
        }
    };
})();
