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
// Transfer through the real relay: the text must arrive unchanged, once.
const sample = JSON.stringify({ note: 'বাংলা '.repeat(20000) });
async function open() {
    const p = await context.newPage();
    p.on('console', m => { if (/Content Security Policy|CORS/i.test(m.text())) problems.push('transfer: ' + m.text()); });
    await p.goto('http://localhost:8080/');
    return p;
}
const status = p => p.locator('#fx-transfer .status').textContent({ timeout: 2000 }).catch(() => 'no screen');
const sender = await open();
const receiver = await open();
try {
    await sender.evaluate(text => window.fxTransfer(text, () => {}), sample);
    await sender.click('#fx-transfer button:text-is("Send: Get a Code with QR")');
    const code = await sender.locator('#fx-transfer .code').textContent({ timeout: 30000 });
    await receiver.evaluate(() => window.fxTransfer('', text => { window.received = text; }));
    await receiver.locator('#fx-transfer input').pressSequentially(code.replace(/-/g, '').toLowerCase());
    if (await receiver.inputValue('#fx-transfer input') !== code) throw new Error('the dashes are wrong');
    await receiver.click('#fx-transfer button:text-is("Receive")');
    await sender.waitForFunction(() => /Transfer successful/.test(document.querySelector('#fx-transfer .status').textContent), null, { timeout: 30000 });
    await receiver.waitForFunction(() => window.received, null, { timeout: 30000 });
    if (await receiver.evaluate(() => window.received) !== sample) throw new Error('the data changed');
    await receiver.waitForTimeout(3000);
    await receiver.evaluate(() => window.fxTransfer('', () => {}));
    await receiver.fill('#fx-transfer input', code);
    await receiver.click('#fx-transfer button:text-is("Receive")');
    await receiver.waitForFunction(() => /Nothing found/.test(document.querySelector('#fx-transfer .status').textContent), null, { timeout: 30000 });
    console.log('TRANSFER CODE: OK');
} catch (e) {
    problems.push('Transfer failed: ' + e.message.split('\n')[0] + ' / ' + await status(sender) + ' / ' + await status(receiver));
}
// A scanned QR link must open the app and receive by itself, also where the app is already open.
const shower = await open();
const scanner = await open();
try {
    await shower.evaluate(() => window.fxTransfer(JSON.stringify({ test: 1 }), () => {}));
    await shower.click('#fx-transfer button:text-is("Send: Get a Code with QR")');
    const link = await shower.locator('#fx-transfer img').getAttribute('data-link', { timeout: 30000 });
    await shower.screenshot({ path: 'qr.png' });
    await scanner.waitForSelector('canvas', { timeout: 60000 });
    const reloaded = scanner.waitForEvent('load', { timeout: 30000 });
    await scanner.goto(link);
    await reloaded.catch(() => {});
    await scanner.waitForSelector('canvas', { timeout: 60000 });
    await scanner.waitForTimeout(5000);
    const left = await scanner.locator('#fx-transfer').count();
    if (left) throw new Error(await status(scanner));
    console.log('TRANSFER QR: OK');
} catch (e) {
    problems.push('QR transfer failed: ' + e.message.split('\n')[0]);
}
// A received copy merged into a device that has its own data.
const account = name => ({ id: name, updatedAt: 1, name, startingBalance: '100', type: 'USD' });
const inStore = (p, work, value) => p.evaluate(([work, value]) => new Promise((resolve, reject) => {
    const open = indexedDB.open('fxjournal', 1);
    open.onsuccess = () => {
        const tx = open.result.transaction('accounts', work === 'read' ? 'readonly' : 'readwrite');
        const store = tx.objectStore('accounts');
        const request = work === 'read' ? store.getAll() : store.put(value);
        tx.oncomplete = () => { open.result.close(); resolve(work === 'read' ? request.result.map(a => a.name).sort().join() : ''); };
        tx.onerror = () => reject(tx.error);
    };
}), [work, value]);
async function device(name) {
    const own = await browser.newContext({ viewport: { width: 390, height: 844 }, serviceWorkers: 'block' });
    const p = await own.newPage();
    p.on('console', m => { if (/Content Security Policy|CORS|Exception/i.test(m.text())) console.log(name + ': ' + m.text()); });
    p.on('dialog', d => d.accept());
    await p.goto('http://localhost:8080/');
    await p.waitForSelector('canvas', { timeout: 60000 });
    await p.waitForTimeout(3000);
    await inStore(p, 'put', account(name));
    await p.reload();
    await p.waitForSelector('canvas', { timeout: 60000 });
    await p.waitForTimeout(5000);
    return p;
}
async function until(p, expected) {
    for (let i = 0; i < 90; i++) {
        if (await inStore(p, 'read') === expected) return;
        await p.waitForTimeout(1000);
    }
    throw new Error('expected accounts ' + expected + ' but found ' + await inStore(p, 'read'));
}
try {
    const second = await device('Beta');
    const copy = JSON.stringify({ data: { accounts: [account('Alpha')], trades: [], orders: [], cashFlows: [], analyses: [], dailyPlans: [], settings: {} } });
    await second.evaluate(text => window.fxSync.received(text, () => {}), copy);
    await second.click('#fx-transfer button:text-is("Merge")');
    await until(second, 'Alpha,Beta');
    console.log('TRANSFER MERGE: OK');
} catch (e) {
    problems.push('Merge failed: ' + e.message.split('\n')[0]);
}
// App lock and the encrypted backup, in a browser of their own.
try {
    const own = await browser.newContext({ serviceWorkers: 'block', acceptDownloads: true });
    const p = await own.newPage();
    p.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('lock: ' + m.text()); });
    await p.goto('http://localhost:8080/');
    await p.evaluate(() => window.fxLock.settings());
    const pins = p.locator('#fx-transfer input');
    await pins.nth(0).fill('2580');
    await pins.nth(1).fill('2580');
    await p.click('#fx-transfer button:text-is("Turn on")');
    await p.waitForFunction(() => /is on/.test(document.querySelector('#fx-transfer .status').textContent));
    await p.reload();
    await p.fill('#fx-lock input', '1111');
    await p.click('#fx-lock button');
    await p.waitForSelector('#fx-lock >> text=Wrong PIN.');
    await p.keyboard.press('Escape');
    await p.keyboard.press('Escape');
    await p.waitForTimeout(500);
    if (!(await p.locator('#fx-lock[open]').count())) throw new Error('Escape closed the lock');
    await p.fill('#fx-lock input', '2580');
    await p.click('#fx-lock button');
    await p.waitForSelector('#fx-lock', { state: 'detached' });
    console.log('APP LOCK: OK');
    await p.evaluate(() => window.fxLock.save('{"secret":"বাংলা"}', 'backup.json'));
    await pins.nth(0).fill('long password');
    await pins.nth(1).fill('long password');
    const download = p.waitForEvent('download');
    await p.click('#fx-transfer button:text-is("Download")');
    const file = (await import('node:fs')).readFileSync(await (await download).path(), 'utf8');
    if (file.includes('secret')) throw new Error('the backup is readable');
    await p.click('#fx-transfer button:text-is("Close")');
    await p.evaluate(file => window.fxLock.open(file, text => { window.opened = text; }), file);
    await p.fill('#fx-transfer input', 'long password');
    await p.click('#fx-transfer button:text-is("Open")');
    await p.waitForFunction(() => window.opened === '{"secret":"বাংলা"}');
    console.log('ENCRYPTED BACKUP: OK');
} catch (e) {
    problems.push('Lock or encrypted backup failed: ' + e.message.split('\n')[0]);
}
await browser.close();

if (problems.length) {
    console.log('PROBLEMS:\n' + [...new Set(problems)].join('\n'));
    process.exit(1);
}
console.log('Smoke test passed: app drew, no policy violations.');
