// Direct transfer between two browsers (WebRTC). The two people's codes are passed by hand;
// the data goes straight from one browser to the other and is not stored anywhere in between.
(function () {
    const PREFIX = 'FXJ1.';
    const CHUNK = 8000;
    const MAX_LENGTH = 50 * 1024 * 1024;
    // Only tells a browser its own public address, so two networks can find each other. It never gets the data.
    const SERVERS = [{ urls: 'stun:stun.l.google.com:19302' }];

    async function pipe(bytes, stream) {
        return new Uint8Array(await new Response(new Blob([bytes]).stream().pipeThrough(stream)).arrayBuffer());
    }

    async function encode(description) {
        const bytes = new TextEncoder().encode(JSON.stringify({ t: description.type, s: description.sdp }));
        const packed = await pipe(bytes, new CompressionStream('deflate-raw'));
        return PREFIX + btoa(String.fromCharCode(...packed));
    }

    async function decode(code, type) {
        const clean = code.replace(/\s+/g, '');
        if (!clean.startsWith(PREFIX)) throw new Error('This is not an FX Journal code.');
        let value;
        try {
            const packed = Uint8Array.from(atob(clean.slice(PREFIX.length)), c => c.charCodeAt(0));
            value = JSON.parse(new TextDecoder().decode(await pipe(packed, new DecompressionStream('deflate-raw'))));
        } catch (e) {
            throw new Error('The code is incomplete. Copy all of it and try again.');
        }
        if (value.t !== type) {
            throw new Error(type === 'offer' ? 'Paste the code from the sending browser.' : 'Paste the reply code from the receiving browser.');
        }
        return { type: value.t, sdp: value.s };
    }

    /** Waits until the browser has collected its addresses, so one code holds everything. */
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
        '#fx-transfer textarea{box-sizing:border-box;width:100%;height:6.5rem;margin:4px 0;padding:8px;border:1px solid #94a3b8;border-radius:8px;background:#fff;color:#0f172a;font:12px/1.4 monospace;word-break:break-all}' +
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
        const close = () => {
            if (peer) peer.close();
            root.remove();
        };
        element('button', { textContent: 'Close', onclick: close }, box);
        document.documentElement.appendChild(root);

        const say = text => { status.textContent = text; };
        const fail = error => say(error.message || 'Transfer failed. Close and try again.');

        function connect() {
            peer = new RTCPeerConnection({ iceServers: SERVERS });
            peer.addEventListener('connectionstatechange', () => {
                if (peer.connectionState === 'failed') {
                    say('Could not connect. Put both devices on the same Wi-Fi, or use a backup file.');
                }
            });
            return peer;
        }

        function codeBlock(title, code) {
            element('p', { textContent: title }, body);
            const area = element('textarea', { readOnly: true, value: code }, body);
            element('button', {
                textContent: 'Copy code',
                onclick: () => navigator.clipboard.writeText(code).then(() => say('Copied.'), () => { area.select(); say('Select the code and copy it.'); }),
            }, body);
            if (navigator.share) {
                element('button', { textContent: 'Share code', onclick: () => navigator.share({ text: code }).catch(() => {}) }, body);
            }
        }

        function pasteBlock(title, label, action) {
            element('p', { textContent: title }, body);
            const area = element('textarea', { placeholder: 'Paste the code here' }, body);
            const button = element('button', {
                textContent: label,
                onclick: async () => {
                    button.disabled = true;
                    try {
                        await action(area.value);
                    } catch (error) {
                        button.disabled = false;
                        fail(error);
                    }
                },
            }, body);
        }

        async function send() {
            body.textContent = '';
            say('Making your code…');
            const channel = connect().createDataChannel('fx');
            channel.onopen = async () => {
                say('Connected. Sending…');
                channel.send(JSON.stringify({ length: backupText.length }));
                for (let at = 0; at < backupText.length; at += CHUNK) {
                    while (channel.bufferedAmount > 1000000) await new Promise(r => setTimeout(r, 50));
                    channel.send(backupText.slice(at, at + CHUNK));
                }
            };
            channel.onmessage = e => {
                if (e.data === 'received') say('Sent. Check the other browser to finish.');
            };
            await peer.setLocalDescription(await peer.createOffer());
            await gathered(peer);
            codeBlock('1. Send this code to the other browser.', await encode(peer.localDescription));
            pasteBlock('2. Paste the reply code from the other browser.', 'Connect', async text => {
                await peer.setRemoteDescription(await decode(text, 'answer'));
                say('Connecting…');
            });
            say('');
        }

        function receive() {
            body.textContent = '';
            say('');
            pasteBlock('1. Paste the code from the sending browser.', 'Make reply code', async text => {
                const offer = await decode(text, 'offer');
                say('Making the reply code…');
                connect().ondatachannel = e => {
                    const channel = e.channel;
                    let length = null;
                    let got = 0;
                    const parts = [];
                    channel.onmessage = message => {
                        if (length === null) {
                            length = JSON.parse(message.data).length;
                            if (!(length > 0 && length <= MAX_LENGTH)) { fail(new Error('The data is too large.')); peer.close(); }
                            return;
                        }
                        parts.push(message.data);
                        got += message.data.length;
                        say('Receiving… ' + Math.floor(got * 100 / length) + '%');
                        if (got >= length) {
                            channel.send('received');
                            root.remove();
                            const done = peer;
                            setTimeout(() => done.close(), 1000);
                            onReceived(parts.join(''));
                        }
                    };
                };
                await peer.setRemoteDescription(offer);
                await peer.setLocalDescription(await peer.createAnswer());
                await gathered(peer);
                body.textContent = '';
                codeBlock('2. Send this reply code back, and keep this page open.', await encode(peer.localDescription));
                say('Waiting for the other browser…');
            });
        }

        if (!window.RTCPeerConnection || !window.CompressionStream) {
            say('This browser does not support direct transfer. Use a backup file.');
            return;
        }
        element('p', { textContent: 'Copy your journal from one browser to another. Open this screen on both and keep both open. Nothing is stored online.' }, body);
        element('p', { textContent: 'Share the codes only with your own devices.' }, body);
        const sendButton = element('button', { textContent: 'Send from this browser', onclick: () => send().catch(fail) }, body);
        element('button', { textContent: 'Receive on this browser', onclick: receive }, body);
        if (!backupText) {
            sendButton.disabled = true;
            say('This browser has no records to send.');
        }
    };
})();
