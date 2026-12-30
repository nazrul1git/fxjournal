// Opens the built site in a real browser. Fails if the app does not draw or a security policy blocks anything.
import { chromium } from 'playwright';

const problems = [];
const browser = await chromium.launch();
const context = await browser.newContext({ serviceWorkers: 'allow' });
const page = await context.newPage();
await page.addInitScript(() => {
    document.addEventListener('securitypolicyviolation', e =>
        console.log('CSPVIOLATION ' + e.violatedDirective + ' ' + e.blockedURI));
});
page.on('console', m => {
    if (m.text().startsWith('CSPVIOLATION') || /Content Security Policy/i.test(m.text())) problems.push(m.text());
});
page.on('pageerror', e => problems.push('pageerror ' + e.message));

await page.goto('http://localhost:8080/');
try {
    await page.waitForSelector('canvas', { timeout: 90000 });
    await page.waitForTimeout(8000);
} catch {
    problems.push('The app did not draw a canvas.');
}
if (await page.locator('#splash').count()) problems.push('The loading animation stayed on screen.');

// Hold back the app file, so the loading animation can be seen.
const slow = await browser.newContext({ serviceWorkers: 'block', viewport: { width: 390, height: 844 } });
const waiting = await slow.newPage();
await waiting.route('**/*.wasm', () => {});
await waiting.goto('http://localhost:8080/', { waitUntil: 'commit' });
try {
    await waiting.waitForSelector('#splash .bars', { timeout: 20000 });
    await waiting.waitForTimeout(500);
    await waiting.screenshot({ path: 'splash.png' });
} catch {
    problems.push('The loading animation did not show.');
}
await slow.close();

// Phone screenshots of every section, for checking the design.
await page.setViewportSize({ width: 390, height: 844 });
for (const [index, name] of ['dashboard', 'journal', 'analysis', 'calendar', 'settings'].entries()) {
    await page.mouse.click(39 + 78 * index, 810);
    await page.waitForTimeout(1500);
    await page.screenshot({ path: name + '.png' });
}
await page.emulateMedia({ colorScheme: 'dark' });
await page.mouse.click(39, 810);
await page.waitForTimeout(1500);
await page.screenshot({ path: 'dashboard-dark.png' });

// Take the drawing surface away, as an idle phone does: the page must reload and draw again.
await page.evaluate(() => {
    window.beforeLoss = true;
    const find = root => root.querySelector('canvas')
        || [...root.querySelectorAll('*')].map(e => e.shadowRoot && find(e.shadowRoot)).find(Boolean);
    const canvas = find(document);
    const gl = canvas.getContext('webgl2') || canvas.getContext('webgl');
    gl.getExtension('WEBGL_lose_context').loseContext();
});
try {
    await page.waitForFunction(() => !window.beforeLoss, null, { timeout: 20000 });
    await page.waitForSelector('canvas', { timeout: 60000 });
} catch {
    problems.push('The app did not recover from a lost drawing surface.');
}
const privacy = await context.newPage();
privacy.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('privacy: ' + m.text()); });
await privacy.goto('http://localhost:8080/privacy.html');
await privacy.goto('http://localhost:8080/how-to-use.html');
if (!(await privacy.textContent('body')).includes('How to use FX Journal')) problems.push('privacy page did not render');
// Direct transfer through the real services: the text must arrive unchanged.
const sample = JSON.stringify({ note: 'বাংলা '.repeat(20000) });
async function transfer(policy) {
    const pages = [await context.newPage(), await context.newPage()];
    for (const p of pages) {
        p.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('transfer: ' + m.text()); });
        p.on('websocket', ws => {
            console.log('WS OPEN ' + ws.url().slice(0, 90));
            for (const [kind, event] of [['SENT', 'framesent'], ['GOT', 'framereceived']]) {
                ws.on(event, f => { const d = String(f.payload); if (!d.includes('HEARTBEAT')) console.log('WS ' + kind + ' ' + ws.url().split('id=')[1].slice(0, 8) + ' ' + d.slice(0, 160)); });
            }
            ws.on('close', () => console.log('WS CLOSED ' + ws.url().split('id=')[1].slice(0, 8)));
        });
        await p.goto('http://localhost:8080/');
        await p.evaluate(value => { window.fxTransferPolicy = value; }, policy);
    }
    const [sender, receiver] = pages;
    try {
        await sender.evaluate(text => window.fxTransfer(text, () => {}), sample);
        await receiver.evaluate(() => window.fxTransfer('', text => { window.received = text; }));
        await sender.click('#fx-transfer button:text-is("Send: get a code")');
        const code = await sender.locator('#fx-transfer .code').textContent({ timeout: 30000 });
        await receiver.fill('#fx-transfer input', code);
        await receiver.click('#fx-transfer button:text-is("Receive")');
        await receiver.waitForFunction(() => window.received, null, { timeout: 45000 });
        return (await receiver.evaluate(() => window.received)) === sample ? 'OK' : 'the data changed';
    } catch (e) {
        const said = await Promise.all(pages.map(p => p.locator('#fx-transfer .status').textContent({ timeout: 2000 }).catch(() => '')));
        return said.join(' / ');
    } finally {
        for (const p of pages) await p.close();
    }
}
// Temporary experiment: what does the introducing server pass on, and does its own library connect?
const lab = await context.newPage();
await lab.route('**/lab.html', r => r.fulfill({ contentType: 'text/html', body: '<!doctype html><body></body>' }));
await lab.goto('http://localhost:8080/lab.html');
await lab.addScriptTag({ path: 'node_modules/peerjs/dist/peerjs.min.js' });
console.log('EXPERIMENT ' + await lab.evaluate(async () => {
    const out = [];
    const wait = ms => new Promise(r => setTimeout(r, ms));
    const open = id => new Promise(resolve => {
        const s = new WebSocket('wss://0.peerjs.com/peerjs?key=peerjs&id=' + id + '&token=t' + id + '&version=1.5.4');
        s.onmessage = e => { if (JSON.parse(e.data).type === 'OPEN') resolve(s); else out.push(id.slice(0, 1) + ' got ' + e.data.slice(0, 120)); };
    });
    const n = Math.random().toString(36).slice(2, 10);
    const a = await open('a' + n), b = await open('b' + n);
    await wait(1000);
    const send = (type, payload) => b.send(JSON.stringify({ type, dst: 'a' + n, payload }));
    send('OFFER', { iv: [1], data: [2] });
    send('OFFER', { sdp: { type: 'offer', sdp: 'v=0' }, type: 'data', connectionId: 'dc_x', serialization: 'binary' });
    send('CANDIDATE', { note: 'candidate' });
    send('ANSWER', { note: 'answer' });
    await wait(8000);
    const one = new Peer(), two = new Peer();
    const said = await new Promise(resolve => {
        setTimeout(() => resolve('library: no connection in 30s'), 30000);
        for (const p of [one, two]) p.on('error', e => resolve('library error: ' + e.type));
        one.on('connection', c => c.on('data', d => resolve('library: ' + d)));
        one.on('open', id => setTimeout(() => { const c = two.connect(id); c.on('open', () => c.send('connected')); }, 1500));
    });
    out.push(said);
    return out.join(' | ');
}));
await browser.close();
process.exit(1);
